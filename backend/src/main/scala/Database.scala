package freshtrack

import java.sql.{Connection, DriverManager, ResultSet, Statement}
import java.time.LocalDate
import java.util.Properties
import scala.util.Using

object Database {
  private val props: Properties = {
    val p = new Properties()
    Option(getClass.getClassLoader.getResourceAsStream("application.conf")).foreach { stream =>
      Using.resource(stream)(p.load)
    }
    p
  }

  private def loadConfig(envKey: String, propKey: String, defaultVal: String): String =
    sys.env.getOrElse(envKey, props.getProperty(propKey, defaultVal)).replace("\"", "").trim

  private val url: String      = loadConfig("DB_URL", "db.url", "jdbc:postgresql://localhost:5432/FreshTrack")
  private val user: String     = loadConfig("DB_USER", "db.user", "postgres")
  private val password: String = loadConfig("DB_PASSWORD", "db.password", "")

  private def getConn(): Connection = {
    Class.forName("org.postgresql.Driver")
    DriverManager.getConnection(url, user, password)
  }

  private def mapResultSet[A](rs: ResultSet)(f: ResultSet => A): List[A] =
    Iterator.continually(rs.next()).takeWhile(identity).map(_ => f(rs)).toList

  private def withTransaction[A](f: Connection => A): A =
    Using.resource(getConn()) { conn =>
      conn.setAutoCommit(false)
      try {
        val result = f(conn)
        conn.commit()
        result
      } catch {
        case e: Exception =>
          conn.rollback()
          throw e
      } finally {
        conn.setAutoCommit(true)
      }
    }

  // Komoditas
  def ambilSemuaKomoditas(): List[Komoditas] =
    Using.resource(getConn()) { conn =>
      Using.resource(conn.createStatement()) { stmt =>
        Using.resource(
          stmt.executeQuery("SELECT id, nama, umur_simpan_hari FROM komoditas WHERE is_deleted = FALSE ORDER BY nama ASC")
        ) { rs =>
          mapResultSet(rs) { row =>
            Komoditas(
              row.getInt("id"),
              row.getString("nama"),
              row.getInt("umur_simpan_hari")
            )
          }
        }
      }
    }

  def simpanKomoditas(nama: String, umurSimpanHari: Int): Unit =
    Using.resource(getConn()) { conn =>
      val sql =
        "INSERT INTO komoditas (nama, umur_simpan_hari) VALUES (?, ?) ON CONFLICT (nama) DO UPDATE SET umur_simpan_hari = EXCLUDED.umur_simpan_hari, is_deleted = FALSE"
      Using.resource(conn.prepareStatement(sql)) { pstmt =>
        pstmt.setString(1, nama.trim)
        pstmt.setInt(2, umurSimpanHari)
        pstmt.executeUpdate()
      }
    }

  def updateKomoditas(id: Int, nama: String, umur: Int): Unit =
    Using.resource(getConn()) { conn =>
      val sql = "UPDATE komoditas SET nama = ?, umur_simpan_hari = ? WHERE id = ?"
      Using.resource(conn.prepareStatement(sql)) { pstmt =>
        pstmt.setString(1, nama.trim)
        pstmt.setInt(2, umur)
        pstmt.setInt(3, id)
        pstmt.executeUpdate()
      }
    }

  def softDeleteKomoditas(id: Int): Unit =
    Using.resource(getConn()) { conn =>
      val sql = "UPDATE komoditas SET is_deleted = TRUE WHERE id = ?"
      Using.resource(conn.prepareStatement(sql)) { pstmt =>
        pstmt.setInt(1, id)
        pstmt.executeUpdate()
      }
    }

  // Panen
  def ambilSemuaPanen(): List[Panen] =
    Using.resource(getConn()) { conn =>
      val sql = """
        SELECT p.id, p.komoditas_id, k.nama AS nama_komoditas, k.umur_simpan_hari, p.lahan, p.berat_kg, p.tanggal_panen
        FROM panen p
        JOIN komoditas k ON p.komoditas_id = k.id
        ORDER BY p.id DESC
      """
      Using.resource(conn.createStatement()) { stmt =>
        Using.resource(stmt.executeQuery(sql)) { rs =>
          mapResultSet(rs) { row =>
            Panen(
              row.getInt("id"),
              row.getInt("komoditas_id"),
              row.getString("nama_komoditas"),
              row.getInt("umur_simpan_hari"),
              row.getString("lahan"),
              row.getDouble("berat_kg"),
              row.getDate("tanggal_panen").toLocalDate
            )
          }
        }
      }
    }

  def simpanPanenDanBatch(
      komoditasId: Int,
      lahan: String,
      beratKg: Double,
      tanggalPanen: LocalDate,
      sisaUmur: Int,
      status: StatusKesegaran
  ): Unit =
    withTransaction { conn =>
      val sqlPanen = "INSERT INTO panen (komoditas_id, lahan, berat_kg, tanggal_panen) VALUES (?, ?, ?, ?)"
      Using.resource(conn.prepareStatement(sqlPanen, Statement.RETURN_GENERATED_KEYS)) { pstmtPanen =>
        pstmtPanen.setInt(1, komoditasId)
        pstmtPanen.setString(2, lahan.trim)
        pstmtPanen.setDouble(3, beratKg)
        pstmtPanen.setDate(4, java.sql.Date.valueOf(tanggalPanen))
        pstmtPanen.executeUpdate()

        Using.resource(pstmtPanen.getGeneratedKeys) { keys =>
          if keys.next() then {
            val panenId = keys.getInt(1)
            val sqlBatch = "INSERT INTO batch (panen_id, sisa_umur_hari, status, sudah_dikirim) VALUES (?, ?, ?, false)"
            Using.resource(conn.prepareStatement(sqlBatch)) { pstmtBatch =>
              pstmtBatch.setInt(1, panenId)
              pstmtBatch.setInt(2, sisaUmur)
              pstmtBatch.setString(3, status.toString)
              pstmtBatch.executeUpdate()
            }
          }
        }
      }
    }

  def updatePanen(idPanen: Int, lahan: String, beratKg: Double, tanggalPanen: LocalDate): Unit =
    Using.resource(getConn()) { conn =>
      val sql = "UPDATE panen SET lahan = ?, berat_kg = ?, tanggal_panen = ? WHERE id = ?"
      Using.resource(conn.prepareStatement(sql)) { pstmt =>
        pstmt.setString(1, lahan.trim)
        pstmt.setDouble(2, beratKg)
        pstmt.setDate(3, java.sql.Date.valueOf(tanggalPanen))
        pstmt.setInt(4, idPanen)
        pstmt.executeUpdate()
      }
    }

  def hapusPanen(idPanen: Int): Unit =
    withTransaction { conn =>
      Using.resource(
        conn.prepareStatement("DELETE FROM pengiriman WHERE batch_id IN (SELECT id FROM batch WHERE panen_id = ?)")
      ) { delPengiriman =>
        delPengiriman.setInt(1, idPanen)
        delPengiriman.executeUpdate()
      }

      Using.resource(conn.prepareStatement("DELETE FROM batch WHERE panen_id = ?")) { delBatch =>
        delBatch.setInt(1, idPanen)
        delBatch.executeUpdate()
      }

      Using.resource(conn.prepareStatement("DELETE FROM panen WHERE id = ?")) { delPanen =>
        delPanen.setInt(1, idPanen)
        delPanen.executeUpdate()
      }
    }

  // Batch
  def ambilSemuaBatch(): List[Batch] =
    Using.resource(getConn()) { conn =>
      Using.resource(conn.createStatement()) { stmt =>
        Using.resource(
          stmt.executeQuery("SELECT id, panen_id, sisa_umur_hari, status, sudah_dikirim FROM batch ORDER BY id DESC")
        ) { rs =>
          mapResultSet(rs) { row =>
            val statusStr = row.getString("status")
            val statusEnum = StatusKesegaran.values
              .find(_.toString.equalsIgnoreCase(statusStr))
              .getOrElse(StatusKesegaran.Segar)
            Batch(
              row.getInt("id"),
              row.getInt("panen_id"),
              row.getInt("sisa_umur_hari"),
              statusEnum,
              row.getBoolean("sudah_dikirim")
            )
          }
        }
      }
    }

  // Pengiriman
  def catatPengiriman(idBatch: Int, tanggalKirim: LocalDate, tujuan: String, statusKesegaran: String): Boolean =
    withTransaction { conn =>
      val sqlUpdate = "UPDATE batch SET sudah_dikirim = true WHERE id = ? AND sudah_dikirim = false"
      val updated = Using.resource(conn.prepareStatement(sqlUpdate)) { pstmtUpdate =>
        pstmtUpdate.setInt(1, idBatch)
        pstmtUpdate.executeUpdate()
      }

      if updated > 0 then {
        val sqlInsert = "INSERT INTO pengiriman (batch_id, tanggal_kirim, tujuan, status_kirim) VALUES (?, ?, ?, ?)"
        Using.resource(conn.prepareStatement(sqlInsert)) { pstmtInsert =>
          pstmtInsert.setInt(1, idBatch)
          pstmtInsert.setDate(2, java.sql.Date.valueOf(tanggalKirim))
          pstmtInsert.setString(3, tujuan.trim)
          pstmtInsert.setString(4, statusKesegaran)
          pstmtInsert.executeUpdate()
        }
        true
      } else {
        false
      }
    }

  def ambilSemuaPengiriman(): List[Pengiriman] =
    Using.resource(getConn()) { conn =>
      Using.resource(conn.createStatement()) { stmt =>
        Using.resource(
          stmt.executeQuery("SELECT id, batch_id, tanggal_kirim, tujuan, status_kirim FROM pengiriman ORDER BY id DESC")
        ) { rs =>
          mapResultSet(rs) { row =>
            Pengiriman(
              row.getInt("id"),
              row.getInt("batch_id"),
              row.getDate("tanggal_kirim").toLocalDate,
              row.getString("tujuan"),
              row.getString("status_kirim")
            )
          }
        }
      }
    }
}
