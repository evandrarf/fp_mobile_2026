-- ============================================================================
-- BerbagiBarang - Upgrade Chat: Kirim Foto (Android & iOS)
-- Menambahkan kolom image_url di public.chat_messages serta memperbarui
-- trigger ringkasan last_message di public.chat_rooms.
-- ============================================================================

ALTER TABLE public.chat_messages
    ADD COLUMN IF NOT EXISTS image_url text;

CREATE OR REPLACE FUNCTION public.handle_new_chat_message()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_preview text;
BEGIN
    IF new.image_url IS NOT NULL AND trim(new.image_url) <> '' THEN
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

NOTIFY pgrst, 'reload schema';
