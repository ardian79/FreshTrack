package freshtrack

import java.time.LocalDate

object Service {

  private def userToAuth(u: User): AuthenticatedUser =
    AuthenticatedUser(u.id, u.username, u.namaLengkap, u.role)

  private def userToJson(u: AuthenticatedUser): ujson.Obj =
    ujson.Obj("id" -> u.id, "username" -> u.username, "namaLengkap" -> u.namaLengkap, "role" -> u.role.toString)

  private def cariKomoditasDanLahan(komoditasId: Int, lahanId: Int): Either[String, (Komoditas, Lahan)] =
    for {
      k <- Database.ambilSemuaKomoditas().find(_.id == komoditasId).toRight("Komoditas tidak ditemukan atau sudah dihapus.")
      l <- Database.cariLahanById(lahanId).toRight("Lahan tidak ditemukan atau sudah dihapus.")
    } yield (k, l)

  // Higher-Order Function
  private def withEditablePanen(idPanen: Int, actor: AuthenticatedUser)(
      f: (Panen, Batch) => Either[String, Unit]
  ): Either[String, Unit] = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    for {
      panen <- mapPanen.get(idPanen).toRight("Data panen tidak ditemukan.")
      batch <- semuaBatch.find(_.idPanen == idPanen).toRight("Data batch tidak ditemukan.")
      _     <- Logic.validasiHakUbahPanen(actor, panen, batch)
      res   <- f(panen, batch)
    } yield res
  }

  // Autentikasi
  def login(username: String, password: String): Either[String, ujson.Obj] =
    Database.cariUserByUsername(username) match {
      case Some(u) if !u.isActive => Left("Akun Anda sedang dinonaktifkan. Hubungi Admin Gudang.")
      case Some(u) if Auth.verifyPassword(password, u.password) =>
        val auth = userToAuth(u)
        Right(ujson.Obj("token" -> Auth.buatToken(auth), "user" -> userToJson(auth)))
      case _ => Left("Username atau kata sandi salah.")
    }

  def verifikasiSesiAktif(authUser: AuthenticatedUser): Either[String, AuthenticatedUser] =
    Database.cariUserById(authUser.id).filter(_.isActive).map(userToAuth)
      .toRight("Sesi tidak valid atau akun telah dinonaktifkan.")

  // Kelola Petugas
  def ambilSemuaUsers(): ujson.Arr = ujson.Arr.from(
    Database.ambilSemuaUsers().map { u => // Operasi Koleksi Fungsional
      ujson.Obj("id" -> u.id, "username" -> u.username, "namaLengkap" -> u.namaLengkap, "role" -> u.role.toString, "isActive" -> u.isActive)
    }
  )

  private def validasiTeks(raw: String, label: String, max: Int): Either[String, String] = {
    val clean = raw.trim
    if clean.isEmpty then Left(s"$label tidak boleh kosong.")
    else if clean.length > max then Left(s"$label maksimal $max karakter.")
    else Right(clean)
  }

  private def validasiPassword(pw: String, label: String = "Kata sandi"): Either[String, String] =
    if pw.trim.length < 6 then Left(s"$label minimal 6 karakter dan tidak boleh hanya spasi.")
    else if pw.length > 100 then Left(s"$label maksimal 100 karakter.")
    else Right(pw)

  private def validasiKomoditas(nama: String, umur: Int): Either[String, String] =
    for {
      clean <- validasiTeks(nama, "Nama komoditas", 100)
      _     <- Either.cond(umur >= 1 && umur <= 365, (), "Umur simpan harus antara 1 sampai 365 hari.")
    } yield clean

  def tambahPetugas(username: String, password: String, namaLengkap: String): Either[String, Unit] = {
    val cleanUser = username.trim.toLowerCase
    for {
      cleanNama <- validasiTeks(namaLengkap, "Nama lengkap", 100)
      _         <- Either.cond(cleanUser.length >= 3 && !cleanUser.contains(" "), (), "Username minimal 3 karakter dan tanpa spasi.")
      _         <- Either.cond(cleanUser.length <= 50, (), "Username maksimal 50 karakter.")
      _         <- validasiPassword(password)
      _         <- Either.cond(Database.cariUserByUsername(cleanUser).isEmpty, (), s"Username '$cleanUser' sudah digunakan.")
    } yield Database.simpanUser(cleanUser, password, cleanNama, Role.PetugasLapangan)
  }

  def ubahStatusUser(targetId: Int, isActive: Boolean, actor: AuthenticatedUser): Either[String, Unit] =
    if targetId == actor.id && !isActive then Left("Anda tidak dapat menonaktifkan akun Anda sendiri.")
    else
      Database.cariUserById(targetId).toRight("Pengguna tidak ditemukan.").flatMap { target =>
        val activeAdmins = Database.ambilSemuaUsers().count(u => u.role == Role.AdminGudang && u.isActive)
        if target.role == Role.AdminGudang && !isActive && activeAdmins <= 1 then
          Left("Tidak dapat menonaktifkan satu-satunya Admin Gudang aktif.")
        else Right(Database.setUserActive(targetId, isActive))
      }

  def resetPasswordUser(targetId: Int, newPassword: String): Either[String, Unit] =
    for {
      _ <- validasiPassword(newPassword, "Kata sandi baru")
      _ <- Database.cariUserById(targetId).toRight("Pengguna tidak ditemukan.")
    } yield Database.updatePasswordUser(targetId, newPassword)

  // Master Komoditas
  def tambahKomoditas(nama: String, umur: Int): Either[String, Unit] =
    for {
      clean <- validasiKomoditas(nama, umur)
      _     <- Either.cond(!Database.komoditasNamaExists(clean), (), s"Komoditas '$clean' sudah terdaftar.")
    } yield Database.simpanKomoditas(clean, umur)

  def updateKomoditas(id: Int, nama: String, umur: Int): Either[String, Unit] =
    for {
      clean <- validasiKomoditas(nama, umur)
      _     <- Database.cariKomoditasById(id).toRight("Komoditas tidak ditemukan atau sudah dihapus.")
      _     <- Either.cond(!Database.komoditasNamaExists(clean, onlyActive = false, excludeId = id), (), s"Nama komoditas '$clean' sudah digunakan.")
    } yield Database.updateKomoditas(id, clean, umur)

  def hapusKomoditas(id: Int): Either[String, Unit] =
    Database.cariKomoditasById(id).toRight("Komoditas tidak ditemukan atau sudah dihapus.")
      .map(_ => Database.softDeleteKomoditas(id))

  // Master Lahan
  def tambahLahan(nama: String): Either[String, Unit] =
    for {
      clean <- validasiTeks(nama, "Nama lahan", 100)
      _     <- Either.cond(!Database.lahanNamaExists(clean), (), s"Lahan '$clean' sudah terdaftar.")
    } yield Database.simpanLahan(clean)

  def updateLahan(id: Int, nama: String): Either[String, Unit] =
    for {
      clean <- validasiTeks(nama, "Nama lahan", 100)
      _     <- Database.cariLahanById(id).toRight("Lahan tidak ditemukan atau sudah dihapus.")
      _     <- Either.cond(!Database.lahanNamaExists(clean, onlyActive = false, excludeId = id), (), s"Nama lahan '$clean' sudah digunakan.")
    } yield Database.updateLahan(id, clean)

  def hapusLahan(id: Int): Either[String, Unit] =
    Database.cariLahanById(id).toRight("Lahan tidak ditemukan atau sudah dihapus.")
      .map(_ => Database.softDeleteLahan(id))

  // Sinkronisasi Batch
  def sinkronisasiBatchHariIni(): (List[Batch], Map[Int, Panen]) = {
    val mapPanen = Database.ambilSemuaPanen().map(p => p.id -> p).toMap
    val hariIni = LocalDate.now()
    val batchTersinkron = Database.ambilSemuaBatch().flatMap { b => // Operasi Koleksi Fungsional
      mapPanen.get(b.idPanen).map(p => Logic.buatBatch(b.id, p, p.umurSimpanHari, hariIni, b.sudahDikirim))
    }
    (batchTersinkron, mapPanen)
  }

  // Panen
  private def validasiInputPanen(berat: Double, tanggal: LocalDate): Either[String, Unit] =
    if berat.isNaN || berat.isInfinite || berat <= 0 then Left("Berat panen harus lebih dari 0 Kg.")
    else if tanggal.isAfter(LocalDate.now()) then Left("Tanggal panen tidak boleh melebihi hari ini.")
    else Right(())

  def tambahPanenBaru(komoditasId: Int, lahanId: Int, berat: Double, tanggal: LocalDate, actor: AuthenticatedUser): Either[String, Unit] =
    validasiInputPanen(berat, tanggal).flatMap { _ =>
      cariKomoditasDanLahan(komoditasId, lahanId).map { (k, l) =>
        val sisa = Logic.hitungSisaUmur(tanggal, k.umurSimpanHari, LocalDate.now())
        Database.simpanPanenDanBatch(k.id, l.id, l.nama, actor.id, berat, tanggal, sisa, Logic.tentukanStatus(sisa, k.umurSimpanHari))
      }
    }

  def updatePanen(idPanen: Int, komoditasId: Int, lahanId: Int, berat: Double, tanggal: LocalDate, actor: AuthenticatedUser): Either[String, Unit] =
    validasiInputPanen(berat, tanggal).flatMap { _ =>
      withEditablePanen(idPanen, actor) { (_, _) =>
        cariKomoditasDanLahan(komoditasId, lahanId).map { (k, l) =>
          val sisa = Logic.hitungSisaUmur(tanggal, k.umurSimpanHari, LocalDate.now())
          Database.updatePanen(idPanen, k.id, l.id, l.nama, berat, tanggal, sisa, Logic.tentukanStatus(sisa, k.umurSimpanHari))
        }
      }
    }

  def hapusPanen(idPanen: Int, actor: AuthenticatedUser): Either[String, Unit] =
    withEditablePanen(idPanen, actor)((_, _) => Right(Database.hapusPanen(idPanen)))

  def getPanenSaya(userId: Int): ujson.Obj = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val panenSaya = Logic.filterPanenMilikUser(mapPanen.values.toList, userId)
    val mapBatch = semuaBatch.map(b => b.idPanen -> b).toMap

    val items = panenSaya // Function Chaining - Operasi Koleksi Fungsional
      .sortBy(_.id)(Ordering[Int].reverse)
      .flatMap { p =>
        mapBatch.get(p.id).map { b =>
          ujson.Obj(
            "idPanen" -> p.id, "idBatch" -> b.id, "komoditasId" -> p.komoditasId, "komoditas" -> p.komoditas,
            "lahanId" -> p.lahanId.getOrElse(0), "lahan" -> p.lahan, "berat" -> p.beratKg,
            "tanggalPanen" -> p.tanggalPanen.toString, "sisaUmur" -> b.sisaUmurHari,
            "status" -> b.status.toString, "sudahDikirim" -> b.sudahDikirim
          )
        }
      }

    ujson.Obj(
      "totalInput" -> items.size,
      "totalBerat" -> panenSaya.foldLeft(0.0)(_ + _.beratKg),
      "diGudang" -> items.count(!_("sudahDikirim").bool),
      "sudahDikirim" -> items.count(_("sudahDikirim").bool),
      "items" -> ujson.Arr.from(items)
    )
  }

  // Dashboard
  def getDataDashboard(): ujson.Obj = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val (aktif, _) = Logic.pisahkanStatusKirim(semuaBatch)
    val rekap = Logic.rekapStatus(aktif)

    val top3Json = Logic.ambilPrioritasUtama(aktif, 3).flatMap { b =>
      mapPanen.get(b.idPanen).map { p =>
        ujson.Obj(
          "idBatch" -> b.id, "idPanen" -> p.id, "komoditas" -> p.komoditas, "lahan" -> p.lahan,
          "berat" -> p.beratKg, "sisaUmur" -> b.sisaUmurHari, "status" -> b.status.toString
        )
      }
    }

    val beratAktifMap = aktif.flatMap(b => mapPanen.get(b.idPanen).map(p => (p.komoditas, p.beratKg)))
      .groupBy(_._1).view.mapValues(_.map(_._2).sum).toMap

    val volumeKomoditasJson = Database.ambilSemuaKomoditas().sortBy(_.nama).map { k =>
      ujson.Obj("komoditas" -> k.nama, "totalBerat" -> beratAktifMap.getOrElse(k.nama, 0.0))
    }

    val batchTertuaJson: ujson.Value = Logic.cariBatchTertua(aktif)
      .flatMap(b => mapPanen.get(b.idPanen).map(p => ujson.Obj("komoditas" -> p.komoditas, "lahan" -> p.lahan, "sisaUmur" -> b.sisaUmurHari)))
      .getOrElse(ujson.Null)

    ujson.Obj(
      "totalBatchGudang" -> aktif.size,
      "totalBeratGudang" -> Logic.hitungTotalBerat(aktif, mapPanen),
      "totalKritis" -> Logic.filterBatchKritis(aktif).size,
      "rekapSegar" -> rekap.getOrElse(StatusKesegaran.Segar, 0),
      "rekapCukup" -> rekap.getOrElse(StatusKesegaran.Cukup, 0),
      "rekapKritis" -> rekap.getOrElse(StatusKesegaran.Kritis, 0),
      "batchTertua" -> batchTertuaJson,
      "prioritasSingkat" -> ujson.Arr.from(top3Json),
      "volumeKomoditas" -> ujson.Arr.from(volumeKomoditasJson)
    )
  }

  // Prioritas
  def getDaftarPrioritas(filterLahanId: Option[Int] = None): ujson.Arr = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val allowedIds = Logic.filterPanenByLahan(mapPanen.values.toList, filterLahanId).map(_.id).toSet
    val terurut = Logic.urutkanPrioritas(semuaBatch).filter(b => allowedIds.contains(b.idPanen))
    val listJson = Logic.prosesSemuaBatch(terurut) { b =>
      mapPanen.get(b.idPanen).map { p =>
        ujson.Obj(
          "idBatch" -> b.id, "idPanen" -> p.id, "komoditasId" -> p.komoditasId, "komoditas" -> p.komoditas,
          "lahanId" -> p.lahanId.getOrElse(0), "lahan" -> p.lahan, "diinputOleh" -> p.diinputOleh,
          "berat" -> p.beratKg, "tanggalPanen" -> p.tanggalPanen.toString,
          "sisaUmur" -> b.sisaUmurHari, "status" -> b.status.toString
        )
      }
    }.flatten
    ujson.Arr.from(listJson)
  }

  // Pengiriman
  def eksekusiPengiriman(idBatch: Int, tujuan: String, tanggalKirim: LocalDate): Either[String, Batch] =
    for {
      cleanTujuan <- validasiTeks(tujuan, "Lokasi tujuan", 150)
      _           <- Either.cond(!tanggalKirim.isAfter(LocalDate.now()), (), "Tanggal pengiriman tidak boleh melebihi hari ini.")
      (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
      batch       <- semuaBatch.find(_.id == idBatch).toRight("Batch tidak ditemukan.")
      validBatch  <- Logic.validasiPengiriman(batch)
      statusKirim = mapPanen.get(validBatch.idPanen)
        .map(p => Logic.tentukanStatus(Logic.hitungSisaUmur(p.tanggalPanen, p.umurSimpanHari, tanggalKirim), p.umurSimpanHari).toString)
        .getOrElse(validBatch.status.toString)
      _           <- Either.cond(Database.catatPengiriman(validBatch.id, tanggalKirim, cleanTujuan, statusKirim), (), "Gagal menyimpan pengiriman.")
    } yield validBatch

  // Riwayat
  def getRiwayatDanRekap(
      filterBulan: Option[Int],
      filterStatus: Option[String],
      filterTujuan: Option[String],
      filterLahanId: Option[Int] = None
  ): ujson.Obj = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val mapBatch = semuaBatch.map(b => b.id -> b).toMap
    val hasilTelusur = Logic.telusuriRiwayat(Database.ambilSemuaPengiriman(), filterBulan, filterTujuan)

    val riwayatTerfilter = hasilTelusur.flatMap { kirim =>
      for {
        b <- mapBatch.get(kirim.idBatch)
        p <- mapPanen.get(b.idPanen)
        sisaKirim = Logic.hitungSisaUmur(p.tanggalPanen, p.umurSimpanHari, kirim.tanggalKirim)
        stat = StatusKesegaran.values.find(_.toString.equalsIgnoreCase(kirim.statusKirim))
          .getOrElse(Logic.tentukanStatus(sisaKirim, p.umurSimpanHari))
        if Logic.cocokFilterRiwayat(p, stat, filterStatus, filterLahanId)
      } yield (kirim, b, p, stat)
    }

    val batchTerkirim = riwayatTerfilter.map(_._2)
    val jsonRiwayat = riwayatTerfilter.map { (kirim, b, p, stat) =>
      ujson.Obj(
        "idPengiriman" -> kirim.id, "idBatch" -> b.id, "komoditas" -> p.komoditas, "lahan" -> p.lahan,
        "diinputOleh" -> p.diinputOleh, "berat" -> p.beratKg, "tanggalKirim" -> kirim.tanggalKirim.toString,
        "tujuan" -> kirim.tujuan, "statusKesegaran" -> stat.toString
      )
    }

    ujson.Obj(
      "totalBatchTerkirim" -> batchTerkirim.size,
      "totalBeratTerkirim" -> Logic.hitungTotalBerat(batchTerkirim, mapPanen),
      "statusKritis" -> riwayatTerfilter.count(_._4 == StatusKesegaran.Kritis),
      "diselamatkanCukup" -> riwayatTerfilter.count(_._4 == StatusKesegaran.Cukup),
      "diselamatkanSegar" -> riwayatTerfilter.count(_._4 == StatusKesegaran.Segar),
      "riwayat" -> ujson.Arr.from(jsonRiwayat)
    )
  }
}
