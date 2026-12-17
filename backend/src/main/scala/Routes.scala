package freshtrack

import java.sql.SQLException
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

  private def errorJson(pesan: String, statusCode: Int): cask.Response[String] =
    jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> pesan), statusCode)

  private def parseTanggal(rawTanggal: String): LocalDate =
    if rawTanggal.trim.nonEmpty then LocalDate.parse(rawTanggal.trim) else LocalDate.now()

  private def headerAuth(request: cask.Request): Option[String] =
    request.headers.collectFirst { case (headerName, headerValues) if headerName.equalsIgnoreCase("authorization") => headerValues }.flatMap(_.headOption)

  private def findSqlException(throwable: Throwable): Option[SQLException] =
    Iterator.iterate(throwable)(_.getCause).takeWhile(_ != null).collectFirst { case sqlException: SQLException => sqlException }

  private def handleException(throwable: Throwable): cask.Response[String] = throwable match {
    case _: DateTimeParseException =>
      errorJson("Format tanggal tidak valid.", 400)
    case illegalArgumentException: IllegalArgumentException =>
      val cleanMessage = Option(illegalArgumentException.getMessage).map(_.stripPrefix("requirement failed: ").trim).filter(_.nonEmpty)
      errorJson(cleanMessage.getOrElse("Data input tidak valid."), 400)
    case _: NoSuchElementException =>
      errorJson("Data permintaan tidak lengkap.", 400)
    case _: ujson.ParseException | _: ujson.Value.InvalidData | _: NumberFormatException =>
      errorJson("Format data tidak valid. Pastikan semua kolom diisi dengan benar.", 400)
    case other =>
      System.err.println(s"[FreshTrack Error] ${other.getClass.getSimpleName}: ${other.getMessage}")
      findSqlException(other) match {
        case Some(sqlException) if sqlException.getSQLState == "23505" =>
          errorJson("Data dengan nama atau identitas tersebut sudah terdaftar.", 400)
        case Some(sqlException) if sqlException.getSQLState == "22001" =>
          errorJson("Input melebihi batas panjang karakter yang diizinkan.", 400)
        case Some(sqlException) if sqlException.getSQLState == "42P01" =>
          errorJson("Basis data belum siap. Pastikan skrip inisialisasi database sudah dijalankan.", 500)
        case Some(sqlException) if Option(sqlException.getSQLState).exists(_.startsWith("08")) =>
          errorJson("Tidak dapat terhubung ke server basis data. Coba beberapa saat lagi.", 503)
        case _ =>
          errorJson("Terjadi kesalahan pada server. Silakan coba lagi.", 500)
      }
  }

  // Higher-Order Function - Middleware Otorisasi
  private def withAuth(allowedRoles: Set[Role])(request: cask.Request)(
      handler: AuthenticatedUser => Either[String, ujson.Value]
  ): cask.Response[String] = {
    Try {
      for {
        tokenUser  <- Auth.ekstrakDanVerifikasi()(headerAuth(request))
        activeUser <- Service.verifikasiSesiAktif(tokenUser)
      } yield activeUser
    } match {
      case Failure(throwable)     => handleException(throwable)
      case Success(Left(message)) => errorJson(message, 401)
      case Success(Right(user)) =>
        Logic.validasiAksesRole(user, allowedRoles) match {
          case Left(message) => errorJson(message, 403)
          case Right(validUser) =>
            Try(handler(validUser)) match {
              case Success(Right(responseBody)) => jsonResponse(responseBody)
              case Success(Left(message))       => errorJson(message, 400)
              case Failure(throwable)           => handleException(throwable)
            }
        }
    }
  }

  // Higher-Order Function
  private def withAuthJson(allowedRoles: Set[Role])(request: cask.Request)(
      handler: (AuthenticatedUser, ujson.Value) => Either[String, ujson.Value]
  ): cask.Response[String] = withAuth(allowedRoles)(request)(user => handler(user, ujson.read(request.text())))

  @cask.get("/")
  def root() = cask.Redirect("/public/index.html")

  @cask.post("/api/login")
  def postLogin(request: cask.Request) =
    Try {
      val body = ujson.read(request.text())
      val (username, password) = (body("username").str, body("password").str)
      require(username.trim.nonEmpty, "Username wajib diisi.")
      require(password.nonEmpty, "Kata sandi wajib diisi.")
      Service.login(username, password)
    } match {
      case Success(Right(responseBody)) => jsonResponse(responseBody)
      case Success(Left(message))       => errorJson(message, 401)
      case Failure(throwable)           => handleException(throwable)
    }

  @cask.get("/api/me")
  def getMe(request: cask.Request) = withAuth(SemuaRole)(request) { user =>
    Right(ujson.Obj("id" -> user.id, "username" -> user.username, "namaLengkap" -> user.namaLengkap, "role" -> user.role.toString))
  }

  @cask.get("/api/dashboard")
  def getDashboard(request: cask.Request) = withAuth(AdminOnly)(request)(_ => Right(Service.getDataDashboard()))

  // Komoditas
  @cask.get("/api/komoditas")
  def getKomoditas(request: cask.Request) = withAuth(SemuaRole)(request) { _ =>
    Right(ujson.Arr.from(Database.ambilSemuaKomoditas().map { komoditas => // Operasi Koleksi Fungsional
      ujson.Obj("id" -> komoditas.id, "nama" -> komoditas.nama, "umur" -> komoditas.umurSimpanHari)
    }))
  }

  @cask.post("/api/komoditas")
  def postKomoditas(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.tambahKomoditas(body("nama").str, body("umur").num.toInt).flatMap(_ => okJson)
  }

  @cask.post("/api/komoditas/update")
  def updateKomoditas(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.updateKomoditas(body("id").num.toInt, body("nama").str, body("umur").num.toInt).flatMap(_ => okJson)
  }

  @cask.post("/api/komoditas/delete/:id")
  def deleteKomoditas(id: Int, request: cask.Request) = withAuth(AdminOnly)(request)(_ => Service.hapusKomoditas(id).flatMap(_ => okJson))

  // Lahan
  @cask.get("/api/lahan")
  def getLahan(request: cask.Request) = withAuth(SemuaRole)(request) { _ =>
    Right(ujson.Arr.from(Database.ambilSemuaLahan().map(lahan => ujson.Obj("id" -> lahan.id, "nama" -> lahan.nama)))) // Operasi Koleksi Fungsional
  }

  @cask.post("/api/lahan")
  def postLahan(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.tambahLahan(body("nama").str).flatMap(_ => okJson)
  }

  @cask.post("/api/lahan/update")
  def updateLahan(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.updateLahan(body("id").num.toInt, body("nama").str).flatMap(_ => okJson)
  }

  @cask.post("/api/lahan/delete/:id")
  def deleteLahan(id: Int, request: cask.Request) = withAuth(AdminOnly)(request)(_ => Service.hapusLahan(id).flatMap(_ => okJson))

  // Panen
  @cask.post("/api/panen")
  def postPanen(request: cask.Request) = withAuthJson(SemuaRole)(request) { (user, body) =>
    Service.tambahPanenBaru(body("komoditasId").num.toInt, body("lahanId").num.toInt, body("berat").num, parseTanggal(body("tanggal").str), user)
      .flatMap(_ => okJson)
  }

  @cask.post("/api/panen/update")
  def updatePanen(request: cask.Request) = withAuthJson(SemuaRole)(request) { (user, body) =>
    Service.updatePanen(body("idPanen").num.toInt, body("komoditasId").num.toInt, body("lahanId").num.toInt, body("berat").num, parseTanggal(body("tanggal").str), user)
      .flatMap(_ => okJson)
  }

  @cask.post("/api/panen/delete/:id")
  def deletePanen(id: Int, request: cask.Request) = withAuth(SemuaRole)(request)(user => Service.hapusPanen(id, user).flatMap(_ => okJson))

  @cask.get("/api/panen/saya")
  def getPanenSaya(request: cask.Request) = withAuth(SemuaRole)(request)(user => Right(Service.getPanenSaya(user.id)))

  // Prioritas, Pengiriman & Riwayat
  @cask.get("/api/prioritas")
  def getPrioritas(lahanId: Option[Int] = None, request: cask.Request) =
    withAuth(AdminOnly)(request)(_ => Right(Service.getDaftarPrioritas(lahanId.filter(_ > 0))))

  @cask.post("/api/kirim")
  def postKirim(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.eksekusiPengiriman(body("idBatch").num.toInt, body("tujuan").str, parseTanggal(body("tanggalKirim").str)).flatMap(_ => okJson)
  }

  @cask.get("/api/riwayat")
  def getRiwayat(bulan: Option[Int] = None, status: Option[String] = None, tujuan: Option[String] = None, lahanId: Option[Int] = None, request: cask.Request) =
    withAuth(AdminOnly)(request)(_ => Right(Service.getRiwayatDanRekap(bulan, status, tujuan, lahanId.filter(_ > 0))))

  // Kelola Petugas
  @cask.get("/api/users")
  def getUsers(request: cask.Request) = withAuth(AdminOnly)(request)(_ => Right(Service.ambilSemuaUsers()))

  @cask.post("/api/users")
  def postUser(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.tambahPetugas(body("username").str, body("password").str, body("namaLengkap").str).flatMap(_ => okJson)
  }

  @cask.post("/api/users/status")
  def postUserStatus(request: cask.Request) = withAuthJson(AdminOnly)(request) { (actor, body) =>
    Service.ubahStatusUser(body("id").num.toInt, body("isActive").bool, actor).flatMap(_ => okJson)
  }

  @cask.post("/api/users/reset-password")
  def postResetPassword(request: cask.Request) = withAuthJson(AdminOnly)(request) { (_, body) =>
    Service.resetPasswordUser(body("id").num.toInt, body("password").str).flatMap(_ => okJson)
  }

  @cask.staticFiles("/public")
  def staticFileRoutes() = new java.io.File("../frontend").getCanonicalPath()

  initialize()
}
