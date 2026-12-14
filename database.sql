-- Skema Database FreshTrack (PostgreSQL)
-- Buat database bernama "FreshTrack" terlebih dahulu, lalu jalankan skrip ini.

CREATE TABLE IF NOT EXISTS komoditas (
    id SERIAL PRIMARY KEY,
    nama VARCHAR(100) NOT NULL UNIQUE,
    umur_simpan_hari INT NOT NULL CHECK (umur_simpan_hari > 0),
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS panen (
    id SERIAL PRIMARY KEY,
    komoditas_id INT NOT NULL REFERENCES komoditas(id),
    lahan VARCHAR(100) NOT NULL,
    berat_kg DOUBLE PRECISION NOT NULL CHECK (berat_kg > 0),
    tanggal_panen DATE NOT NULL
);

CREATE TABLE IF NOT EXISTS batch (
    id SERIAL PRIMARY KEY,
    panen_id INT NOT NULL REFERENCES panen(id),
    sisa_umur_hari INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    sudah_dikirim BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS pengiriman (
    id SERIAL PRIMARY KEY,
    batch_id INT NOT NULL REFERENCES batch(id),
    tanggal_kirim DATE NOT NULL,
    tujuan VARCHAR(150) NOT NULL,
    status_kirim VARCHAR(20) NOT NULL
);

-- Data awal komoditas (opsional)
INSERT INTO komoditas (nama, umur_simpan_hari) VALUES
    ('Bayam', 3),
    ('Kangkung', 3),
    ('Selada', 5),
    ('Tomat', 7),
    ('Cabai Merah', 10),
    ('Wortel', 14)
ON CONFLICT (nama) DO NOTHING;
