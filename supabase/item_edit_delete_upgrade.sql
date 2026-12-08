-- ============================================================================
-- BerbagiBarang - Upgrade CRUD Donasi: Edit & Hapus Barang (Pemilik Barang)
-- Jalankan script ini di Supabase Dashboard -> SQL Editor -> New Query
-- ============================================================================

-- 1. Pastikan RLS aktif pada tabel items
alter table public.items enable row level security;

-- 2. Perketat policy UPDATE agar hanya pemilik barang (donor_id = auth.uid())
--    yang dapat mengubah data barang secara langsung.
--    (Proses klaim 2 sisi tetap aman karena memakai RPC SECURITY DEFINER.)
drop policy if exists items_update_authenticated on public.items;
drop policy if exists items_update_own on public.items;

create policy items_update_own
    on public.items for update
    to authenticated
    using (auth.uid() = donor_id)
    with check (auth.uid() = donor_id);

-- 3. Tambahkan policy DELETE khusus pemilik barang (donor_id = auth.uid())
--    Relasi chat_rooms -> items sudah ON DELETE CASCADE sehingga ruang chat terkait ikut bersih.
drop policy if exists items_delete_own on public.items;

create policy items_delete_own
    on public.items for delete
    to authenticated
    using (auth.uid() = donor_id);

-- 4. Policy DELETE pada Storage bucket item-photos agar foto lama milik user dapat dibersihkan
do $$
begin
    if not exists (
        select 1 from pg_policies
        where schemaname = 'storage'
          and tablename = 'objects'
          and policyname = 'item_photos_auth_delete_own'
    ) then
        create policy item_photos_auth_delete_own
            on storage.objects for delete
            to authenticated
            using (
                bucket_id = 'item-photos'
                and (
                    owner = auth.uid()
                    or split_part(name, '/', 1) = auth.uid()::text
                    or split_part(name, '/', 2) = auth.uid()::text
                )
            );
    end if;
end $$;

-- 5. Trigger: sinkronkan judul & foto barang di chat_rooms saat pendonasi mengedit barang
create or replace function public.sync_chat_rooms_on_item_edit()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if new.title is distinct from old.title or new.photo_url is distinct from old.photo_url then
        update public.chat_rooms
        set item_title = new.title,
            item_photo_url = new.photo_url
        where item_id = new.id;
    end if;
    return new;
end;
$$;

drop trigger if exists trg_items_sync_chat_rooms on public.items;
create trigger trg_items_sync_chat_rooms
    after update of title, photo_url on public.items
    for each row
    execute function public.sync_chat_rooms_on_item_edit();

-- 6. Pastikan grant CRUD lengkap untuk role authenticated
grant select, insert, update, delete on public.items to authenticated;

notify pgrst, 'reload schema';
