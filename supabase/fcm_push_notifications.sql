-- =============================================================================
-- BerbagiBarang: Firebase Cloud Messaging (FCM) Push Notifications Setup
-- Menyimpan FCM token perangkat, RPC aman untuk multi-akun di 1 HP,
-- helper pencocokan wishlist, dan trigger pg_net menuju Supabase Edge Function.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_net WITH SCHEMA extensions;

-- 1. Tabel token FCM per perangkat
CREATE TABLE IF NOT EXISTS public.user_fcm_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    token text NOT NULL UNIQUE,
    platform text NOT NULL DEFAULT 'android',
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_user_fcm_tokens_user_id
    ON public.user_fcm_tokens (user_id);

ALTER TABLE public.user_fcm_tokens ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view own fcm tokens" ON public.user_fcm_tokens;
CREATE POLICY "Users can view own fcm tokens"
    ON public.user_fcm_tokens FOR SELECT
    TO authenticated
    USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert own fcm tokens" ON public.user_fcm_tokens;
CREATE POLICY "Users can insert own fcm tokens"
    ON public.user_fcm_tokens FOR INSERT
    TO authenticated
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update own fcm tokens" ON public.user_fcm_tokens;
CREATE POLICY "Users can update own fcm tokens"
    ON public.user_fcm_tokens FOR UPDATE
    TO authenticated
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete own fcm tokens" ON public.user_fcm_tokens;
CREATE POLICY "Users can delete own fcm tokens"
    ON public.user_fcm_tokens FOR DELETE
    TO authenticated
    USING (auth.uid() = user_id);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_fcm_tokens TO authenticated, service_role;

-- 2. RPC aman untuk menyimpan/memindahkan kepemilikan token FCM saat login atau ganti akun
CREATE OR REPLACE FUNCTION public.upsert_fcm_token(
    p_token text,
    p_platform text DEFAULT 'android'
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_token text := trim(coalesce(p_token, ''));
BEGIN
    IF v_uid IS NULL OR v_token = '' THEN
        RETURN;
    END IF;

    INSERT INTO public.user_fcm_tokens (user_id, token, platform, updated_at)
    VALUES (v_uid, v_token, coalesce(nullif(trim(p_platform), ''), 'android'), now())
    ON CONFLICT (token) DO UPDATE
        SET user_id = EXCLUDED.user_id,
            platform = EXCLUDED.platform,
            updated_at = now();
END;
$$;

GRANT EXECUTE ON FUNCTION public.upsert_fcm_token(text, text) TO authenticated;

-- 3. RPC aman untuk menghapus token perangkat saat logout
CREATE OR REPLACE FUNCTION public.delete_fcm_token(p_token text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_token text := trim(coalesce(p_token, ''));
BEGIN
    IF v_uid IS NULL OR v_token = '' THEN
        RETURN;
    END IF;

    DELETE FROM public.user_fcm_tokens
    WHERE token = v_token
      AND user_id = v_uid;
END;
$$;

GRANT EXECUTE ON FUNCTION public.delete_fcm_token(text) TO authenticated;

-- 4. Helper RPC untuk Edge Function (service_role) mencari user wishlist yang cocok dengan item baru
CREATE OR REPLACE FUNCTION public.get_matching_wishlists_for_item(
    p_item_id uuid,
    p_match_threshold double precision DEFAULT 0.72
)
RETURNS TABLE (
    user_id uuid,
    wishlist_title text,
    similarity double precision
)
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
    SELECT DISTINCT ON (w.user_id)
        w.user_id,
        w.title AS wishlist_title,
        (1 - (w.embedding <=> i.embedding))::double precision AS similarity
    FROM public.items i
    JOIN public.wishlists w
      ON w.embedding IS NOT NULL
     AND w.user_id <> i.donor_id
    WHERE i.id = p_item_id
      AND i.embedding IS NOT NULL
      AND (1 - (w.embedding <=> i.embedding)) >= p_match_threshold
    ORDER BY w.user_id, (1 - (w.embedding <=> i.embedding)) DESC;
$$;

REVOKE ALL ON FUNCTION public.get_matching_wishlists_for_item(uuid, double precision) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_matching_wishlists_for_item(uuid, double precision) TO service_role;

-- 5. Schema privat untuk konfigurasi URL Edge Function & Webhook Secret (tidak terekspos PostgREST)
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC, anon, authenticated;

CREATE TABLE IF NOT EXISTS private.fcm_webhook_config (
    id integer PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    edge_function_url text NOT NULL,
    webhook_secret text NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

REVOKE ALL ON TABLE private.fcm_webhook_config FROM PUBLIC, anon, authenticated;

-- 6. Trigger function async (pg_net) yang mengirim event ke Edge Function send-push
CREATE OR REPLACE FUNCTION public.dispatch_fcm_push_event()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, private, extensions
AS $$
DECLARE
    v_cfg private.fcm_webhook_config%ROWTYPE;
    v_payload jsonb;
    v_actor_id uuid;
BEGIN
    SELECT * INTO v_cfg FROM private.fcm_webhook_config WHERE id = 1;
    IF NOT FOUND OR coalesce(v_cfg.edge_function_url, '') = '' THEN
        RETURN NEW;
    END IF;

    -- Hindari kirim event UPDATE item jika status/klaim tidak berubah
    IF TG_TABLE_NAME = 'items' AND TG_OP = 'UPDATE' THEN
        IF NEW.status IS NOT DISTINCT FROM OLD.status
           AND NEW.claimed_by IS NOT DISTINCT FROM OLD.claimed_by
           AND NEW.recipient_confirmed IS NOT DISTINCT FROM OLD.recipient_confirmed
           AND NEW.donor_confirmed IS NOT DISTINCT FROM OLD.donor_confirmed
        THEN
            RETURN NEW;
        END IF;
    END IF;

    BEGIN
        v_actor_id := auth.uid();
    EXCEPTION WHEN OTHERS THEN
        v_actor_id := NULL;
    END;

    v_payload := jsonb_build_object(
        'type', TG_OP,
        'table', TG_TABLE_NAME,
        'actor_id', v_actor_id,
        'record', to_jsonb(NEW) - 'embedding',
        'old_record', CASE WHEN TG_OP = 'UPDATE' THEN to_jsonb(OLD) - 'embedding' ELSE NULL END
    );

    PERFORM net.http_post(
        url := v_cfg.edge_function_url,
        headers := jsonb_build_object(
            'Content-Type', 'application/json',
            'x-webhook-secret', v_cfg.webhook_secret
        ),
        body := v_payload,
        timeout_milliseconds := 5000
    );

    RETURN NEW;
EXCEPTION WHEN OTHERS THEN
    -- Jangan pernah menggagalkan transaksi utama jika pengiriman push gagal
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_fcm_chat_messages_insert ON public.chat_messages;
CREATE TRIGGER trg_fcm_chat_messages_insert
    AFTER INSERT ON public.chat_messages
    FOR EACH ROW
    EXECUTE FUNCTION public.dispatch_fcm_push_event();

DROP TRIGGER IF EXISTS trg_fcm_items_insert_update ON public.items;
CREATE TRIGGER trg_fcm_items_insert_update
    AFTER INSERT OR UPDATE ON public.items
    FOR EACH ROW
    EXECUTE FUNCTION public.dispatch_fcm_push_event();

NOTIFY pgrst, 'reload schema';
