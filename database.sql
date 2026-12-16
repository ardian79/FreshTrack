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

-- Seed master komoditas
INSERT INTO komoditas (nama, umur_simpan_hari) VALUES
    ('Bayam', 3),
    ('Kangkung', 3),
    ('Stroberi', 4),
    ('Jagung Manis', 5),
    ('Pisang', 6),
    ('Tomat', 7),
    ('Cabai', 10),
    ('Anggur', 10)
ON CONFLICT (nama) DO NOTHING;

-- Seed master lahan + migrasi lahan dari tabel panen eksisting
INSERT INTO lahan (nama) VALUES
    ('Lahan A'),
    ('Lahan B'),
    ('Lahan C'),
    ('Greenhouse 1'),
    ('Greenhouse 2'),
    ('Kebun 1')
ON CONFLICT (nama) DO NOTHING;

INSERT INTO lahan (nama)
SELECT DISTINCT TRIM(lahan)
FROM panen
WHERE TRIM(lahan) <> ''
ON CONFLICT (nama) DO NOTHING;

-- Seed akun awal (1 AdminGudang & 3 PetugasLapangan)
INSERT INTO users (username, password, nama_lengkap, role, is_active) VALUES
    ('admin', 'admin123', 'Rizal Lazuardi', 'AdminGudang', TRUE),
    ('budi', 'petugas123', 'Budi Santoso', 'PetugasLapangan', TRUE),
    ('siti', 'petugas123', 'Siti Aminah', 'PetugasLapangan', TRUE),
    ('andi', 'petugas123', 'Andi Pratama', 'PetugasLapangan', TRUE)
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
    v_andi  INT;
BEGIN
    SELECT id INTO v_admin FROM users WHERE username = 'admin';
    SELECT id INTO v_budi  FROM users WHERE username = 'budi';
    SELECT id INTO v_siti  FROM users WHERE username = 'siti';
    SELECT id INTO v_andi  FROM users WHERE username = 'andi';

    UPDATE panen
    SET user_id = CASE (id % 4)
        WHEN 0 THEN v_budi
        WHEN 1 THEN v_siti
        WHEN 2 THEN v_andi
        ELSE v_admin
    END
    WHERE user_id IS NULL;
END $$;

-- Arsipkan batch lama (> 14 hari) yang belum terkirim agar tidak menumpuk sebagai kadaluarsa di antrean aktif
DO $$
DECLARE
    rec RECORD;
BEGIN
    FOR rec IN
        SELECT b.id AS batch_id, p.tanggal_panen, b.status
        FROM batch b
        JOIN panen p ON p.id = b.panen_id
        WHERE b.sudah_dikirim = FALSE
            AND p.tanggal_panen < CURRENT_DATE - INTERVAL '14 days'
    LOOP
        UPDATE batch SET sudah_dikirim = TRUE WHERE id = rec.batch_id;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim)
        VALUES (rec.batch_id, rec.tanggal_panen + 1, 'Pasar Induk Surabaya', rec.status);
    END LOOP;
END $$;

-- Seed 15 batch aktif proporsional (3 Kritis ~20%, 5 Cukup ~33%, 7 Segar ~47%) + 6 riwayat terbaru
DO $$
DECLARE
    v_admin INT;
    v_budi  INT;
    v_siti  INT;
    v_andi  INT;
    v_bayam INT;
    v_bayam_umur INT;
    v_kangkung INT;
    v_stroberi INT;
    v_jagung INT;
    v_pisang INT;
    v_tomat INT;
    v_cabai INT;
    v_anggur INT;
    v_la INT;
    v_lb INT;
    v_lc INT;
    v_g1 INT;
    v_g2 INT;
    v_k1 INT;
    v_pid INT;
    v_bid INT;
BEGIN
    SELECT id INTO v_admin FROM users WHERE username = 'admin';
    SELECT id INTO v_budi  FROM users WHERE username = 'budi';
    SELECT id INTO v_siti  FROM users WHERE username = 'siti';
    SELECT id INTO v_andi  FROM users WHERE username = 'andi';

    SELECT id, umur_simpan_hari INTO v_bayam, v_bayam_umur FROM komoditas WHERE nama = 'Bayam';
    SELECT id INTO v_kangkung FROM komoditas WHERE nama = 'Kangkung';
    SELECT id INTO v_stroberi FROM komoditas WHERE nama = 'Stroberi';
    SELECT id INTO v_jagung   FROM komoditas WHERE nama = 'Jagung Manis';
    SELECT id INTO v_pisang   FROM komoditas WHERE nama = 'Pisang';
    SELECT id INTO v_tomat    FROM komoditas WHERE nama = 'Tomat';
    SELECT id INTO v_cabai    FROM komoditas WHERE nama = 'Cabai';
    SELECT id INTO v_anggur   FROM komoditas WHERE nama = 'Anggur';

    SELECT id INTO v_la FROM lahan WHERE nama = 'Lahan A';
    SELECT id INTO v_lb FROM lahan WHERE nama = 'Lahan B';
    SELECT id INTO v_lc FROM lahan WHERE nama = 'Lahan C';
    SELECT id INTO v_g1 FROM lahan WHERE nama = 'Greenhouse 1';
    SELECT id INTO v_g2 FROM lahan WHERE nama = 'Greenhouse 2';
    SELECT id INTO v_k1 FROM lahan WHERE nama = 'Kebun 1';

    IF NOT EXISTS (
        SELECT 1
        FROM batch b
        JOIN panen p ON p.id = b.panen_id
        WHERE b.sudah_dikirim = FALSE
            AND p.tanggal_panen >= CURRENT_DATE - INTERVAL '10 days'
    ) THEN
        -- 3 KRITIS (20%): sisa umur <= 1 hari atau rasio <= 25%
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_kangkung, 'Lahan A', v_la, v_siti, 38.5, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 1, 'Kritis', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_stroberi, 'Greenhouse 2', v_g2, v_budi, 29.0, CURRENT_DATE - 3) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 1, 'Kritis', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_cabai, 'Lahan C', v_lc, v_andi, 44.0, CURRENT_DATE - 8) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 2, 'Kritis', FALSE);

        -- 5 CUKUP (33%): rasio sisa umur 26% - 67%
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_bayam, 'Greenhouse 1', v_g1, v_budi, 52.0, CURRENT_DATE - GREATEST(v_bayam_umur - 2, 1)) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 2, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_jagung, 'Lahan B', v_lb, v_siti, 86.5, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_pisang, 'Kebun 1', v_k1, v_andi, 112.0, CURRENT_DATE - 3) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_tomat, 'Lahan A', v_la, v_budi, 68.5, CURRENT_DATE - 3) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 4, 'Cukup', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_cabai, 'Lahan B', v_lb, v_admin, 75.0, CURRENT_DATE - 5) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 5, 'Cukup', FALSE);

        -- 7 SEGAR (47%): rasio sisa umur > 67%
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_bayam, 'Lahan B', v_lb, v_siti, 46.0, CURRENT_DATE) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, v_bayam_umur, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_kangkung, 'Greenhouse 1', v_g1, v_andi, 41.5, CURRENT_DATE) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_stroberi, 'Greenhouse 2', v_g2, v_siti, 34.5, CURRENT_DATE) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 4, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_jagung, 'Lahan C', v_lc, v_budi, 94.0, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 4, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_pisang, 'Kebun 1', v_k1, v_admin, 125.0, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 5, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_tomat, 'Greenhouse 1', v_g1, v_budi, 82.0, CURRENT_DATE - 1) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 6, 'Segar', FALSE);

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_anggur, 'Greenhouse 2', v_g2, v_andi, 58.5, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 8, 'Segar', FALSE);
    END IF;

    -- Seed 6 riwayat pengiriman bulan berjalan (1 Kritis, 2 Cukup, 3 Segar) agar filter bulan ini terisi proporsional
    IF NOT EXISTS (SELECT 1 FROM pengiriman WHERE tanggal_kirim >= CURRENT_DATE - INTERVAL '10 days') THEN
        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_kangkung, 'Lahan A', v_la, v_budi, 45.0, CURRENT_DATE - 4) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 1, 'Kritis', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 2, 'Pasar Induk Malang', 'Kritis');

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_jagung, 'Lahan B', v_lb, v_siti, 72.0, CURRENT_DATE - 5) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 3, 'Cukup', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 3, 'Pasar Keputran Surabaya', 'Cukup');

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_tomat, 'Greenhouse 1', v_g1, v_andi, 64.5, CURRENT_DATE - 5) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 4, 'Cukup', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 2, 'Pasar Besar Pasuruan', 'Cukup');

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_cabai, 'Lahan C', v_lc, v_admin, 58.0, CURRENT_DATE - 3) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 9, 'Segar', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 2, 'Pasar Induk Sidoarjo', 'Segar');

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_pisang, 'Kebun 1', v_k1, v_budi, 105.0, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 5, 'Segar', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 1, 'Pasar Tanjung Jember', 'Segar');

        INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen)
        VALUES (v_anggur, 'Greenhouse 2', v_g2, v_siti, 49.5, CURRENT_DATE - 2) RETURNING id INTO v_pid;
        INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (v_pid, 9, 'Segar', TRUE) RETURNING id INTO v_bid;
        INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (v_bid, CURRENT_DATE - 1, 'Pasar Bandar Kediri', 'Segar');
    END IF;
END $$;
