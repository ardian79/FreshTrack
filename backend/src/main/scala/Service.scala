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

  def tambahPetugas(username: String, password: String, namaLengkap: String): Either[String, Unit] = {
    val cleanUser = username.trim.toLowerCase
    if cleanUser.length < 3 || cleanUser.contains(" ") then Left("Username minimal 3 karakter dan tanpa spasi.")
    else if password.length < 6 then Left("Kata sandi minimal 6 karakter.")
    else if namaLengkap.trim.isEmpty then Left("Nama lengkap tidak boleh kosong.")
    else if Database.cariUserByUsername(cleanUser).isDefined then Left(s"Username '$cleanUser' sudah digunakan.")
    else Right(Database.simpanUser(cleanUser, password, namaLengkap, Role.PetugasLapangan))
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
    if newPassword.length < 6 then Left("Kata sandi baru minimal 6 karakter.")
    else Database.cariUserById(targetId).toRight("Pengguna tidak ditemukan.").map(_ => Database.updatePasswordUser(targetId, newPassword))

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
  def tambahPanenBaru(komoditasId: Int, lahanId: Int, berat: Double, tanggal: LocalDate, actor: AuthenticatedUser): Either[String, Unit] =
    cariKomoditasDanLahan(komoditasId, lahanId).map { (k, l) =>
      val sisa = Logic.hitungSisaUmur(tanggal, k.umurSimpanHari, LocalDate.now())
      Database.simpanPanenDanBatch(k.id, l.id, l.nama, actor.id, berat, tanggal, sisa, Logic.tentukanStatus(sisa, k.umurSimpanHari))
    }

  def updatePanen(idPanen: Int, komoditasId: Int, lahanId: Int, berat: Double, tanggal: LocalDate, actor: AuthenticatedUser): Either[String, Unit] =
    withEditablePanen(idPanen, actor) { (_, _) =>
      cariKomoditasDanLahan(komoditasId, lahanId).map { (k, l) =>
        val sisa = Logic.hitungSisaUmur(tanggal, k.umurSimpanHari, LocalDate.now())
        Database.updatePanen(idPanen, k.id, l.id, l.nama, berat, tanggal, sisa, Logic.tentukanStatus(sisa, k.umurSimpanHari))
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

    ujson.Obj(
      "totalBatchGudang" -> aktif.size,
      "totalBeratGudang" -> Logic.hitungTotalBerat(aktif, mapPanen),
      "totalKritis" -> Logic.filterBatchKritis(aktif).size,
      "rekapSegar" -> rekap.getOrElse(StatusKesegaran.Segar, 0),
      "rekapCukup" -> rekap.getOrElse(StatusKesegaran.Cukup, 0),
      "rekapKritis" -> rekap.getOrElse(StatusKesegaran.Kritis, 0),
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
  def eksekusiPengiriman(idBatch: Int, tujuan: String, tanggalKirim: LocalDate): Either[String, Batch] = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    semuaBatch.find(_.id == idBatch).toRight("Batch tidak ditemukan.").flatMap { batch =>
      Logic.validasiPengiriman(batch).flatMap { validBatch =>
        val statusKirim = mapPanen.get(validBatch.idPanen).map { p =>
          Logic.tentukanStatus(Logic.hitungSisaUmur(p.tanggalPanen, p.umurSimpanHari, tanggalKirim), p.umurSimpanHari).toString
        }.getOrElse(validBatch.status.toString)
        Either.cond(Database.catatPengiriman(validBatch.id, tanggalKirim, tujuan, statusKirim), validBatch, "Gagal menyimpan pengiriman.")
      }
    }
  }

  // Riwayat
  def getRiwayatDanRekap(
      filterBulan: Option[Int],
      filterStatus: Option[String],
      filterTujuan: Option[String],
      filterLahanId: Option[Int] = None
  ): ujson.Obj = {
    val (semuaBatch, mapPanen) = sinkronisasiBatchHariIni()
    val mapBatch = semuaBatch.map(b => b.id -> b).toMap
    val hasilTelusur = Logic.telusuriRiwayat(Database.ambilSemuaPengiriman(), filterBulan)

    val riwayatTerfilter = hasilTelusur.flatMap { kirim =>
      for {
        b <- mapBatch.get(kirim.idBatch)
        p <- mapPanen.get(b.idPanen)
        sisaKirim = Logic.hitungSisaUmur(p.tanggalPanen, p.umurSimpanHari, kirim.tanggalKirim)
        stat = StatusKesegaran.values.find(_.toString.equalsIgnoreCase(kirim.statusKirim))
          .getOrElse(Logic.tentukanStatus(sisaKirim, p.umurSimpanHari))
        if filterStatus.forall(st => st.isEmpty || stat.toString.equalsIgnoreCase(st.trim))
        if filterTujuan.forall(tj => tj.isEmpty || kirim.tujuan.toLowerCase.contains(tj.trim.toLowerCase))
        if filterLahanId.forall(lid => p.lahanId.contains(lid))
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
