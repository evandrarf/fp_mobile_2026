-- ============================================================================
-- BerbagiBarang (Kasiorang-style) - Orang 3: AI Image Matching & pgvector Setup
-- Jalankan seluruh script ini di Supabase Dashboard -> SQL Editor -> New Query
-- ============================================================================

-- 1. Aktifkan ekstensi pgvector untuk operasi vector & cosine distance (<=>)
create extension if not exists vector;

-- 2. Pastikan tabel items sudah ada (aman jika Orang 1 sudah membuatnya)
create table if not exists public.items (
    id uuid primary key default gen_random_uuid(),
    title text not null,
    description text,
    category text not null,
    photo_url text not null,
    latitude double precision not null,
    longitude double precision not null,
    kelurahan text,
    kecamatan text,
    donor_id uuid not null references auth.users(id) on delete cascade,
    donor_whatsapp text,
    status text not null default 'tersedia',
    created_at timestamptz not null default now()
);

-- 3. Tambahkan kolom embedding vector(768) untuk Gemini Embedding 2 (768 dimensi)
alter table public.items
    add column if not exists embedding vector(768);

-- Index HNSW dengan operator cosine distance (vector_cosine_ops)
create index if not exists idx_items_embedding_hnsw
    on public.items
    using hnsw (embedding vector_cosine_ops);

-- 4. RLS untuk tabel items (idempotent)
alter table public.items enable row level security;

do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'items' and policyname = 'items_select_authenticated'
    ) then
        create policy items_select_authenticated
            on public.items for select
            to authenticated, anon
            using (true);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'items' and policyname = 'items_insert_authenticated'
    ) then
        create policy items_insert_authenticated
            on public.items for insert
            to authenticated
            with check (auth.uid() = donor_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'items' and policyname = 'items_update_authenticated'
    ) then
        create policy items_update_authenticated
            on public.items for update
            to authenticated
            using (true)
            with check (true);
    end if;
end $$;

-- 5. Storage bucket untuk foto barang & foto wishlist
insert into storage.buckets (id, name, public)
values ('item-photos', 'item-photos', true)
on conflict (id) do nothing;

do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'storage' and tablename = 'objects' and policyname = 'item_photos_public_read'
    ) then
        create policy item_photos_public_read
            on storage.objects for select
            to public
            using (bucket_id = 'item-photos');
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'storage' and tablename = 'objects' and policyname = 'item_photos_auth_upload'
    ) then
        create policy item_photos_auth_upload
            on storage.objects for insert
            to authenticated
            with check (bucket_id = 'item-photos');
    end if;
end $$;

-- ============================================================================
-- 6. Tabel Smart Wishlist (pengguna simpan foto/deskripsi barang yang dicari)
-- ============================================================================
create table if not exists public.wishlists (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    title text not null,
    notes text,
    category text,
    photo_url text,
    embedding vector(768) not null,
    created_at timestamptz not null default now()
);

create index if not exists idx_wishlists_user_id
    on public.wishlists (user_id);

create index if not exists idx_wishlists_embedding_hnsw
    on public.wishlists
    using hnsw (embedding vector_cosine_ops);

alter table public.wishlists enable row level security;

do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'wishlists' and policyname = 'wishlists_select_own'
    ) then
        create policy wishlists_select_own
            on public.wishlists for select
            to authenticated
            using (auth.uid() = user_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'wishlists' and policyname = 'wishlists_insert_own'
    ) then
        create policy wishlists_insert_own
            on public.wishlists for insert
            to authenticated
            with check (auth.uid() = user_id);
    end if;

    if not exists (
        select 1 from pg_policies
        where schemaname = 'public' and tablename = 'wishlists' and policyname = 'wishlists_delete_own'
    ) then
        create policy wishlists_delete_own
            on public.wishlists for delete
            to authenticated
            using (auth.uid() = user_id);
    end if;
end $$;

-- ============================================================================
-- 7. RPC: Visual Search menggunakan pgvector Cosine Distance (<=>)
--    similarity = 1 - (embedding <=> query_embedding)
-- ============================================================================
create or replace function public.match_items(
    query_embedding vector(768),
    match_threshold double precision default 0.72,
    match_count integer default 20,
    only_available boolean default true,
    filter_category text default null
)
returns table (
    id uuid,
    title text,
    description text,
    category text,
    photo_url text,
    latitude double precision,
    longitude double precision,
    kelurahan text,
    kecamatan text,
    donor_id uuid,
    donor_whatsapp text,
    status text,
    created_at timestamptz,
    similarity double precision
)
language sql
stable
as $$
    select
        i.id,
        i.title,
        i.description,
        i.category,
        i.photo_url,
        i.latitude,
        i.longitude,
        i.kelurahan,
        i.kecamatan,
        i.donor_id,
        i.donor_whatsapp,
        i.status,
        i.created_at,
        (1.0 - (i.embedding <=> query_embedding))::double precision as similarity
    from public.items i
    where i.embedding is not null
      and (not only_available or lower(i.status) = 'tersedia')
      and (
          filter_category is null
          or trim(filter_category) = ''
          or lower(i.category) = lower(filter_category)
      )
      and (1.0 - (i.embedding <=> query_embedding)) >= match_threshold
    order by i.embedding <=> query_embedding asc
    limit greatest(1, least(match_count, 50));
$$;

-- ============================================================================
-- 8. RPC: Smart Wishlist Matching - cocokkan semua wishlist milik user aktif
--    dengan barang donasi yang masih tersedia
-- ============================================================================
create or replace function public.match_user_wishlists_with_items(
    match_threshold double precision default 0.72,
    max_per_wishlist integer default 5,
    exclude_own_items boolean default false
)
returns table (
    wishlist_id uuid,
    wishlist_title text,
    wishlist_photo_url text,
    item_id uuid,
    title text,
    description text,
    category text,
    photo_url text,
    latitude double precision,
    longitude double precision,
    kelurahan text,
    kecamatan text,
    donor_id uuid,
    donor_whatsapp text,
    status text,
    created_at timestamptz,
    similarity double precision
)
language sql
stable
as $$
    with ranked as (
        select
            w.id as wishlist_id,
            w.title as wishlist_title,
            w.photo_url as wishlist_photo_url,
            i.id as item_id,
            i.title,
            i.description,
            i.category,
            i.photo_url,
            i.latitude,
            i.longitude,
            i.kelurahan,
            i.kecamatan,
            i.donor_id,
            i.donor_whatsapp,
            i.status,
            i.created_at,
            (1.0 - (i.embedding <=> w.embedding))::double precision as similarity,
            row_number() over (
                partition by w.id
                order by i.embedding <=> w.embedding asc
            ) as rn
        from public.wishlists w
        join public.items i
          on i.embedding is not null
         and lower(i.status) = 'tersedia'
         and (not exclude_own_items or i.donor_id <> w.user_id)
         and (
             w.category is null
             or trim(w.category) = ''
             or lower(i.category) = lower(w.category)
         )
         and (1.0 - (i.embedding <=> w.embedding)) >= match_threshold
        where w.user_id = auth.uid()
    )
    select
        wishlist_id,
        wishlist_title,
        wishlist_photo_url,
        item_id,
        title,
        description,
        category,
        photo_url,
        latitude,
        longitude,
        kelurahan,
        kecamatan,
        donor_id,
        donor_whatsapp,
        status,
        created_at,
        similarity
    from ranked
    where rn <= greatest(1, least(max_per_wishlist, 20))
    order by similarity desc;
$$;

-- ============================================================================
-- 9. RPC: Hitung jumlah wishlist pengguna lain yang cocok dengan barang baru
--    (Dipanggil saat donatur baru saja mengunggah barang)
-- ============================================================================
create or replace function public.count_matching_wishlists_for_item(
    p_item_id uuid,
    match_threshold double precision default 0.50
)
returns integer
language sql
stable
security definer
set search_path = public
as $$
    select coalesce(count(distinct w.user_id)::integer, 0)
    from public.items i
    join public.wishlists w
      on w.user_id <> i.donor_id
     and (
         w.category is null
         or trim(w.category) = ''
         or lower(i.category) = lower(w.category)
     )
     and (1.0 - (i.embedding <=> w.embedding)) >= match_threshold
    where i.id = p_item_id
      and i.embedding is not null;
$$;

-- Berikan izin akses tabel & eksekusi RPC untuk role Supabase (anon & authenticated)
grant usage on schema public to anon, authenticated;
grant select on public.items to anon;
grant select, insert, update, delete on public.items to authenticated;
grant select, insert, update, delete on public.wishlists to authenticated;

grant execute on function public.match_items(vector(768), double precision, integer, boolean, text) to authenticated, anon;
grant execute on function public.match_user_wishlists_with_items(double precision, integer, boolean) to authenticated;
grant execute on function public.count_matching_wishlists_for_item(uuid, double precision) to authenticated;
