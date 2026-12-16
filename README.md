# FreshTrack: Sistem Manajemen Inventaris & Distribusi Pertanian

**FreshTrack** adalah aplikasi berbasis web yang dirancang untuk membantu proses bisnis pertanian industri, khususnya dalam mengelola hasil panen, memantau tingkat kesegaran komoditas, memprioritaskan distribusi berdasarkan sisa umur simpan, dan mencatat riwayat pengiriman secara akurat.

Aplikasi ini dikembangkan sebagai pemenuhan **Final Project Mata Kuliah Pemrograman Fungsional** menggunakan **Scala 3** dengan framework **Cask** dan ORM **Magnum** pada sisi backend, **PostgreSQL** sebagai database, serta **HTML5**, **Tailwind CSS**, **JavaScript (Fetch API)**, dan **Chart.js** pada sisi frontend.

---

## Fitur Utama

1. **Autentikasi & Hak Akses Berbasis Role (RBAC)**  
   Login terpadu menggunakan token HMAC-SHA256 untuk dua role: **Admin Gudang** (akses penuh) dan **Petugas Lapangan** (khusus pencatatan & pengelolaan input panen miliknya sendiri).

2. **Dashboard Interaktif (Admin Gudang)**  
   Menampilkan ringkasan total berat hasil panen, jumlah batch aktif, peringatan dini batch kritis, status kesegaran (*Segar*, *Cukup*, dan *Kritis*), serta grafik distribusi komoditas.

3. **Manajemen Master Komoditas & Master Lahan (Admin Gudang)**  
   Fitur CRUD dengan *soft delete* untuk mengelola daftar komoditas (beserta standar umur simpan) dan daftar blok/lokasi lahan.

4. **Kelola Petugas Lapangan (Admin Gudang)**  
   Menambahkan akun petugas baru, mengaktifkan atau menonaktifkan akun, serta mereset kata sandi pengguna.

5. **Input Hasil Panen & Panen Saya**  
   Mencatat hasil panen baru dengan pilihan dropdown komoditas dan lahan. Sistem menghitung sisa umur simpan dan status kesegaran secara proporsional. Pada menu **Panen Saya**, petugas lapangan dapat memantau, mengubah, atau menghapus inputan miliknya selama batch belum dikirim.

6. **Sistem Prioritas Distribusi (Admin Gudang)**  
   Mengurutkan daftar batch aktif berdasarkan tingkat urgensi (*Kritis*, *Cukup*, *Segar*) dan sisa umur simpan terpendek, dilengkapi filter lahan serta informasi *Diinput Oleh*.

7. **Pengiriman & Riwayat Permanen (Admin Gudang)**  
   Mencatat pengiriman batch ke lokasi tujuan. Data yang sudah dikirim bersifat permanen untuk menjaga integritas riwayat, dan dapat difilter berdasarkan tujuan, lahan, bulan, serta status kesegaran.

---

## Tampilan Antarmuka

### 1. Dashboard Utama

Menampilkan metrik gudang dan grafik distribusi komoditas secara interaktif.

![Dashboard](frontend/images/screenshots/dashboard.webp)

### 2. Daftar Prioritas Pengiriman

Menampilkan daftar batch komoditas yang diurutkan secara otomatis berdasarkan tingkat urgensi distribusi.

![Prioritas Pengiriman](frontend/images/screenshots/prioritas.webp)

### 3. Input Hasil Panen

Formulir untuk menambahkan data hasil panen baru ke dalam sistem.

![Input Panen](frontend/images/screenshots/input-panen.webp)

### 4. Riwayat Pengiriman

Menampilkan riwayat pengiriman komoditas beserta informasi tujuan dan status kesegarannya.

![Riwayat Pengiriman](frontend/images/screenshots/riwayat.webp)

### 5. Manajemen Komoditas

Halaman untuk mengelola daftar komoditas dan mengatur standar umur simpannya.

![Manajemen Komoditas](frontend/images/screenshots/komoditas.webp)

---

## Teknologi yang Digunakan

| Teknologi | Keterangan |
|---|---|
| Scala 3 | Bahasa pemrograman backend (`3.3.3`) |
| Cask | Framework HTTP Server dan Routing (`0.9.2`) |
| Magnum | Micro-ORM Scala 3 untuk query SQL & mapping `DbCodec` (`1.3.1`) |
| PostgreSQL | Database relasional |
| HTML5 & Tailwind CSS | Struktur dan styling antarmuka frontend |
| JavaScript (Fetch API) | Logika interaksi frontend, autentikasi token, dan manipulasi DOM |
| Chart.js | Visualisasi data dalam bentuk grafik |
| Scala CLI | Kompilasi, menjalankan program, dan pengelolaan dependensi Scala |
| MUnit | Framework unit testing (`1.0.0`) |

---

## Implementasi Konsep Pemrograman Fungsional

FreshTrack memisahkan logika fungsional murni dari operasi I/O (pola *Functional Core, Imperative Shell*): logika bisnis murni pada `Logic.scala` dan `Auth.scala`, model imutabel pada `Models.scala`, routing & otorisasi pada `Routes.scala`, serta akses database PostgreSQL via Magnum ORM pada `Database.scala`.

Berikut merupakan implementasi konsep Pemrograman Fungsional yang diterapkan dalam sistem:

| Konsep FP | Implementasi |
|---|---|
| **Pure Function (6+)** | `hitungSisaUmur`, `tentukanStatus`, `buatBatch`, `validasiPengiriman`, `validasiAksesRole`, `validasiHakUbahPanen`, `filterPanenMilikUser`, dan `filterPanenByLahan` pada `Logic.scala`, serta `verifyPassword`, `buatToken`, `ekstrakBearerToken`, dan `verifikasiToken` pada `Auth.scala`. |
| **Immutability (3+)** | Menggunakan `enum` (`StatusKesegaran`, `Role`) dan `case class` imutabel (`Komoditas`, `Lahan`, `User`, `AuthenticatedUser`, `Panen`, `Batch`, `Pengiriman`) pada `Models.scala`, serta `Map` imutabel `bobotUrgensi` pada `Logic.scala`. |
| **First-Class Function** | Menyimpan fungsi sebagai nilai (`fungsiHitungSisa` pada `Logic.scala`, `ambilToken` & `cekToken` pada `Auth.scala`) dan mengembalikan fungsi `Int => StatusKesegaran` dari `aturanProporsional`. |
| **Lambda Expression (2+)** | Menggunakan ekspresi lambda pada operasi koleksi, seperti `filter(b => !b.sudahDikirim)` dan `map((status, daftar) => ...)`. |
| **Higher-Order Function** | `prosesSemuaBatch[A](batches: List[Batch])(f: Batch => A)` pada `Logic.scala`, `read`/`write` pada `Database.scala`, `withEditablePanen` pada `Service.scala`, serta middleware otorisasi `withAuth` dan `withAuthJson` pada `Routes.scala`. |
| **Function Composition** | Menggunakan `.andThen` pada `fungsiHitungSisa.andThen(aturanProporsional(umurSimpan))` di `Logic.scala` dan `ambilToken.andThen(cekToken)` pada `ekstrakDanVerifikasi` di `Auth.scala`. |
| **Function Chaining** | Rangkaian minimal 3 operasi pada `urutkanPrioritas` / `ambilPrioritasUtama` (`.filter(...).sortBy(...).take(jumlah)`), `rekapStatus`, dan `getPanenSaya`. |
| **Operasi Koleksi Fungsional** | Menggunakan `.map`, `.flatMap`, `.filter`, `.groupBy`, `.partition`, dan `.foldLeft` pada `Logic.scala`, `Service.scala`, dan `Routes.scala`. |
| **Rekursi** | Menggunakan fungsi `@tailrec telusuriRiwayat(...)` dan `cariBatchTertua(...)` untuk penelusuran data secara rekursif. |

---

## Struktur Folder

Proyek FreshTrack menggunakan struktur folder yang memisahkan frontend dan backend agar pengembangan lebih terorganisasi.

```text
FreshTrack/
├── frontend/
│   ├── images/
│   │   ├── assets/
│   │   │   ├── banner-farm.webp
│   │   │   ├── empty.webp
│   │   │   ├── gambar-login.webp
│   │   │   ├── logo-hijau.webp
│   │   │   └── logo-putih.webp
│   │   └── screenshots/
│   │       ├── dashboard.webp
│   │       ├── input-panen.webp
│   │       ├── komoditas.webp
│   │       ├── prioritas.webp
│   │       └── riwayat.webp
│   ├── index.html
│   └── script.js
│
├── backend/
│   ├── src/
│   │   ├── main/
│   │   │   ├── resources/
│   │   │   │   └── application.conf
│   │   │   └── scala/
│   │   │       ├── Main.scala
│   │   │       ├── Auth.scala
│   │   │       ├── Database.scala
│   │   │       ├── Models.scala
│   │   │       ├── Logic.scala
│   │   │       ├── Service.scala
│   │   │       └── Routes.scala
│   │   └── test/
│   │       └── scala/
│   │           └── Logic.test.scala
│   └── Project.scala
│
└── database.sql
```

### Penjelasan Struktur

- **frontend/**: Berisi antarmuka pengguna (login & dashboard berbasis role), file HTML, JavaScript (Fetch API), serta aset gambar.
- **backend/**: Berisi seluruh implementasi backend menggunakan Scala 3.
- **Main.scala**: Entry point untuk menjalankan server aplikasi.
- **Auth.scala**: Pembuatan dan verifikasi token bearer HMAC-SHA256 serta verifikasi kata sandi.
- **Database.scala**: Mengelola koneksi PostgreSQL dan query SQL menggunakan ORM Magnum (`DbCodec` & `Transactor`).
- **Models.scala**: Mendefinisikan model data imutabel menggunakan `case class` dan `enum` (`Role`, `StatusKesegaran`, `Komoditas`, `Lahan`, `User`, `AuthenticatedUser`, `Panen`, `Batch`, `Pengiriman`).
- **Logic.scala**: Berisi pure functions, aturan kesegaran proporsional, validasi hak akses/kepemilikan, dan logika bisnis utama.
- **Service.scala**: Menjembatani Routes dengan Logic dan Database.
- **Routes.scala**: Mengelola endpoint API dan middleware otorisasi RBAC menggunakan Cask.
- **Logic.test.scala**: Berisi unit test MUnit untuk menguji logika fungsional, RBAC, dan autentikasi token.
- **application.conf**: Menyimpan konfigurasi koneksi database (`db.url`, `db.user`, `db.password`) dan `auth.secret`.
- **Project.scala**: Menyimpan konfigurasi Scala CLI, seperti versi Scala dan dependensi (`cask`, `postgresql`, `magnum`, `munit`).
- **database.sql**: Berisi skema database (`users`, `lahan`, `komoditas`, `panen`, `batch`, `pengiriman`), migrasi aman, dan data awal (*seed*).

---

## Cara Menjalankan Program

### 1. Prasyarat (Prerequisites)

Pastikan perangkat lunak berikut telah terinstal:

- **JDK (Java Development Kit)** versi 11 atau lebih baru.
- **Scala CLI** versi terbaru atau versi yang kompatibel dengan proyek.
- **PostgreSQL** beserta pgAdmin atau DBeaver.
- **Visual Studio Code** (opsional, untuk melihat dan mengedit kode).

### 2. Setup Database PostgreSQL

1. Buka PostgreSQL melalui pgAdmin atau aplikasi database lainnya.
2. Buat database baru dengan nama `FreshTrack`.
3. Buka file `database.sql`.
4. Jalankan seluruh query SQL di dalam file tersebut pada database `FreshTrack`.
5. Buka file konfigurasi:

   ```text
   backend/src/main/resources/application.conf
   ```

6. Sesuaikan konfigurasi database, terutama `db.user` dan `db.password`, dengan kredensial PostgreSQL pada komputer masing-masing.

### 3. Menjalankan Backend

1. Buka terminal pada direktori utama proyek FreshTrack.
2. Masuk ke direktori backend:

   ```bash
   cd backend
   ```

3. Jalankan server menggunakan Scala CLI:

   ```bash
   scala-cli run .
   ```

4. Tunggu hingga proses kompilasi dan server selesai dijalankan.

   Jika berhasil, server akan berjalan pada alamat:

   ```text
   http://localhost:8000
   ```

   > Proses pertama kali menjalankan Scala CLI mungkin membutuhkan waktu lebih lama karena Scala CLI perlu mengunduh dependensi proyek.

### 4. Membuka Aplikasi & Akun Login Awal

Buka browser seperti Google Chrome, Microsoft Edge, atau Mozilla Firefox, kemudian akses:

```text
http://localhost:8000
```

Gunakan salah satu akun awal (*seed*) dari `database.sql` berikut untuk masuk:

| Role | Username | Kata Sandi | Keterangan |
|---|---|---|---|
| `AdminGudang` | `admin` | `admin123` | Akses penuh (Dashboard, Prioritas, Riwayat, Master Komoditas & Lahan, Kelola Petugas) |
| `PetugasLapangan` | `budi` | `petugas123` | Akses Input Panen & Panen Saya |
| `PetugasLapangan` | `siti` | `petugas123` | Akses Input Panen & Panen Saya |

---

## Menjalankan Unit Test

FreshTrack menyediakan unit testing menggunakan **MUnit** untuk memastikan logika fungsional berjalan sesuai dengan yang diharapkan.

Untuk menjalankan seluruh unit test, buka terminal pada direktori `backend`, kemudian jalankan:

```bash
scala-cli test .
```

Perintah tersebut akan menjalankan seluruh pengujian yang terdapat pada direktori:

```text
backend/src/test/scala/
```

---

## Tim Pengembang

Proyek FreshTrack dikembangkan oleh mahasiswa kelas Pemrograman Fungsional.

| No. | Nama Lengkap | NIM |
|---:|---|---|
| 1 | Reloudryan Rosdi Al Rasyid | 252410103014 |
| 2 | Rizal Lazuardi | 252410103045 |
| 3 | Seto Aji | 252410103072 |
| 4 | Aji Pangestu | 252410103104 |

---

## Penutup

FreshTrack diharapkan dapat membantu meningkatkan efisiensi pengelolaan hasil panen dan distribusi komoditas pertanian melalui pencatatan inventaris yang terstruktur, pemantauan kesegaran komoditas, serta penentuan prioritas pengiriman berdasarkan sisa umur simpan.

Selain menjadi solusi dalam pengelolaan inventaris pertanian, proyek ini juga menjadi implementasi berbagai konsep Pemrograman Fungsional menggunakan Scala 3, khususnya pure function, immutability, higher-order function, function composition, operasi koleksi, dan rekursi.