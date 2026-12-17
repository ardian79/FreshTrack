package freshtrack

import com.augustnagro.magnum.*
import org.postgresql.ds.PGSimpleDataSource
import java.time.LocalDate
import java.util.Properties
import scala.util.Using

object Database {
  private val properties: Properties = {
    val loadedProperties = new Properties()
    Option(getClass.getClassLoader.getResourceAsStream("application.conf")).foreach(Using.resource(_)(loadedProperties.load))
    loadedProperties
  }

  def loadConfig(envKey: String, propKey: String, defaultVal: String): String =
    sys.env.getOrElse(envKey, properties.getProperty(propKey, defaultVal)).replace("\"", "").trim

  private lazy val transactor: Transactor = {
    val dataSource = new PGSimpleDataSource()
    dataSource.setURL(loadConfig("DB_URL", "db.url", "jdbc:postgresql://localhost:5432/FreshTrack"))
    dataSource.setUser(loadConfig("DB_USER", "db.user", "postgres"))
    dataSource.setPassword(loadConfig("DB_PASSWORD", "db.password", ""))
    Transactor(dataSource)
  }

  // Codec ORM Magnum
  given DbCodec[LocalDate] = DbCodec[java.sql.Date].biMap(_.toLocalDate, java.sql.Date.valueOf)
  given DbCodec[Role]      = DbCodec[String].biMap(rawRole => Logic.parseRole(rawRole).getOrElse(Role.PetugasLapangan), _.toString)
  given DbCodec[StatusKesegaran] = DbCodec[String].biMap(
    rawStatus => StatusKesegaran.values.find(_.toString.equalsIgnoreCase(rawStatus)).getOrElse(StatusKesegaran.Segar),
    _.toString
  )
  given DbCodec[Komoditas]  = DbCodec.derived
  given DbCodec[Lahan]      = DbCodec.derived
  given DbCodec[User]       = DbCodec.derived
  given DbCodec[Panen]      = DbCodec.derived
  given DbCodec[Batch]      = DbCodec.derived
  given DbCodec[Pengiriman] = DbCodec.derived

  // Higher-Order Function
  private def read[A](action: DbCon ?=> A): A  = connect(transactor)(action)
  private def write[A](action: DbTx ?=> A): A  = transact(transactor)(action)

  // Users
  def cariUserByUsername(username: String): Option[User] = read {
    sql"SELECT id, username, password, nama_lengkap, role, is_active FROM users WHERE LOWER(username) = LOWER(${username.trim})"
      .query[User].run().headOption
  }

  def cariUserById(id: Int): Option[User] = read {
    sql"SELECT id, username, password, nama_lengkap, role, is_active FROM users WHERE id = $id"
      .query[User].run().headOption
  }

  def ambilSemuaUsers(): List[User] = read {
    sql"SELECT id, username, password, nama_lengkap, role, is_active FROM users ORDER BY role ASC, id ASC"
      .query[User].run().toList
  }

  def simpanUser(username: String, password: String, namaLengkap: String, role: Role): Unit = write {
    val roleString = role.toString
    sql"INSERT INTO users (username, password, nama_lengkap, role, is_active) VALUES (${username.trim.toLowerCase}, $password, ${namaLengkap.trim}, $roleString, TRUE)"
      .update.run()
  }

  def setUserActive(id: Int, isActive: Boolean): Unit = write {
    sql"UPDATE users SET is_active = $isActive WHERE id = $id".update.run()
  }

  def updatePasswordUser(id: Int, password: String): Unit = write {
    sql"UPDATE users SET password = $password WHERE id = $id".update.run()
  }

  // Lahan
  def ambilSemuaLahan(): List[Lahan] = read {
    sql"SELECT id, nama, is_deleted FROM lahan WHERE is_deleted = FALSE ORDER BY nama ASC".query[Lahan].run().toList
  }

  def cariLahanById(id: Int): Option[Lahan] = read {
    sql"SELECT id, nama, is_deleted FROM lahan WHERE id = $id AND is_deleted = FALSE".query[Lahan].run().headOption
  }

  def lahanNamaExists(nama: String, onlyActive: Boolean = true, excludeId: Int = 0): Boolean = read {
    val clean = nama.trim
    sql"SELECT COUNT(*) FROM lahan WHERE LOWER(TRIM(nama)) = LOWER($clean) AND (NOT $onlyActive OR is_deleted = FALSE) AND id <> $excludeId"
      .query[Long].run().headOption.exists(_ > 0)
  }

  def simpanLahan(nama: String): Unit = write {
    sql"INSERT INTO lahan (nama) VALUES (${nama.trim}) ON CONFLICT (nama) DO UPDATE SET is_deleted = FALSE".update.run()
  }

  def updateLahan(id: Int, nama: String): Unit = write {
    sql"UPDATE lahan SET nama = ${nama.trim} WHERE id = $id".update.run()
  }

  def softDeleteLahan(id: Int): Unit = write {
    sql"UPDATE lahan SET is_deleted = TRUE WHERE id = $id".update.run()
  }

  // Komoditas
  def ambilSemuaKomoditas(): List[Komoditas] = read {
    sql"SELECT id, nama, umur_simpan_hari, is_deleted FROM komoditas WHERE is_deleted = FALSE ORDER BY nama ASC"
      .query[Komoditas].run().toList
  }

  def cariKomoditasById(id: Int): Option[Komoditas] = read {
    sql"SELECT id, nama, umur_simpan_hari, is_deleted FROM komoditas WHERE id = $id AND is_deleted = FALSE"
      .query[Komoditas].run().headOption
  }

  def komoditasNamaExists(nama: String, onlyActive: Boolean = true, excludeId: Int = 0): Boolean = read {
    val clean = nama.trim
    sql"SELECT COUNT(*) FROM komoditas WHERE LOWER(TRIM(nama)) = LOWER($clean) AND (NOT $onlyActive OR is_deleted = FALSE) AND id <> $excludeId"
      .query[Long].run().headOption.exists(_ > 0)
  }

  def simpanKomoditas(nama: String, umurSimpanHari: Int): Unit = write {
    sql"INSERT INTO komoditas (nama, umur_simpan_hari) VALUES (${nama.trim}, $umurSimpanHari) ON CONFLICT (nama) DO UPDATE SET umur_simpan_hari = EXCLUDED.umur_simpan_hari, is_deleted = FALSE"
      .update.run()
  }

  def updateKomoditas(id: Int, nama: String, umur: Int): Unit = write {
    sql"UPDATE komoditas SET nama = ${nama.trim}, umur_simpan_hari = $umur WHERE id = $id".update.run()
  }

  def softDeleteKomoditas(id: Int): Unit = write {
    sql"UPDATE komoditas SET is_deleted = TRUE WHERE id = $id".update.run()
  }

  // Panen
  def ambilSemuaPanen(): List[Panen] = read {
    sql"""
      SELECT p.id, p.komoditas_id, k.nama, k.umur_simpan_hari,
            COALESCE(l.nama, p.lahan), p.berat_kg, p.tanggal_panen,
            p.lahan_id, p.user_id, COALESCE(u.nama_lengkap, '-')
      FROM panen p
      JOIN komoditas k ON p.komoditas_id = k.id
      LEFT JOIN lahan l ON p.lahan_id = l.id
      LEFT JOIN users u ON p.user_id = u.id
      ORDER BY p.id DESC
    """.query[Panen].run().toList
  }

  def simpanPanenDanBatch(
      komoditasId: Int,
      lahanId: Int,
      namaLahan: String,
      userId: Int,
      beratKg: Double,
      tanggalPanen: LocalDate,
      sisaUmur: Int,
      status: StatusKesegaran
  ): Unit = write {
    val panenId =
      sql"INSERT INTO panen (komoditas_id, lahan, lahan_id, user_id, berat_kg, tanggal_panen) VALUES ($komoditasId, ${namaLahan.trim}, $lahanId, $userId, $beratKg, $tanggalPanen) RETURNING id"
        .query[Int].run().head
    val statusString = status.toString
    sql"INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES ($panenId, $sisaUmur, $statusString, FALSE)"
      .update.run()
  }

  def updatePanen(
      idPanen: Int,
      komoditasId: Int,
      lahanId: Int,
      namaLahan: String,
      beratKg: Double,
      tanggalPanen: LocalDate,
      sisaUmur: Int,
      status: StatusKesegaran
  ): Unit = write {
    sql"UPDATE panen SET komoditas_id = $komoditasId, lahan_id = $lahanId, lahan = ${namaLahan.trim}, berat_kg = $beratKg, tanggal_panen = $tanggalPanen WHERE id = $idPanen"
      .update.run()
    val statusString = status.toString
    sql"UPDATE batch SET sisa_umur_hari = $sisaUmur, status = $statusString WHERE panen_id = $idPanen AND sudah_dikirim = FALSE"
      .update.run()
  }

  def hapusPanen(idPanen: Int): Unit = write {
    sql"DELETE FROM batch WHERE panen_id = $idPanen AND sudah_dikirim = FALSE".update.run()
    sql"DELETE FROM panen WHERE id = $idPanen".update.run()
  }

  // Batch & Pengiriman
  def ambilSemuaBatch(): List[Batch] = read {
    sql"SELECT id, panen_id, sisa_umur_hari, status, sudah_dikirim FROM batch ORDER BY id DESC".query[Batch].run().toList
  }

  def catatPengiriman(idBatch: Int, tanggalKirim: LocalDate, tujuan: String, statusKesegaran: String): Boolean = write {
    val updated = sql"UPDATE batch SET sudah_dikirim = TRUE WHERE id = $idBatch AND sudah_dikirim = FALSE".update.run()
    if updated > 0 then
      sql"INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES ($idBatch, $tanggalKirim, ${tujuan.trim}, $statusKesegaran)"
        .update.run()
      true
    else false
  }

  def ambilSemuaPengiriman(): List[Pengiriman] = read {
    sql"SELECT id, batch_id, tanggal_kirim, tujuan, status_kirim FROM pengiriman ORDER BY id DESC".query[Pengiriman].run().toList
  }
}
