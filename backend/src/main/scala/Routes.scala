package freshtrack

import java.time.LocalDate
import java.time.format.DateTimeParseException
import scala.util.{Failure, Success, Try}

object Routes extends cask.Routes {

  private val jsonHeaders = Seq("Content-Type" -> "application/json")

  private def jsonResponse(body: ujson.Value, statusCode: Int = 200): cask.Response[String] =
    cask.Response(body.render(), statusCode = statusCode, headers = jsonHeaders)

  private def handleRequest(block: => ujson.Value): cask.Response[String] =
    Try(block) match {
      case Success(res) => jsonResponse(res)
      case Failure(e: DateTimeParseException) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> s"Format tanggal tidak valid: ${e.getParsedString}"), statusCode = 400)
      case Failure(e: IllegalArgumentException) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> e.getMessage), statusCode = 400)
      case Failure(e) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> s"Error Server: ${e.getMessage}"), statusCode = 500)
    }

  private def parseTanggal(raw: String): LocalDate =
    if raw.trim.nonEmpty then LocalDate.parse(raw.trim) else LocalDate.now()

  // Root Redirect
  @cask.get("/")
  def root() = cask.Redirect("/public/index.html")

  // Dashboard
  @cask.get("/api/dashboard")
  def getDashboard() = handleRequest {
    Service.getDataDashboard()
  }

  // Komoditas
  @cask.get("/api/komoditas")
  def getKomoditas() = handleRequest {
    val list = Service.ambilKomoditas()
    val jsonArr = list.map { k =>
      ujson.Obj("id" -> k.id, "nama" -> k.nama, "umur" -> k.umurSimpanHari)
    }
    ujson.Arr.from(jsonArr)
  }

  @cask.postJson("/api/komoditas")
  def postKomoditas(nama: String, umur: Int) = handleRequest {
    require(nama.trim.nonEmpty, "Nama komoditas tidak boleh kosong.")
    require(umur > 0, "Umur simpan harus lebih dari 0 hari.")
    Service.tambahKomoditas(nama, umur)
    ujson.Obj("status" -> "sukses")
  }

  @cask.postJson("/api/komoditas/update")
  def updateKomoditas(id: Int, nama: String, umur: Int) = handleRequest {
    require(nama.trim.nonEmpty, "Nama komoditas tidak boleh kosong.")
    require(umur > 0, "Umur simpan harus lebih dari 0 hari.")
    Service.updateKomoditas(id, nama, umur)
    ujson.Obj("status" -> "sukses")
  }

  @cask.post("/api/komoditas/delete/:id")
  def deleteKomoditas(id: Int) = handleRequest {
    Service.hapusKomoditas(id)
    ujson.Obj("status" -> "sukses")
  }

  // Panen
  @cask.postJson("/api/panen")
  def postPanen(komoditasId: Int, lahan: String, berat: Double, tanggal: String) = handleRequest {
    require(lahan.trim.nonEmpty, "Nama lahan tidak boleh kosong.")
    require(berat > 0, "Berat panen harus lebih dari 0 Kg.")
    val tgl = parseTanggal(tanggal)
    Service.tambahPanenBaru(komoditasId, lahan, berat, tgl)
    ujson.Obj("status" -> "sukses")
  }

  @cask.postJson("/api/panen/update")
  def updatePanen(idPanen: Int, lahan: String, berat: Double, tanggal: String) = handleRequest {
    require(lahan.trim.nonEmpty, "Nama lahan tidak boleh kosong.")
    require(berat > 0, "Berat panen harus lebih dari 0 Kg.")
    val tgl = parseTanggal(tanggal)
    Service.updatePanen(idPanen, lahan, berat, tgl)
    ujson.Obj("status" -> "sukses")
  }

  @cask.post("/api/panen/delete/:id")
  def deletePanen(id: Int) = handleRequest {
    Service.hapusPanen(id)
    ujson.Obj("status" -> "sukses")
  }

  // Prioritas
  @cask.get("/api/prioritas")
  def getPrioritas() = handleRequest {
    Service.getDaftarPrioritas()
  }

  // Pengiriman
  @cask.postJson("/api/kirim")
  def postKirim(idBatch: Int, tujuan: String, tanggalKirim: String) =
    Try {
      require(tujuan.trim.nonEmpty, "Tujuan pengiriman tidak boleh kosong.")
      val tgl = parseTanggal(tanggalKirim)
      Service.eksekusiPengiriman(idBatch, tujuan, tgl)
    } match {
      case Success(Right(_)) =>
        jsonResponse(ujson.Obj("status" -> "sukses"))
      case Success(Left(pesan)) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> pesan), statusCode = 400)
      case Failure(e: DateTimeParseException) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> s"Format tanggal tidak valid: ${e.getParsedString}"), statusCode = 400)
      case Failure(e: IllegalArgumentException) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> e.getMessage), statusCode = 400)
      case Failure(e) =>
        jsonResponse(ujson.Obj("status" -> "gagal", "pesan" -> s"Error Database: ${e.getMessage}"), statusCode = 500)
    }

  // Riwayat
  @cask.get("/api/riwayat")
  def getRiwayat(bulan: Option[Int] = None, status: Option[String] = None, tujuan: Option[String] = None) = handleRequest {
    Service.getRiwayatDanRekap(bulan, status, tujuan)
  }

  // Static File
  @cask.staticFiles("/public")
  def staticFileRoutes() = new java.io.File("../frontend").getCanonicalPath()

  initialize()
}
