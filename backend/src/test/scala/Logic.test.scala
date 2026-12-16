package freshtrack

import munit.FunSuite
import StatusKesegaran.*
import java.time.LocalDate

class LogicTest extends FunSuite {

  private val hariIni = LocalDate.of(2026, 11, 10)
  private val adminUser = AuthenticatedUser(1, "admin", "Admin Gudang", Role.AdminGudang)
  private val budiUser = AuthenticatedUser(2, "budi", "Budi Santoso", Role.PetugasLapangan)
  private val sitiUser = AuthenticatedUser(3, "siti", "Siti Aminah", Role.PetugasLapangan)

  test("hitungSisaUmur mengembalikan sisa hari yang benar dan tidak negatif") {
    assertEquals(Logic.hitungSisaUmur(LocalDate.of(2026, 11, 7), 5, hariIni), 2)
    assertEquals(Logic.hitungSisaUmur(LocalDate.of(2026, 11, 1), 5, hariIni), 0)
  }

  test("tentukanStatus mengklasifikasikan Kritis, Cukup, dan Segar secara proporsional") {
    assertEquals(Logic.tentukanStatus(0, 7), Kritis)
    assertEquals(Logic.tentukanStatus(1, 7), Kritis)
    assertEquals(Logic.tentukanStatus(3, 7), Cukup)
    assertEquals(Logic.tentukanStatus(5, 7), Segar)
    assertEquals(Logic.tentukanStatus(2, 10), Kritis)
    assertEquals(Logic.tentukanStatus(5, 10), Cukup)
    assertEquals(Logic.tentukanStatus(8, 10), Segar)
  }

  test("tentukanStatus proporsional berlaku konsisten untuk komoditas umur simpan pendek (1-3 hari)") {
    assertEquals(Logic.tentukanStatus(1, 3), Kritis)
    assertEquals(Logic.tentukanStatus(2, 3), Cukup)
    assertEquals(Logic.tentukanStatus(3, 3), Segar)
    assertEquals(Logic.tentukanStatus(2, 2), Segar)
    assertEquals(Logic.tentukanStatus(1, 2), Kritis)
    assertEquals(Logic.tentukanStatus(1, 1), Segar)
  }

  test("buatBatch menggunakan function composition dan aturan proporsional") {
    val panenSawi = Panen(1, 1, "Sawi", 3, "Lahan A", 25.0, LocalDate.of(2026, 11, 10))
    val batchSawi = Logic.buatBatch(10, panenSawi, 3, hariIni)
    assertEquals(batchSawi.sisaUmurHari, 3)
    assertEquals(batchSawi.status, Segar)

    val panenTomat = Panen(2, 2, "Tomat", 7, "Lahan B", 40.0, LocalDate.of(2026, 11, 6))
    val batchTomat = Logic.buatBatch(11, panenTomat, 7, hariIni)
    assertEquals(batchTomat.sisaUmurHari, 3)
    assertEquals(batchTomat.status, Cukup)
  }

  test("urutkanPrioritas dan ambilPrioritasUtama mengurutkan berdasarkan urgensi lalu sisa umur") {
    val batches = List(
      Batch(1, 1, 5, Segar, sudahDikirim = false),
      Batch(2, 2, 1, Kritis, sudahDikirim = false),
      Batch(3, 3, 2, Cukup, sudahDikirim = false),
      Batch(4, 4, 0, Kritis, sudahDikirim = true),
      Batch(5, 5, 0, Kritis, sudahDikirim = false)
    )

    assertEquals(Logic.urutkanPrioritas(batches).map(_.id), List(5, 2, 3, 1))
    assertEquals(Logic.ambilPrioritasUtama(batches, 2).map(_.id), List(5, 2))
  }

  test("filterBatchKritis, validasiPengiriman, dan pisahkanStatusKirim") {
    val b1 = Batch(1, 1, 1, Kritis, sudahDikirim = false)
    val b2 = Batch(2, 2, 0, Kritis, sudahDikirim = true)
    val b3 = Batch(3, 3, 5, Segar, sudahDikirim = false)

    assertEquals(Logic.filterBatchKritis(List(b1, b2, b3)), List(b1))
    assertEquals(Logic.validasiPengiriman(b1), Right(b1))
    assert(Logic.validasiPengiriman(b2).isLeft)

    val (belum, sudah) = Logic.pisahkanStatusKirim(List(b1, b2, b3))
    assertEquals(belum.map(_.id), List(1, 3))
    assertEquals(sudah.map(_.id), List(2))
  }

  test("rekapStatus, hitungTotalBerat, dan prosesSemuaBatch (HOF)") {
    val p1 = Panen(1, 1, "Tomat", 7, "Lahan A", 30.5, hariIni)
    val p2 = Panen(2, 2, "Wortel", 14, "Lahan B", 19.5, hariIni)
    val mapPanen = Map(1 -> p1, 2 -> p2)
    val batches = List(
      Batch(1, 1, 1, Kritis),
      Batch(2, 2, 5, Segar)
    )

    assertEquals(Logic.rekapStatus(batches), Map(Kritis -> 1, Segar -> 1))
    assertEquals(Logic.hitungTotalBerat(batches, mapPanen), 50.0)
    assertEquals(Logic.prosesSemuaBatch(batches)(_.id), List(1, 2))
  }

  test("telusuriRiwayat dan cariBatchTertua bekerja secara rekursif (@tailrec)") {
    val daftarKirim = List(
      Pengiriman(1, 1, LocalDate.of(2026, 10, 5), "Pasar A", "Segar"),
      Pengiriman(2, 2, LocalDate.of(2026, 11, 8), "Pasar B", "Kritis"),
      Pengiriman(3, 3, LocalDate.of(2026, 11, 9), "Pasar C", "Cukup")
    )

    assertEquals(Logic.telusuriRiwayat(daftarKirim, None).map(_.id), List(1, 2, 3))
    assertEquals(Logic.telusuriRiwayat(daftarKirim, Some(11)).map(_.id), List(2, 3))

    val batches = List(
      Batch(1, 1, 4, Segar, sudahDikirim = false),
      Batch(2, 2, 0, Kritis, sudahDikirim = true),
      Batch(3, 3, 1, Kritis, sudahDikirim = false)
    )
    assertEquals(Logic.cariBatchTertua(batches).map(_.id), Some(3))
    assertEquals(Logic.cariBatchTertua(List(Batch(2, 2, 0, Kritis, sudahDikirim = true))), None)
  }

  test("parseRole dan validasiAksesRole memverifikasi hak akses berbasis role") {
    assertEquals(Logic.parseRole("AdminGudang"), Some(Role.AdminGudang))
    assertEquals(Logic.parseRole(" petugaslapangan "), Some(Role.PetugasLapangan))
    assertEquals(Logic.parseRole("Guest"), None)

    assertEquals(Logic.validasiAksesRole(adminUser, Set(Role.AdminGudang)), Right(adminUser))
    assert(Logic.validasiAksesRole(budiUser, Set(Role.AdminGudang)).isLeft)
    assertEquals(Logic.validasiAksesRole(budiUser, Set(Role.AdminGudang, Role.PetugasLapangan)), Right(budiUser))
  }

  test("validasiHakUbahPanen menjaga kepemilikan petugas dan sifat permanen batch terkirim") {
    val panenBudi = Panen(10, 1, "Bayam", 3, "Lahan A", 12.0, hariIni, Some(1), Some(budiUser.id), budiUser.namaLengkap)
    val batchAktif = Batch(10, 10, 2, Cukup, sudahDikirim = false)
    val batchTerkirim = Batch(11, 10, 2, Cukup, sudahDikirim = true)

    assertEquals(Logic.validasiHakUbahPanen(budiUser, panenBudi, batchAktif), Right(panenBudi))
    assert(Logic.validasiHakUbahPanen(sitiUser, panenBudi, batchAktif).isLeft)
    assertEquals(Logic.validasiHakUbahPanen(adminUser, panenBudi, batchAktif), Right(panenBudi))

    // Batch sudah dikirim bersifat permanen untuk Petugas maupun Admin
    assert(Logic.validasiHakUbahPanen(budiUser, panenBudi, batchTerkirim).isLeft)
    assert(Logic.validasiHakUbahPanen(adminUser, panenBudi, batchTerkirim).isLeft)
  }

  test("filterPanenMilikUser dan filterPanenByLahan menyaring data panen secara murni") {
    val p1 = Panen(1, 1, "Bayam", 3, "Lahan A", 10.0, hariIni, Some(1), Some(2), "Budi")
    val p2 = Panen(2, 2, "Tomat", 7, "Lahan B", 20.0, hariIni, Some(2), Some(3), "Siti")
    val p3 = Panen(3, 3, "Cabai", 10, "Lahan A", 15.0, hariIni, Some(1), Some(3), "Siti")
    val daftar = List(p1, p2, p3)

    assertEquals(Logic.filterPanenMilikUser(daftar, 2).map(_.id), List(1))
    assertEquals(Logic.filterPanenMilikUser(daftar, 3).map(_.id), List(2, 3))
    assertEquals(Logic.filterPanenByLahan(daftar, None).map(_.id), List(1, 2, 3))
    assertEquals(Logic.filterPanenByLahan(daftar, Some(1)).map(_.id), List(1, 3))
  }

  test("cocokFilterRiwayat menyaring status, pencarian tujuan, dan lahan secara murni") {
    val panen = Panen(1, 1, "Tomat", 7, "Lahan A", 20.0, hariIni, Some(1), Some(2), "Budi")
    val kirim = Pengiriman(1, 1, hariIni, "Surabaya", "Cukup")

    assert(Logic.cocokFilterRiwayat(kirim, panen, Cukup, Some("cukup"), Some("sura"), Some(1)))
    assert(!Logic.cocokFilterRiwayat(kirim, panen, Cukup, Some("Segar"), None, None))
    assert(!Logic.cocokFilterRiwayat(kirim, panen, Cukup, None, Some("Malang"), None))
    assert(!Logic.cocokFilterRiwayat(kirim, panen, Cukup, None, None, Some(2)))
  }

  test("Auth verifyPassword, buatToken, dan ekstrakDanVerifikasi") {
    assert(Auth.verifyPassword("rahasia123", "rahasia123"))
    assert(!Auth.verifyPassword("salah", "rahasia123"))

    val secret = "test-secret-key"
    val now = 1700000000L
    val token = Auth.buatToken(budiUser, secret = secret, ttlSeconds = 3600L, nowEpoch = now)
    val verifier = Auth.ekstrakDanVerifikasi(secret = secret, nowEpoch = now + 60)

    assertEquals(verifier(Some(s"Bearer $token")), Right(budiUser))
    assert(verifier(None).isLeft)
    assert(verifier(Some("Basic abc")).isLeft)
    assert(Auth.verifikasiToken(token, secret = "wrong-secret", nowEpoch = now + 60).isLeft)
    assert(Auth.verifikasiToken(token, secret = secret, nowEpoch = now + 7200).isLeft)
    assert(Auth.verifikasiToken(token + "x", secret = secret, nowEpoch = now + 60).isLeft)
  }
}
