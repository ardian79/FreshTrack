package freshtrack

import java.time.LocalDate

object Service {

  private def userToAuth(user: User): AuthenticatedUser =
    AuthenticatedUser(user.id, user.username, user.namaLengkap, user.role)

  private def userToJson(user: AuthenticatedUser): ujson.Obj =
    ujson.Obj("id" -> user.id, "username" -> user.username, "namaLengkap" -> user.namaLengkap, "role" -> user.role.toString)

  private def cariKomoditasDanLahan(komoditasId: Int, lahanId: Int): Either[String, (Komoditas, Lahan)] =
    for {
      komoditas <- Database.ambilSemuaKomoditas().find(_.id == komoditasId).toRight("Komoditas tidak ditemukan atau sudah dihapus.")
      lahan     <- Database.cariLahanById(lahanId).toRight("Lahan tidak ditemukan atau sudah dihapus.")
    } yield (komoditas, lahan)

  // Higher-Order Function
  private def withEditablePanen(idPanen: Int, actor: AuthenticatedUser)(
      action: (Panen, Batch) => Either[String, Unit]
  ): Either[String, Unit] = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    for {
      panen  <- mapPanen.get(idPanen).toRight("Data panen tidak ditemukan.")
      batch  <- semuaBatch.find(_.idPanen == idPanen).toRight("Data batch tidak ditemukan.")
      _      <- Logic.validasiHakUbahPanen(actor, panen, batch)
      result <- action(panen, batch)
    } yield result
  }

  // Autentikasi
  def login(username: String, password: String): Either[String, ujson.Obj] =
    Database.cariUserByUsername(username) match {
      case Some(user) if !user.isActive => Left("Akun Anda sedang dinonaktifkan. Hubungi Admin Gudang.")
      case Some(user) if Auth.verifyPassword(password, user.password) =>
        val authUser = userToAuth(user)
        Right(ujson.Obj("token" -> Auth.buatToken(authUser), "user" -> userToJson(authUser)))
      case _ => Left("Username atau kata sandi salah.")
    }

  def verifikasiSesiAktif(authUser: AuthenticatedUser): Either[String, AuthenticatedUser] =
    Database.cariUserById(authUser.id).filter(_.isActive).map(userToAuth)
      .toRight("Sesi tidak valid atau akun telah dinonaktifkan.")

  // Kelola Petugas
  def ambilSemuaUsers(): ujson.Arr = ujson.Arr.from(
    Database.ambilSemuaUsers().map { user => // Operasi Koleksi Fungsional
      ujson.Obj("id" -> user.id, "username" -> user.username, "namaLengkap" -> user.namaLengkap, "role" -> user.role.toString, "isActive" -> user.isActive)
    }
  )

  private def validasiTeks(rawText: String, label: String, maxLength: Int): Either[String, String] = {
    val cleanText = rawText.trim
    if cleanText.isEmpty then Left(s"$label tidak boleh kosong.")
    else if cleanText.length > maxLength then Left(s"$label maksimal $maxLength karakter.")
    else Right(cleanText)
  }

  private def validasiPassword(password: String, label: String = "Kata sandi"): Either[String, String] =
    if password.trim.length < 6 then Left(s"$label minimal 6 karakter dan tidak boleh hanya spasi.")
    else if password.length > 100 then Left(s"$label maksimal 100 karakter.")
    else Right(password)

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
        val activeAdmins = Database.ambilSemuaUsers().count(user => user.role == Role.AdminGudang && user.isActive)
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
    val mapPanen = Database.ambilSemuaPanen().map(panen => panen.id -> panen).toMap
    val hariIni = LocalDate.now()
    val batchTersinkron = Database.ambilSemuaBatch().flatMap { batch => // Operasi Koleksi Fungsional
      mapPanen.get(batch.idPanen).map(panen => Logic.buatBatch(batch.id, panen, panen.umurSimpanHari, hariIni, batch.sudahDikirim))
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
      cariKomoditasDanLahan(komoditasId, lahanId).map { (komoditas, lahan) =>
        val sisaUmur = Logic.hitungSisaUmur(tanggal, komoditas.umurSimpanHari, LocalDate.now())
        Database.simpanPanenDanBatch(komoditas.id, lahan.id, lahan.nama, actor.id, berat, tanggal, sisaUmur, Logic.tentukanStatus(sisaUmur, komoditas.umurSimpanHari))
      }
    }

  def updatePanen(idPanen: Int, komoditasId: Int, lahanId: Int, berat: Double, tanggal: LocalDate, actor: AuthenticatedUser): Either[String, Unit] =
    validasiInputPanen(berat, tanggal).flatMap { _ =>
      withEditablePanen(idPanen, actor) { (_, _) =>
        cariKomoditasDanLahan(komoditasId, lahanId).map { (komoditas, lahan) =>
          val sisaUmur = Logic.hitungSisaUmur(tanggal, komoditas.umurSimpanHari, LocalDate.now())
          Database.updatePanen(idPanen, komoditas.id, lahan.id, lahan.nama, berat, tanggal, sisaUmur, Logic.tentukanStatus(sisaUmur, komoditas.umurSimpanHari))
        }
      }
    }

  def hapusPanen(idPanen: Int, actor: AuthenticatedUser): Either[String, Unit] =
    withEditablePanen(idPanen, actor)((_, _) => Right(Database.hapusPanen(idPanen)))

  def getPanenSaya(userId: Int): ujson.Obj = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val panenSaya = Logic.filterPanenMilikUser(mapPanen.values.toList, userId)
    val mapBatch = semuaBatch.map(batch => batch.idPanen -> batch).toMap

    val items = panenSaya // Function Chaining - Operasi Koleksi Fungsional
      .sortBy(_.id)(Ordering[Int].reverse)
      .flatMap { panen =>
        mapBatch.get(panen.id).map { batch =>
          ujson.Obj(
            "idPanen" -> panen.id, "idBatch" -> batch.id, "komoditasId" -> panen.komoditasId, "komoditas" -> panen.komoditas,
            "lahanId" -> panen.lahanId.getOrElse(0), "lahan" -> panen.lahan, "berat" -> panen.beratKg,
            "tanggalPanen" -> panen.tanggalPanen.toString, "sisaUmur" -> batch.sisaUmurHari,
            "status" -> batch.status.toString, "sudahDikirim" -> batch.sudahDikirim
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

    val top3Json = Logic.ambilPrioritasUtama(aktif, 3).flatMap { batch =>
      mapPanen.get(batch.idPanen).map { panen =>
        ujson.Obj(
          "idBatch" -> batch.id, "idPanen" -> panen.id, "komoditas" -> panen.komoditas, "lahan" -> panen.lahan,
          "berat" -> panen.beratKg, "sisaUmur" -> batch.sisaUmurHari, "status" -> batch.status.toString
        )
      }
    }

    val beratAktifMap = aktif.flatMap(batch => mapPanen.get(batch.idPanen).map(panen => (panen.komoditas, panen.beratKg)))
      .groupBy(_._1).view.mapValues(_.map(_._2).sum).toMap

    val volumeKomoditasJson = Database.ambilSemuaKomoditas().sortBy(_.nama).map { komoditas =>
      ujson.Obj("komoditas" -> komoditas.nama, "totalBerat" -> beratAktifMap.getOrElse(komoditas.nama, 0.0))
    }

    val batchTertuaJson: ujson.Value = Logic.cariBatchTertua(aktif)
      .flatMap(batch => mapPanen.get(batch.idPanen).map(panen => ujson.Obj("komoditas" -> panen.komoditas, "lahan" -> panen.lahan, "sisaUmur" -> batch.sisaUmurHari)))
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
    val terurut = Logic.urutkanPrioritas(semuaBatch).filter(batch => allowedIds.contains(batch.idPanen))
    val listJson = Logic.prosesSemuaBatch(terurut) { batch =>
      mapPanen.get(batch.idPanen).map { panen =>
        ujson.Obj(
          "idBatch" -> batch.id, "idPanen" -> panen.id, "komoditasId" -> panen.komoditasId, "komoditas" -> panen.komoditas,
          "lahanId" -> panen.lahanId.getOrElse(0), "lahan" -> panen.lahan, "diinputOleh" -> panen.diinputOleh,
          "berat" -> panen.beratKg, "tanggalPanen" -> panen.tanggalPanen.toString,
          "sisaUmur" -> batch.sisaUmurHari, "status" -> batch.status.toString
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
        .map(panen => Logic.tentukanStatus(Logic.hitungSisaUmur(panen.tanggalPanen, panen.umurSimpanHari, tanggalKirim), panen.umurSimpanHari).toString)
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
    val mapBatch = semuaBatch.map(batch => batch.id -> batch).toMap
    val hasilTelusur = Logic.telusuriRiwayat(Database.ambilSemuaPengiriman(), filterBulan, filterTujuan)

    val riwayatTerfilter = hasilTelusur.flatMap { pengiriman =>
      for {
        batch <- mapBatch.get(pengiriman.idBatch)
        panen <- mapPanen.get(batch.idPanen)
        sisaKirim = Logic.hitungSisaUmur(panen.tanggalPanen, panen.umurSimpanHari, pengiriman.tanggalKirim)
        statusKesegaran = StatusKesegaran.values.find(_.toString.equalsIgnoreCase(pengiriman.statusKirim))
          .getOrElse(Logic.tentukanStatus(sisaKirim, panen.umurSimpanHari))
        if Logic.cocokFilterRiwayat(panen, statusKesegaran, filterStatus, filterLahanId)
      } yield (pengiriman, batch, panen, statusKesegaran)
    }

    val batchTerkirim = riwayatTerfilter.map(_._2)
    val jsonRiwayat = riwayatTerfilter.map { (pengiriman, batch, panen, statusKesegaran) =>
      ujson.Obj(
        "idPengiriman" -> pengiriman.id, "idBatch" -> batch.id, "komoditas" -> panen.komoditas, "lahan" -> panen.lahan,
        "diinputOleh" -> panen.diinputOleh, "berat" -> panen.beratKg, "tanggalKirim" -> pengiriman.tanggalKirim.toString,
        "tujuan" -> pengiriman.tujuan, "statusKesegaran" -> statusKesegaran.toString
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
