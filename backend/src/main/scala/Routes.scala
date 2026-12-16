package freshtrack

import java.time.LocalDate
import java.time.format.DateTimeParseException
import scala.util.{Failure, Success, Try}

object Routes extends cask.Routes {

  private val jsonHeaders = Seq("Content-Type" -> "application/json")
  private val AdminOnly = Set(Role.AdminGudang)
  private val SemuaRole = Set(Role.AdminGudang, Role.PetugasLapangan)
  private val okJson: Either[String, ujson.Value] = Right(ujson.Obj("status" -> "sukses"))

  private def jsonResponse(body: ujson.Value, statusCode: Int = 200): cask.Response[String] =
    cask.Response(body.render(), statusCode = statusCode, headers = jsonHeaders)

  private def errJson(pesan: String, statusCode: Int): cask.Response[String] =
    jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> pesan), statusCode)

  private def parseTanggal(raw: String): LocalDate =
    if raw.trim.nonEmpty then LocalDate.parse(raw.trim) else LocalDate.now()

  private def headerAuth(req: cask.Request): Option[String] =
    req.headers.collectFirst { case (k, v) if k.equalsIgnoreCase("authorization") => v }.flatMap(_.headOption)

  // Higher-Order Function - Middleware Otorisasi
  private def withAuth(allowedRoles: Set[Role])(req: cask.Request)(
      handler: AuthenticatedUser => Either[String, ujson.Value]
  ): cask.Response[String] = {
    val authResult = for {
      tokenUser  <- Auth.ekstrakDanVerifikasi()(headerAuth(req))
      activeUser <- Service.verifikasiSesiAktif(tokenUser)
    } yield activeUser

    authResult match {
      case Left(msg) => errJson(msg, 401)
      case Right(user) =>
        Logic.validasiAksesRole(user, allowedRoles) match {
          case Left(msg) => errJson(msg, 403)
          case Right(validUser) =>
            Try(handler(validUser)) match {
              case Success(Right(res))                  => jsonResponse(res)
              case Success(Left(msg))                   => errJson(msg, 400)
              case Failure(e: DateTimeParseException)   => errJson(s"Format tanggal tidak valid: ${e.getParsedString}", 400)
              case Failure(e: IllegalArgumentException) => errJson(e.getMessage, 400)
              case Failure(_: NoSuchElementException)   => errJson("Data permintaan JSON tidak lengkap.", 400)
              case Failure(_: ujson.ParseException)     => errJson("Format JSON tidak valid.", 400)
              case Failure(e)                           => errJson(s"Error Server: ${e.getMessage}", 500)
            }
        }
    }
  }

  // Higher-Order Function
  private def withAuthJson(allowedRoles: Set[Role])(req: cask.Request)(
      handler: (AuthenticatedUser, ujson.Value) => Either[String, ujson.Value]
  ): cask.Response[String] = withAuth(allowedRoles)(req)(user => handler(user, ujson.read(req.text())))

  @cask.get("/")
  def root() = cask.Redirect("/public/index.html")

  @cask.post("/api/login")
  def postLogin(req: cask.Request) =
    Try {
      val b = ujson.read(req.text())
      val (u, p) = (b("username").str, b("password").str)
      require(u.trim.nonEmpty, "Username wajib diisi.")
      require(p.nonEmpty, "Kata sandi wajib diisi.")
      Service.login(u, p)
    } match {
      case Success(Right(res))                  => jsonResponse(res)
      case Success(Left(msg))                   => errJson(msg, 401)
      case Failure(e: IllegalArgumentException) => errJson(e.getMessage, 400)
      case Failure(_: NoSuchElementException)   => errJson("Username dan kata sandi wajib diisi.", 400)
      case Failure(_: ujson.ParseException)     => errJson("Format JSON tidak valid.", 400)
      case Failure(e)                           => errJson(s"Error Server: ${e.getMessage}", 500)
    }

  @cask.get("/api/me")
  def getMe(req: cask.Request) = withAuth(SemuaRole)(req) { u =>
    Right(ujson.Obj("id" -> u.id, "username" -> u.username, "namaLengkap" -> u.namaLengkap, "role" -> u.role.toString))
  }

  @cask.get("/api/dashboard")
  def getDashboard(req: cask.Request) = withAuth(AdminOnly)(req)(_ => Right(Service.getDataDashboard()))

  // Komoditas
  @cask.get("/api/komoditas")
  def getKomoditas(req: cask.Request) = withAuth(SemuaRole)(req) { _ =>
    Right(ujson.Arr.from(Database.ambilSemuaKomoditas().map { k => // Operasi Koleksi Fungsional
      ujson.Obj("id" -> k.id, "nama" -> k.nama, "umur" -> k.umurSimpanHari)
    }))
  }

  @cask.post("/api/komoditas")
  def postKomoditas(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    val (nama, umur) = (b("nama").str, b("umur").num.toInt)
    require(nama.trim.nonEmpty, "Nama komoditas tidak boleh kosong.")
    require(umur > 0, "Umur simpan harus lebih dari 0 hari.")
    Database.simpanKomoditas(nama, umur); okJson
  }

  @cask.post("/api/komoditas/update")
  def updateKomoditas(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    val (id, nama, umur) = (b("id").num.toInt, b("nama").str, b("umur").num.toInt)
    require(nama.trim.nonEmpty, "Nama komoditas tidak boleh kosong.")
    require(umur > 0, "Umur simpan harus lebih dari 0 hari.")
    Database.updateKomoditas(id, nama, umur); okJson
  }

  @cask.post("/api/komoditas/delete/:id")
  def deleteKomoditas(id: Int, req: cask.Request) = withAuth(AdminOnly)(req)(_ => { Database.softDeleteKomoditas(id); okJson })

  // Lahan
  @cask.get("/api/lahan")
  def getLahan(req: cask.Request) = withAuth(SemuaRole)(req) { _ =>
    Right(ujson.Arr.from(Database.ambilSemuaLahan().map(l => ujson.Obj("id" -> l.id, "nama" -> l.nama)))) // Operasi Koleksi Fungsional
  }

  @cask.post("/api/lahan")
  def postLahan(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    val nama = b("nama").str
    require(nama.trim.nonEmpty, "Nama lahan tidak boleh kosong.")
    Database.simpanLahan(nama); okJson
  }

  @cask.post("/api/lahan/update")
  def updateLahan(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    val (id, nama) = (b("id").num.toInt, b("nama").str)
    require(nama.trim.nonEmpty, "Nama lahan tidak boleh kosong.")
    Database.updateLahan(id, nama); okJson
  }

  @cask.post("/api/lahan/delete/:id")
  def deleteLahan(id: Int, req: cask.Request) = withAuth(AdminOnly)(req)(_ => { Database.softDeleteLahan(id); okJson })

  // Panen
  @cask.post("/api/panen")
  def postPanen(req: cask.Request) = withAuthJson(SemuaRole)(req) { (user, b) =>
    val berat = b("berat").num
    require(berat > 0, "Berat panen harus lebih dari 0 Kg.")
    Service.tambahPanenBaru(b("komoditasId").num.toInt, b("lahanId").num.toInt, berat, parseTanggal(b("tanggal").str), user)
      .flatMap(_ => okJson)
  }

  @cask.post("/api/panen/update")
  def updatePanen(req: cask.Request) = withAuthJson(SemuaRole)(req) { (user, b) =>
    val berat = b("berat").num
    require(berat > 0, "Berat panen harus lebih dari 0 Kg.")
    Service.updatePanen(b("idPanen").num.toInt, b("komoditasId").num.toInt, b("lahanId").num.toInt, berat, parseTanggal(b("tanggal").str), user)
      .flatMap(_ => okJson)
  }

  @cask.post("/api/panen/delete/:id")
  def deletePanen(id: Int, req: cask.Request) = withAuth(SemuaRole)(req)(user => Service.hapusPanen(id, user).flatMap(_ => okJson))

  @cask.get("/api/panen/saya")
  def getPanenSaya(req: cask.Request) = withAuth(SemuaRole)(req)(user => Right(Service.getPanenSaya(user.id)))

  // Prioritas, Pengiriman & Riwayat
  @cask.get("/api/prioritas")
  def getPrioritas(lahanId: Option[Int] = None, req: cask.Request) =
    withAuth(AdminOnly)(req)(_ => Right(Service.getDaftarPrioritas(lahanId.filter(_ > 0))))

  @cask.post("/api/kirim")
  def postKirim(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    val tujuan = b("tujuan").str
    require(tujuan.trim.nonEmpty, "Tujuan pengiriman tidak boleh kosong.")
    Service.eksekusiPengiriman(b("idBatch").num.toInt, tujuan, parseTanggal(b("tanggalKirim").str)).flatMap(_ => okJson)
  }

  @cask.get("/api/riwayat")
  def getRiwayat(bulan: Option[Int] = None, status: Option[String] = None, tujuan: Option[String] = None, lahanId: Option[Int] = None, req: cask.Request) =
    withAuth(AdminOnly)(req)(_ => Right(Service.getRiwayatDanRekap(bulan, status, tujuan, lahanId.filter(_ > 0))))

  // Kelola Petugas
  @cask.get("/api/users")
  def getUsers(req: cask.Request) = withAuth(AdminOnly)(req)(_ => Right(Service.ambilSemuaUsers()))

  @cask.post("/api/users")
  def postUser(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    Service.tambahPetugas(b("username").str, b("password").str, b("namaLengkap").str).flatMap(_ => okJson)
  }

  @cask.post("/api/users/status")
  def postUserStatus(req: cask.Request) = withAuthJson(AdminOnly)(req) { (actor, b) =>
    Service.ubahStatusUser(b("id").num.toInt, b("isActive").bool, actor).flatMap(_ => okJson)
  }

  @cask.post("/api/users/reset-password")
  def postResetPassword(req: cask.Request) = withAuthJson(AdminOnly)(req) { (_, b) =>
    Service.resetPasswordUser(b("id").num.toInt, b("password").str).flatMap(_ => okJson)
  }

  @cask.staticFiles("/public")
  def staticFileRoutes() = new java.io.File("../frontend").getCanonicalPath()

  initialize()
}
