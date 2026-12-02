-- ============================================================================
-- BerbagiBarang - In-App Realtime Chat (Supabase Realtime WebSockets)
-- ============================================================================

create table if not exists public.chat_rooms (
    id uuid primary key default gen_random_uuid(),
    item_id uuid not null references public.items(id) on delete cascade,
    item_title text not null,
    item_photo_url text,
    donor_id uuid not null references auth.users(id) on delete cascade,
    donor_name text,
    requester_id uuid not null references auth.users(id) on delete cascade,
    requester_name text,
    last_message text,
    last_message_at timestamptz not null default now(),
    created_at timestamptz not null default now(),
    unique(item_id, requester_id),
    constraint chat_rooms_no_self_chat check (donor_id <> requester_id)
);

create index if not exists idx_chat_rooms_donor_id on public.chat_rooms (donor_id);
create index if not exists idx_chat_rooms_requester_id on public.chat_rooms (requester_id);
create index if not exists idx_chat_rooms_last_message_at on public.chat_rooms (last_message_at desc);

create table if not exists public.chat_messages (
    id uuid primary key default gen_random_uuid(),
    room_id uuid not null references public.chat_rooms(id) on delete cascade,
    sender_id uuid not null references auth.users(id) on delete cascade,
    sender_name text,
    content text not null,
    created_at timestamptz not null default now()
);

create index if not exists idx_chat_messages_room_created
    on public.chat_messages (room_id, created_at asc);

-- Trigger: isi otomatis nama asli donor & peminat dari auth.users saat ruang chat dibuat
create or replace function public.populate_chat_room_names()
returns trigger
language plpgsql
security definer
set search_path = public, auth
as $$
declare
    v_donor_name text;
    v_requester_name text;
begin
    select coalesce(
        nullif(trim(raw_user_meta_data->>'full_name'), ''),
        nullif(trim(raw_user_meta_data->>'name'), ''),
        split_part(email, '@', 1)
    )
    into v_donor_name
    from auth.users
    where id = new.donor_id;

    select coalesce(
        nullif(trim(raw_user_meta_data->>'full_name'), ''),
        nullif(trim(raw_user_meta_data->>'name'), ''),
        split_part(email, '@', 1)
    )
    into v_requester_name
    from auth.users
    where id = new.requester_id;

    if v_donor_name is not null and v_donor_name <> '' then
        new.donor_name := v_donor_name;
    end if;
    if v_requester_name is not null and v_requester_name <> '' then
        new.requester_name := v_requester_name;
    end if;
    return new;
end;
$$;

drop trigger if exists trg_chat_rooms_populate_names on public.chat_rooms;
create trigger trg_chat_rooms_populate_names
    before insert on public.chat_rooms
    for each row
    execute function public.populate_chat_room_names();

-- Trigger: perbarui ringkasan pesan terakhir di chat_rooms setiap ada pesan baru
create or replace function public.handle_new_chat_message()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.chat_rooms
    set last_message = new.content,
        last_message_at = new.created_at
    where id = new.room_id;
    return new;
end;
$$;

drop trigger if exists trg_chat_messages_update_room on public.chat_messages;
create trigger trg_chat_messages_update_room
    after insert on public.chat_messages
    for each row
    execute function public.handle_new_chat_message();

-- RLS Policies
alter table public.chat_rooms enable row level security;
alter table public.chat_messages enable row level security;

do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_rooms' and policyname = 'chat_rooms_select_member'
    ) then
        create policy chat_rooms_select_member
            on public.chat_rooms for select
            to authenticated
            using (auth.uid() = donor_id or auth.uid() = requester_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_rooms' and policyname = 'chat_rooms_insert_member'
    ) then
        create policy chat_rooms_insert_member
            on public.chat_rooms for insert
            to authenticated
            with check (auth.uid() = requester_id or auth.uid() = donor_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_rooms' and policyname = 'chat_rooms_update_member'
    ) then
        create policy chat_rooms_update_member
            on public.chat_rooms for update
            to authenticated
            using (auth.uid() = donor_id or auth.uid() = requester_id)
            with check (auth.uid() = donor_id or auth.uid() = requester_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_messages' and policyname = 'chat_messages_select_member'
    ) then
        create policy chat_messages_select_member
            on public.chat_messages for select
            to authenticated
            using (
                exists (
                    select 1 from public.chat_rooms r
                    where r.id = room_id
                      and (r.donor_id = auth.uid() or r.requester_id = auth.uid())
                )
            );
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'chat_messages' and policyname = 'chat_messages_insert_member'
    ) then
        create policy chat_messages_insert_member
            on public.chat_messages for insert
            to authenticated
            with check (
                auth.uid() = sender_id
                and exists (
                    select 1 from public.chat_rooms r
                    where r.id = room_id
                      and (r.donor_id = auth.uid() or r.requester_id = auth.uid())
                )
            );
    end if;
end $$;

-- Grants untuk role Supabase
grant select, insert, update, delete on public.chat_rooms to authenticated;
grant select, insert, update, delete on public.chat_messages to authenticated;
grant all on public.chat_rooms, public.chat_messages to service_role;

-- Aktifkan Supabase Realtime WebSockets untuk tabel chat
do $$
begin
    if not exists (
        select 1 from pg_publication_tables
        where pubname = 'supabase_realtime'
          and schemaname = 'public'
          and tablename = 'chat_messages'
    ) then
        alter publication supabase_realtime add table public.chat_messages;
    end if;

    if not exists (
        select 1 from pg_publication_tables
        where pubname = 'supabase_realtime'
          and schemaname = 'public'
          and tablename = 'chat_rooms'
    ) then
        alter publication supabase_realtime add table public.chat_rooms;
    end if;
end $$;
