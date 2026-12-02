-- ============================================================================
-- BerbagiBarang - Sample Seed Data (Opsional untuk demo & testing)
-- Jalankan SETELAH supabase/schema_pgvector.sql dan minimal sudah ada 1 user
-- terdaftar di Supabase Auth (Authentication -> Users).
-- ============================================================================

do $$
declare
    v_donor_id uuid;
begin
    -- Ambil user pertama yang sudah terdaftar di auth.users
    select id into v_donor_id
    from auth.users
    order by created_at asc
    limit 1;

    if v_donor_id is null then
        raise exception 'Belum ada user di auth.users. Daftar/login dulu di aplikasi, lalu jalankan seed ini lagi.';
    end if;

    -- Hindari duplikasi jika data contoh sudah pernah dimasukkan
    if exists (select 1 from public.items limit 1) then
        raise notice 'Tabel items sudah berisi data, seed dilewati.';
        return;
    end if;

    insert into public.items (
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
        status
    ) values
    (
        'Jaket Denim Biru Ukuran L',
        'Masih sangat bagus dan tebal, jarang dipakai. Cocok untuk kuliah atau berkendara motor.',
        'Pakaian',
        'https://images.unsplash.com/photo-1576995853123-5a10305d93c0?auto=format&fit=crop&w=900&q=80',
        -7.2819,
        112.7953,
        'Keputih',
        'Sukolilo',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Kursi Kayu Belajar Minimalis',
        'Kondisi kokoh, sedikit lecet pemakaian wajar. Gratis buat mahasiswa kos sekitar sini.',
        'Perabot',
        'https://images.unsplash.com/photo-1503602642458-232111445657?auto=format&fit=crop&w=900&q=80',
        -7.2756,
        112.7938,
        'Gebang Putih',
        'Sukolilo',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Paket 4 Buku Pemrograman & Novel',
        'Kumpulan buku bacaan dan pemrograman dasar, halaman masih lengkap dan bersih.',
        'Buku',
        'https://images.unsplash.com/photo-1512820790803-83ca734da794?auto=format&fit=crop&w=900&q=80',
        -7.2692,
        112.7851,
        'Mulyorejo',
        'Mulyorejo',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Headphone Over-Ear Wireless',
        'Suara masih jernih, baterai awet, kabel charger ikut disertakan. Busa telinga sedikit mengelupas.',
        'Elektronik',
        'https://images.unsplash.com/photo-1505740420928-5e560c06d30e?auto=format&fit=crop&w=900&q=80',
        -7.2891,
        112.7782,
        'Nginden Jangkungan',
        'Sukolilo',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Sepatu Sneakers Putih Size 42',
        'Sudah dicuci bersih, sol masih tebal dan nyaman dipakai jalan santai.',
        'Pakaian',
        'https://images.unsplash.com/photo-1542291026-7eec264c27ff?auto=format&fit=crop&w=900&q=80',
        -7.2654,
        112.7521,
        'Gubeng',
        'Gubeng',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Lampu Meja Belajar LED',
        'Nyala terang 3 mode warna, colokan USB. Sangat cocok untuk meja belajar atau kerja malam.',
        'Elektronik',
        'https://images.unsplash.com/photo-1507473885765-e6ed057f782c?auto=format&fit=crop&w=900&q=80',
        -7.2974,
        112.7615,
        'Baratajaya',
        'Gubeng',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Ransel Laptop Kanvas Abu-Abu',
        'Muat laptop 15 inci, resleting lancar semua, siap dipakai sekolah atau kerja.',
        'Lainnya',
        'https://images.unsplash.com/photo-1553062407-98eeb64c6a62?auto=format&fit=crop&w=900&q=80',
        -7.2580,
        112.7689,
        'Pacar Kembang',
        'Tambaksari',
        v_donor_id,
        '6281234567890',
        'tersedia'
    ),
    (
        'Meja Lipat Kayu Anak Kos',
        'Bisa dilipat rapi, permukaan halus, cocok buat belajar lesehan.',
        'Perabot',
        'https://images.unsplash.com/photo-1538688525198-9b88f6f53126?auto=format&fit=crop&w=900&q=80',
        -7.3102,
        112.7810,
        'Rungkut Kidul',
        'Rungkut',
        v_donor_id,
        '6281234567890',
        'sudah_didonasikan'
    );

    raise notice 'Berhasil menambahkan 8 contoh barang donasi! Buka tab Cari Foto -> ketuk ikon Sync untuk mengindeks vektor AI.';
end $$;
