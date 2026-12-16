-- Skema & Migrasi Database FreshTrack (PostgreSQL)
-- Buat database bernama "FreshTrack" terlebih dahulu, lalu jalankan skrip ini.

CREATE TABLE IF NOT EXISTS users (
    id SERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password VARCHAR(100) NOT NULL,
    nama_lengkap VARCHAR(100) NOT NULL,
    role VARCHAR(30) NOT NULL CHECK (role IN ('AdminGudang', 'PetugasLapangan')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS lahan (
    id SERIAL PRIMARY KEY,
    nama VARCHAR(100) NOT NULL UNIQUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE
);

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
    lahan_id INT REFERENCES lahan(id),
    user_id INT REFERENCES users(id),
    berat_kg DOUBLE PRECISION NOT NULL CHECK (berat_kg > 0),
    tanggal_panen DATE NOT NULL
);

ALTER TABLE panen ADD COLUMN IF NOT EXISTS lahan_id INT REFERENCES lahan(id);
ALTER TABLE panen ADD COLUMN IF NOT EXISTS user_id INT REFERENCES users(id);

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

-- Seed master komoditas (diselaraskan dengan data eksisting)
INSERT INTO komoditas (nama, umur_simpan_hari) VALUES
    ('Bayam', 3),
    ('Kangkung', 3),
    ('Stroberi', 4),
    ('Jagung Manis', 5),
    ('Pisang', 6),
    ('Tomat', 7),
    ('Cabai', 10)
ON CONFLICT (nama) DO NOTHING;

-- Seed master lahan + migrasi lahan dari tabel panen eksisting
INSERT INTO lahan (nama) VALUES
    ('Lahan A'),
    ('Lahan B'),
    ('Lahan C'),
    ('Greenhouse 1'),
    ('Greenhouse 2')
ON CONFLICT (nama) DO NOTHING;

INSERT INTO lahan (nama)
SELECT DISTINCT TRIM(lahan)
FROM panen
WHERE TRIM(lahan) <> ''
ON CONFLICT (nama) DO NOTHING;

-- Seed akun awal (1 AdminGudang & 2 PetugasLapangan)
INSERT INTO users (username, password, nama_lengkap, role, is_active) VALUES
    ('admin', 'admin123', 'Rizal Lazuardi', 'AdminGudang', TRUE),
    ('budi', 'petugas123', 'Budi Santoso', 'PetugasLapangan', TRUE),
    ('siti', 'petugas123', 'Siti Aminah', 'PetugasLapangan', TRUE)
ON CONFLICT (username) DO NOTHING;

-- Backfill lahan_id untuk data panen lama yang belum punya lahan_id
UPDATE panen p
SET lahan_id = l.id
FROM lahan l
WHERE p.lahan_id IS NULL AND TRIM(p.lahan) = l.nama;

-- Backfill user_id untuk data panen lama agar audit trail 'Diinput Oleh' terisi realistis
DO $$
DECLARE
    v_admin INT;
    v_budi  INT;
    v_siti  INT;
BEGIN
    SELECT id INTO v_admin FROM users WHERE username = 'admin';
    SELECT id INTO v_budi  FROM users WHERE username = 'budi';
    SELECT id INTO v_siti  FROM users WHERE username = 'siti';

    UPDATE panen
    SET user_id = CASE (id % 3)
        WHEN 0 THEN v_budi
        WHEN 1 THEN v_siti
        ELSE v_admin
    END
    WHERE user_id IS NULL;
END $$;

-- Seed batch aktif terbaru (relatif terhadap CURRENT_DATE) agar Segar, Cukup, dan Kritis muncul saat demo
DO $$
DECLARE
    v_admin INT;
    v_budi  INT;
    v_siti  INT;
    v_bayam INT;
    v_kangkung INT;
    v_stroberi INT;
    v_jagung INT;
    v_pisang INT;
    v_tomat INT;
    v_cabai INT;
    v_la INT;
    v_lb INT;
    v_lc INT;
    v_g1 INT;
    v_g2 INT;
    v_pid INT;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM panen WHERE tanggal_panen >= CURRENT_DATE - INTERVAL '6 days') THEN
        SELECT id INTO v_admin FROM users WHERE username = 'admin';
        SELECT id INTO v_budi  FROM users WHERE username = 'budi';
        SELECT id INTO v_siti  FROM users WHERE username = 'siti';

        SELECT id INTO v_bayam    FROM komoditas WHERE nama = 'Bayam';
        SELECT id INTO v_kangkung FROM komoditas WHERE nama = 'Kangkung';
        SELECT id INTO v_stroberi FROM komoditas WHERE nama = 'Stroberi';
        SELECT id INTO v_jagung   FROM komoditas WHERE nama = 'Jagung Manis';
        SELECT id INTO v_pisang   FROM komoditas WHERE nama = 'Pisang';
        SELECT id INTO v_tomat    FROM komoditas WHERE nama = 'Tomat';
        SELECT id INTO v_cabai    FROM komoditas WHERE nama = 'Cabai';

        SELECT id INTO v_la FROM lahan WHERE nama = 'Lahan A';
        SELECT id INTO v_lb FROM lahan WHERE nama = 'Lahan B';
        SELECT id INTO v_lc FROM lahan WHERE nama = 'Lahan C';
        SELECT id INTO v_g1 FROM lahan WHERE nama = 'Greenhouse 1';
        SELECT id INTO v_g2 FROM lahan WHERE nama = 'Greenhouse 2';

        -- 2 Kritis (sisa 1 hari)
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_bayam, 'Greenhouse 1', v_g1, v_budi, 42.5, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 1, 'Kritis', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_kangkung, 'Lahan A', v_la, v_siti, 36.0, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 1, 'Kritis', FALSE);

        -- 3 Cukup (sisa 2-3 hari)
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_bayam, 'Lahan B', v_lb, v_siti, 51.0, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 2, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_jagung, 'Lahan C', v_lc, v_budi, 95.0, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_pisang, 'Lahan A', v_la, v_admin, 110.5, CURRENT_DATE - 3) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Cukup', FALSE);

        -- 4 Segar (proporsi terbesar, realistis)
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_tomat, 'Greenhouse 1', v_g1, v_budi, 78.0, CURRENT_DATE) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 7, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_cabai, 'Lahan B', v_lb, v_siti, 64.2, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 9, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_stroberi, 'Greenhouse 2', v_g2, v_siti, 33.8, CURRENT_DATE) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 4, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_pisang, 'Lahan C', v_lc, v_budi, 88.0, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 5, 'Segar', FALSE);
    END IF;
END $$;
