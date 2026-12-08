-- ============================================================================
-- BerbagiBarang - Upgrade Chat: Voice Note / Pesan Suara (Android & iOS)
-- Menambahkan kolom audio_url & audio_duration_sec pada public.chat_messages
-- serta memperbarui trigger ringkasan last_message di public.chat_rooms.
-- ============================================================================

ALTER TABLE public.chat_messages
    ADD COLUMN IF NOT EXISTS audio_url text,
    ADD COLUMN IF NOT EXISTS audio_duration_sec integer;

CREATE OR REPLACE FUNCTION public.handle_new_chat_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_preview text;
    v_dur integer;
    v_dur_label text;
BEGIN
    IF new.audio_url IS NOT NULL AND trim(new.audio_url) <> '' THEN
        v_dur := coalesce(new.audio_duration_sec, 0);
        IF v_dur > 0 THEN
            v_dur_label := (v_dur / 60)::text || ':' || lpad((v_dur % 60)::text, 2, '0');
            v_preview := '🎤 Pesan suara (' || v_dur_label || ')';
        ELSE
            v_preview := '🎤 Pesan suara';
        END IF;
    ELSIF new.image_url IS NOT NULL AND trim(new.image_url) <> '' THEN
        IF trim(coalesce(new.content, '')) = '' THEN
            v_preview := '📷 Foto';
        ELSE
            v_preview := '📷 ' || trim(new.content);
        END IF;
    ELSE
        v_preview := new.content;
    END IF;

    UPDATE public.chat_rooms
    SET last_message = v_preview,
        last_message_at = new.created_at
    WHERE id = new.room_id;

    RETURN new;
END;
$$;

CREATE OR REPLACE FUNCTION public.handle_deleted_chat_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_last_content text;
    v_last_image text;
    v_last_audio text;
    v_last_dur integer;
    v_last_time timestamptz;
    v_preview text;
BEGIN
    SELECT content, image_url, audio_url, audio_duration_sec, created_at
    INTO v_last_content, v_last_image, v_last_audio, v_last_dur, v_last_time
    FROM public.chat_messages
    WHERE room_id = old.room_id
    ORDER BY created_at DESC
    LIMIT 1;

    IF v_last_audio IS NOT NULL AND trim(v_last_audio) <> '' THEN
        v_preview := '🎤 Pesan suara';
    ELSIF v_last_image IS NOT NULL AND trim(v_last_image) <> '' THEN
        v_preview := CASE WHEN trim(coalesce(v_last_content, '')) = '' THEN '📷 Foto' ELSE '📷 ' || trim(v_last_content) END;
    ELSE
        v_preview := v_last_content;
    END IF;

    UPDATE public.chat_rooms
    SET last_message = v_preview,
        last_message_at = coalesce(v_last_time, created_at)
    WHERE id = old.room_id;

    RETURN old;
END;
$$;

NOTIFY pgrst, 'reload schema';
