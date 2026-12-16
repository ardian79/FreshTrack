package freshtrack

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import scala.util.Try

object Auth {

  private val DefaultTtlSeconds = 86400L
  private lazy val defaultSecret = Database.loadConfig("AUTH_SECRET", "auth.secret", "FreshTrack-FP-Scala3-Secret-Key-2026")
  private val urlEnc = Base64.getUrlEncoder.withoutPadding()
  private val urlDec = Base64.getUrlDecoder

  // Pure Function
  def verifyPassword(plain: String, stored: String): Boolean = plain == stored

  private def hmacSha256(data: String, secret: String): Array[Byte] = {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
    mac.doFinal(data.getBytes(StandardCharsets.UTF_8))
  }

  // Pure Function
  def buatToken(
      user: AuthenticatedUser,
      secret: String = defaultSecret,
      ttlSeconds: Long = DefaultTtlSeconds,
      nowEpoch: Long = Instant.now().getEpochSecond
  ): String = {
    val payload = ujson.Obj(
      "id" -> user.id,
      "username" -> user.username,
      "namaLengkap" -> user.namaLengkap,
      "role" -> user.role.toString,
      "exp" -> (nowEpoch + ttlSeconds).toDouble
    ).render()
    val payloadB64 = urlEnc.encodeToString(payload.getBytes(StandardCharsets.UTF_8))
    val sigB64 = urlEnc.encodeToString(hmacSha256(payloadB64, secret))
    s"$payloadB64.$sigB64"
  }

  // Pure Function
  def ekstrakBearerToken(headerOpt: Option[String]): Either[String, String] =
    headerOpt.map(_.trim).filter(_.startsWith("Bearer ")) match {
      case Some(raw) =>
        val token = raw.stripPrefix("Bearer ").trim
        Either.cond(token.nonEmpty, token, "Token autentikasi kosong.")
      case None => Left("Autentikasi diperlukan. Silakan login terlebih dahulu.")
    }

  // Pure Function
  def verifikasiToken(
      token: String,
      secret: String = defaultSecret,
      nowEpoch: Long = Instant.now().getEpochSecond
  ): Either[String, AuthenticatedUser] =
    token.split("\\.", -1) match {
      case Array(payloadB64, sigB64) =>
        Try {
          val sigOk = MessageDigest.isEqual(urlDec.decode(sigB64), hmacSha256(payloadB64, secret))
          if !sigOk then Left("Token tidak valid.")
          else {
            val json = ujson.read(new String(urlDec.decode(payloadB64), StandardCharsets.UTF_8))
            if nowEpoch > json("exp").num.toLong then Left("Sesi login telah berakhir. Silakan login kembali.")
            else
              Logic.parseRole(json("role").str)
                .toRight("Role pengguna pada token tidak dikenali.")
                .map(r => AuthenticatedUser(json("id").num.toInt, json("username").str, json("namaLengkap").str, r))
          }
        }.getOrElse(Left("Format token tidak valid."))
      case _ => Left("Format token tidak valid.")
    }

  // First-Class Function - Function Composition
  def ekstrakDanVerifikasi(
      secret: String = defaultSecret,
      nowEpoch: Long = Instant.now().getEpochSecond
  ): Option[String] => Either[String, AuthenticatedUser] = {
    val ambilToken: Option[String] => Either[String, String] = ekstrakBearerToken
    val cekToken: Either[String, String] => Either[String, AuthenticatedUser] =
      _.flatMap(verifikasiToken(_, secret, nowEpoch))
    ambilToken.andThen(cekToken) // Function Composition
  }
}
