package freshtrack

import munit.FunSuite
import StatusKesegaran.*
import java.time.LocalDate

class LogicTest extends FunSuite {

  private val hariIni = LocalDate.of(2026, 11, 10)

  test("hitungSisaUmur mengembalikan sisa hari yang benar dan tidak negatif") {
    assertEquals(Logic.hitungSisaUmur(LocalDate.of(2026, 11, 7), 5, hariIni), 2)
    assertEquals(Logic.hitungSisaUmur(LocalDate.of(2026, 11, 1), 5, hariIni), 0)
  }

  test("tentukanStatus standar mengklasifikasikan Kritis, Cukup, dan Segar") {
    assertEquals(Logic.tentukanStatus(0), Kritis)
    assertEquals(Logic.tentukanStatus(1), Kritis)
    assertEquals(Logic.tentukanStatus(2), Cukup)
    assertEquals(Logic.tentukanStatus(3), Cukup)
    assertEquals(Logic.tentukanStatus(4), Segar)
    assertEquals(Logic.tentukanStatus(10), Segar)
  }

  test("tentukanStatus sensitif berlaku untuk Bayam dan Kangkung") {
    assertEquals(Logic.tentukanStatus(1, "Bayam"), Kritis)
    assertEquals(Logic.tentukanStatus(2, "Bayam"), Cukup)
    assertEquals(Logic.tentukanStatus(3, "Bayam"), Segar)
    assertEquals(Logic.tentukanStatus(3, "Kangkung"), Segar)
    assertEquals(Logic.tentukanStatus(3, "Tomat"), Cukup)
  }

  test("buatBatch menggunakan function composition dan aturan komoditas") {
    val panenBayam = Panen(1, 1, "Bayam", 4, "Lahan A", 25.0, LocalDate.of(2026, 11, 9))
    val batchBayam = Logic.buatBatch(10, panenBayam, 4, hariIni)
    assertEquals(batchBayam.sisaUmurHari, 3)
    assertEquals(batchBayam.status, Segar)

    val panenTomat = Panen(2, 2, "Tomat", 4, "Lahan B", 40.0, LocalDate.of(2026, 11, 9))
    val batchTomat = Logic.buatBatch(11, panenTomat, 4, hariIni)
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
}
