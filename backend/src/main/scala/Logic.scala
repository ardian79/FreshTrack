package freshtrack

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import scala.annotation.tailrec
import StatusKesegaran.*

object Logic {

  // First-Class Function - Higher-Order Function
  def aturanProporsional(umurSimpan: Int): Int => StatusKesegaran = (sisa: Int) =>
    if sisa <= 0 then Kritis
    else if sisa >= umurSimpan then Segar
    else
      val rasio = sisa.toDouble / math.max(umurSimpan, 1)
      if (sisa <= 1 && umurSimpan > 1) || rasio <= 0.25 then Kritis
      else if rasio <= 0.67 then Cukup
      else Segar

  // Immutability
  private val bobotUrgensi: Map[StatusKesegaran, Int] = Map(
    Kritis -> 1,
    Cukup  -> 2,
    Segar  -> 3
  )

  // Pure Function
  def hitungSisaUmur(tanggalPanen: LocalDate, umurSimpan: Int, hariIni: LocalDate): Int = {
    val selisih = ChronoUnit.DAYS.between(tanggalPanen, hariIni).toInt
    val sisa = umurSimpan - selisih
    if (sisa < 0) 0 else sisa
  }

  // Pure Function
  def tentukanStatus(sisaUmur: Int, umurSimpan: Int = 7): StatusKesegaran =
    aturanProporsional(umurSimpan)(sisaUmur)

  // Pure Function
  def buatBatch(idBatch: Int, panen: Panen, umurSimpan: Int, hariIni: LocalDate, sudahDikirim: Boolean = false): Batch = {
    // First-Class Function - Lambda Expression
    val fungsiHitungSisa: Int => Int = (batasUmur: Int) =>
      hitungSisaUmur(panen.tanggalPanen, batasUmur, hariIni)

    // Function Composition
    val fungsiKomposisiStatus: Int => StatusKesegaran =
      fungsiHitungSisa.andThen(aturanProporsional(umurSimpan))

    val sisaHari = fungsiHitungSisa(umurSimpan)
    val statusBatch = fungsiKomposisiStatus(umurSimpan)

    Batch(
      id = idBatch,
      idPanen = panen.id,
      sisaUmurHari = sisaHari,
      status = statusBatch,
      sudahDikirim = sudahDikirim
    )
  }

  // Pure Function - Function Chaining - Lambda Expression - Operasi Koleksi Fungsional
  def urutkanPrioritas(batches: List[Batch]): List[Batch] =
    batches
      .filter(b => !b.sudahDikirim)
      .sortBy(b => (bobotUrgensi(b.status), b.sisaUmurHari))

  // Pure Function - Function Chaining - Lambda Expression
  def ambilPrioritasUtama(batches: List[Batch], jumlah: Int): List[Batch] =
    batches
      .filter(b => !b.sudahDikirim)
      .sortBy(b => (bobotUrgensi(b.status), b.sisaUmurHari))
      .take(jumlah)

  // Pure Function - Lambda Expression - Operasi Koleksi Fungsional
  def filterBatchKritis(batches: List[Batch]): List[Batch] =
    batches.filter(b => !b.sudahDikirim && b.status == Kritis)

  // Pure Function
  def validasiPengiriman(batch: Batch): Either[String, Batch] =
    if batch.sudahDikirim then
      Left("Batch sudah pernah dikirim sebelumnya.")
    else
      Right(batch)

  // Pure Function - Operasi Koleksi Fungsional
  def pisahkanStatusKirim(batches: List[Batch]): (List[Batch], List[Batch]) =
    batches.partition(b => !b.sudahDikirim)

  // Pure Function - Function Chaining - Operasi Koleksi Fungsional - Lambda Expression
  def rekapStatus(batches: List[Batch]): Map[StatusKesegaran, Int] =
    batches
      .groupBy(b => b.status)
      .map((status, daftar) => (status, daftar.size))

  // Pure Function - Operasi Koleksi Fungsional
  def hitungTotalBerat(batches: List[Batch], mapPanen: Map[Int, Panen]): Double =
    batches.foldLeft(0.0) { (total, batch) =>
      val berat = mapPanen.get(batch.idPanen).map(_.beratKg).getOrElse(0.0)
      total + berat
    }

  // Higher-Order Function
  def prosesSemuaBatch[A](batches: List[Batch])(f: Batch => A): List[A] =
    batches.map(b => f(b))

  // Pure Function - Tail Rekursi
  @tailrec
  def telusuriRiwayat(
      daftarPengiriman: List[Pengiriman],
      filterBulan: Option[Int],
      akumulator: List[Pengiriman] = Nil
  ): List[Pengiriman] =
    daftarPengiriman match {
      case Nil => akumulator.reverse
      case head :: tail =>
        val cocok = filterBulan match {
          case None        => true
          case Some(bulan) => head.tanggalKirim.getMonthValue == bulan
        }
        if cocok then telusuriRiwayat(tail, filterBulan, head :: akumulator)
        else telusuriRiwayat(tail, filterBulan, akumulator)
    }

  // Pure Function - Tail Rekursi
  def cariBatchTertua(batches: List[Batch]): Option[Batch] = {
    val aktif = batches.filter(b => !b.sudahDikirim)

    @tailrec
    def telusuri(sisa: List[Batch], kandidat: Batch): Batch =
      sisa match {
        case Nil => kandidat
        case head :: tail =>
          val terpilih = if head.sisaUmurHari < kandidat.sisaUmurHari then head else kandidat
          telusuri(tail, terpilih)
      }

    aktif match {
      case Nil          => None
      case head :: tail => Some(telusuri(tail, head))
    }
  }

  // Pure Function
  def parseRole(raw: String): Option[Role] =
    Role.values.find(_.toString.equalsIgnoreCase(raw.trim))

  // Pure Function
  def validasiAksesRole(user: AuthenticatedUser, allowedRoles: Set[Role]): Either[String, AuthenticatedUser] =
    if allowedRoles.contains(user.role) then Right(user)
    else Left("Anda tidak memiliki izin akses untuk fitur ini.")

  // Pure Function
  def validasiHakUbahPanen(user: AuthenticatedUser, panen: Panen, batch: Batch): Either[String, Panen] =
    if batch.sudahDikirim then
      Left("Batch yang sudah dikirim bersifat permanen dan tidak dapat diubah atau dihapus.")
    else if user.role == Role.AdminGudang then
      Right(panen)
    else if panen.userId.contains(user.id) then
      Right(panen)
    else
      Left("Anda hanya dapat mengubah atau menghapus data panen yang Anda input sendiri.")

  // Pure Function - Operasi Koleksi Fungsional
  def filterPanenMilikUser(daftarPanen: List[Panen], userId: Int): List[Panen] =
    daftarPanen.filter(p => p.userId.contains(userId))

  // Pure Function - Operasi Koleksi Fungsional
  def filterPanenByLahan(daftarPanen: List[Panen], filterLahanId: Option[Int]): List[Panen] =
    filterLahanId match {
      case None          => daftarPanen
      case Some(lahanId) => daftarPanen.filter(p => p.lahanId.contains(lahanId))
    }

  // Pure Function
  def cocokFilterRiwayat(
      kirim: Pengiriman,
      panen: Panen,
      status: StatusKesegaran,
      filterStatus: Option[String],
      filterTujuan: Option[String],
      filterLahanId: Option[Int]
  ): Boolean =
    filterStatus.forall(st => st.isEmpty || status.toString.equalsIgnoreCase(st.trim)) &&
      filterTujuan.forall(tj => tj.isEmpty || kirim.tujuan.toLowerCase.contains(tj.trim.toLowerCase)) &&
      filterLahanId.forall(lid => panen.lahanId.contains(lid))
}
