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

  // Immutability - Immutable Map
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
      .filter(batch => !batch.sudahDikirim)
      .sortBy(batch => (bobotUrgensi(batch.status), batch.sisaUmurHari))

  // Pure Function - Function Chaining - Lambda Expression - Operasi Koleksi Fungsional
  def ambilPrioritasUtama(batches: List[Batch], jumlah: Int): List[Batch] =
    batches
      .filter(batch => !batch.sudahDikirim)
      .sortBy(batch => (bobotUrgensi(batch.status), batch.sisaUmurHari))
      .take(jumlah)

  // Pure Function - Lambda Expression - Operasi Koleksi Fungsional
  def filterBatchKritis(batches: List[Batch]): List[Batch] =
    batches.filter(batch => !batch.sudahDikirim && batch.status == Kritis)

  // Pure Function - Either
  def validasiPengiriman(batch: Batch): Either[String, Batch] =
    if batch.sudahDikirim then
      Left("Batch sudah pernah dikirim sebelumnya.")
    else
      Right(batch)

  // Pure Function - Operasi Koleksi Fungsional (Partition)
  def pisahkanStatusKirim(batches: List[Batch]): (List[Batch], List[Batch]) =
    batches.partition(batch => !batch.sudahDikirim)

  // Pure Function - Function Chaining - Lambda Expression - Operasi Koleksi Fungsional
  def rekapStatus(batches: List[Batch]): Map[StatusKesegaran, Int] =
    batches
      .groupBy(batch => batch.status)
      .map((status, daftar) => (status, daftar.size))

  // Pure Function - Fold Left - Operasi Koleksi Fungsional
  def hitungTotalBerat(batches: List[Batch], mapPanen: Map[Int, Panen]): Double =
    batches.foldLeft(0.0) { (total, batch) =>
      val berat = mapPanen.get(batch.idPanen).map(_.beratKg).getOrElse(0.0)
      total + berat
    }

  // Higher-Order Function - Lambda Expression - Operasi Koleksi Fungsional
  def prosesSemuaBatch[A](batches: List[Batch])(fungsi: Batch => A): List[A] =
    batches.map(batch => fungsi(batch))

  // Pure Function - Tail Rekursi - Pattern Matching - Option
  @tailrec
  def telusuriRiwayat(
      daftarPengiriman: List[Pengiriman],
      filterBulan: Option[Int],
      filterTujuan: Option[String] = None,
      akumulator: List[Pengiriman] = Nil
  ): List[Pengiriman] =
    daftarPengiriman match {
      case Nil => akumulator.reverse
      case head :: tail =>
        val cocokBulan = filterBulan.forall(bulan => head.tanggalKirim.getMonthValue == bulan)
        val cocokTujuan = filterTujuan.forall(tujuan => tujuan.trim.isEmpty || head.tujuan.toLowerCase.contains(tujuan.trim.toLowerCase))
        if cocokBulan && cocokTujuan then telusuriRiwayat(tail, filterBulan, filterTujuan, head :: akumulator)
        else telusuriRiwayat(tail, filterBulan, filterTujuan, akumulator)
    }

  // Pure Function - Tail Rekursi - Pattern Matching - Option
  def cariBatchTertua(batches: List[Batch]): Option[Batch] = {
    val aktif = batches.filter(batch => !batch.sudahDikirim)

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

  // Pure Function - Option - Lambda Expression - Operasi Koleksi Fungsional
  def parseRole(raw: String): Option[Role] =
    Role.values.find(_.toString.equalsIgnoreCase(raw.trim))

  // Pure Function - Either
  def validasiAksesRole(user: AuthenticatedUser, allowedRoles: Set[Role]): Either[String, AuthenticatedUser] =
    if allowedRoles.contains(user.role) then Right(user)
    else Left("Anda tidak memiliki izin akses untuk fitur ini.")

  // Pure Function - Either - Option
  def validasiHakUbahPanen(user: AuthenticatedUser, panen: Panen, batch: Batch): Either[String, Panen] =
    if batch.sudahDikirim then
      Left("Batch yang sudah dikirim bersifat permanen dan tidak dapat diubah atau dihapus.")
    else if user.role == Role.AdminGudang then
      Right(panen)
    else if panen.userId.contains(user.id) then
      Right(panen)
    else
      Left("Anda hanya dapat mengubah atau menghapus data panen yang Anda input sendiri.")

  // Pure Function - Lambda Expression - Operasi Koleksi Fungsional
  def filterPanenMilikUser(daftarPanen: List[Panen], userId: Int): List[Panen] =
    daftarPanen.filter(panen => panen.userId.contains(userId))

  // Pure Function - Option - Pattern Matching - Lambda Expression - Operasi Koleksi Fungsional
  def filterPanenByLahan(daftarPanen: List[Panen], filterLahanId: Option[Int]): List[Panen] =
    filterLahanId match {
      case None          => daftarPanen
      case Some(lahanId) => daftarPanen.filter(panen => panen.lahanId.contains(lahanId))
    }

  // Pure Function - Option - Lambda Expression
  def cocokFilterRiwayat(
      panen: Panen,
      status: StatusKesegaran,
      filterStatus: Option[String],
      filterLahanId: Option[Int]
  ): Boolean =
    filterStatus.forall(teksStatus => teksStatus.isEmpty || status.toString.equalsIgnoreCase(teksStatus.trim)) &&
      filterLahanId.forall(lahanId => panen.lahanId.contains(lahanId))
}
