-- ============================================================================
-- BerbagiBarang - Upgrade:
-- 1) Konfirmasi Klaim 2 Sisi (Penerima + Pendonasi) + Nama Penerima
-- 2) Unread Chat Badge (is_read) + Hapus Chat Room & Pesan
-- ============================================================================

-- 1. Tambah kolom verifikasi klaim 2 sisi pada tabel items
alter table public.items
    add column if not exists claimed_by uuid references auth.users(id) on delete set null,
    add column if not exists claimed_by_name text,
    add column if not exists recipient_confirmed boolean not null default false,
    add column if not exists donor_confirmed boolean not null default false,
    add column if not exists donated_at timestamptz;

-- 2. RPC: Penerima mengajukan & mengonfirmasi klaim barang (TIDAK boleh self-claim)
create or replace function public.request_claim_item(p_item_id uuid)
returns public.items
language plpgsql
security definer
set search_path = public, auth
as $$
declare
    v_uid uuid := auth.uid();
    v_item public.items;
    v_claimer_name text;
begin
    if v_uid is null then
        raise exception 'Silakan masuk ke akun Anda terlebih dahulu.';
    end if;

    select * into v_item
    from public.items
    where id = p_item_id
    for update;

    if not found then
        raise exception 'Barang donasi tidak ditemukan.';
    end if;

    if v_item.donor_id = v_uid then
        raise exception 'Anda tidak dapat mengklaim barang donasi Anda sendiri.';
    end if;

    if lower(v_item.status) in ('sudah_didonasikan', 'didonasikan') then
        raise exception 'Barang ini sudah selesai didonasikan.';
    end if;

    if v_item.claimed_by is not null and v_item.claimed_by <> v_uid then
        raise exception 'Barang ini sedang dalam proses klaim oleh pengguna lain.';
    end if;

    select coalesce(
        nullif(trim(raw_user_meta_data->>'full_name'), ''),
        nullif(trim(raw_user_meta_data->>'name'), ''),
        split_part(email, '@', 1),
        'Penerima'
    )
    into v_claimer_name
    from auth.users
    where id = v_uid;

    update public.items
    set claimed_by = v_uid,
        claimed_by_name = v_claimer_name,
        recipient_confirmed = true,
        donor_confirmed = false,
        status = 'menunggu_konfirmasi'
    where id = p_item_id
    returning * into v_item;

    return v_item;
end;
$$;

-- 3. RPC: Pendonasi mengonfirmasi serah terima barang ke penerima yang sudah mengajukan klaim
create or replace function public.confirm_handover_donor(p_item_id uuid)
returns public.items
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_item public.items;
begin
    if v_uid is null then
        raise exception 'Silakan masuk ke akun Anda terlebih dahulu.';
    end if;

    select * into v_item
    from public.items
    where id = p_item_id
    for update;

    if not found then
        raise exception 'Barang donasi tidak ditemukan.';
    end if;

    if v_item.donor_id <> v_uid then
        raise exception 'Hanya pendonasi pemilik barang yang dapat mengonfirmasi serah terima.';
    end if;

    if v_item.claimed_by is null or not v_item.recipient_confirmed then
        raise exception 'Belum ada penerima yang mengajukan klaim untuk barang ini.';
    end if;

    if v_item.claimed_by = v_item.donor_id then
        raise exception 'Penerima tidak boleh sama dengan pendonasi.';
    end if;

    update public.items
    set donor_confirmed = true,
        status = 'sudah_didonasikan',
        donated_at = now()
    where id = p_item_id
    returning * into v_item;

    return v_item;
end;
$$;

-- 4. RPC: Batalkan / Tolak pengajuan klaim (bisa oleh penerima yang mengklaim ATAU oleh pendonasi)
create or replace function public.cancel_claim_item(p_item_id uuid)
returns public.items
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_item public.items;
begin
    if v_uid is null then
        raise exception 'Silakan masuk ke akun Anda terlebih dahulu.';
    end if;

    select * into v_item
    from public.items
    where id = p_item_id
    for update;

    if not found then
        raise exception 'Barang donasi tidak ditemukan.';
    end if;

    if lower(v_item.status) in ('sudah_didonasikan', 'didonasikan') then
        raise exception 'Barang yang sudah selesai didonasikan tidak dapat dibatalkan.';
    end if;

    if v_uid <> v_item.donor_id and v_uid <> v_item.claimed_by then
        raise exception 'Anda tidak memiliki izin membatalkan klaim ini.';
    end if;

    update public.items
    set claimed_by = null,
        claimed_by_name = null,
        recipient_confirmed = false,
        donor_confirmed = false,
        status = 'tersedia'
    where id = p_item_id
    returning * into v_item;

    return v_item;
end;
$$;

grant execute on function public.request_claim_item(uuid) to authenticated;
grant execute on function public.confirm_handover_donor(uuid) to authenticated;
grant execute on function public.cancel_claim_item(uuid) to authenticated;

-- 5. Upgrade Chat: status belum dibaca (is_read) + izin DELETE & UPDATE
alter table public.chat_messages
    add column if not exists is_read boolean not null default false;

create index if not exists idx_chat_messages_unread
    on public.chat_messages (room_id, is_read)
    where is_read = false;

do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_rooms' and policyname = 'chat_rooms_delete_member'
    ) then
        create policy chat_rooms_delete_member
            on public.chat_rooms for delete
            to authenticated
            using (auth.uid() = donor_id or auth.uid() = requester_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_messages' and policyname = 'chat_messages_update_read_member'
    ) then
        create policy chat_messages_update_read_member
            on public.chat_messages for update
            to authenticated
            using (
                exists (
                    select 1 from public.chat_rooms r
                    where r.id = room_id
                      and (r.donor_id = auth.uid() or r.requester_id = auth.uid())
                )
            )
            with check (
                exists (
                    select 1 from public.chat_rooms r
                    where r.id = room_id
                      and (r.donor_id = auth.uid() or r.requester_id = auth.uid())
                )
            );
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_messages' and policyname = 'chat_messages_delete_own'
    ) then
        create policy chat_messages_delete_own
            on public.chat_messages for delete
            to authenticated
            using (auth.uid() = sender_id);
    end if;
end $$;

-- Perbarui trigger agar saat pesan dihapus, last_message di chat_rooms ikut tersinkronisasi
create or replace function public.handle_deleted_chat_message()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_last_content text;
    v_last_time timestamptz;
begin
    select content, created_at
    into v_last_content, v_last_time
    from public.chat_messages
    where room_id = old.room_id
    order by created_at desc
    limit 1;

    update public.chat_rooms
    set last_message = v_last_content,
        last_message_at = coalesce(v_last_time, created_at)
    where id = old.room_id;

    return old;
end;
$$;

drop trigger if exists trg_chat_messages_delete_room on public.chat_messages;
create trigger trg_chat_messages_delete_room
    after delete on public.chat_messages
    for each row
    execute function public.handle_deleted_chat_message();

-- REPLICA IDENTITY FULL agar event UPDATE/DELETE di Supabase Realtime menyertakan data lama
alter table public.chat_messages replica identity full;
alter table public.chat_rooms replica identity full;
alter table public.items replica identity full;

do $$
begin
    if not exists (
        select 1 from pg_publication_tables
        where pubname = 'supabase_realtime'
          and schemaname = 'public'
          and tablename = 'items'
    ) then
        alter publication supabase_realtime add table public.items;
    end if;
end $$;
