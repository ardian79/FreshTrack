package freshtrack

import java.time.LocalDate

// Immutability (ADT enum)
enum StatusKesegaran:
    case Segar, Cukup, Kritis

// Immutability (ADT enum)
enum Role:
    case AdminGudang, PetugasLapangan

// Immutability
case class Komoditas(
    id: Int,
    nama: String,
    umurSimpanHari: Int,
    isDeleted: Boolean = false
)

// Immutability
case class Lahan(
    id: Int,
    nama: String,
    isDeleted: Boolean = false
)

// Immutability
case class User(
    id: Int,
    username: String,
    password: String,
    namaLengkap: String,
    role: Role,
    isActive: Boolean = true
)

// Immutability
case class AuthenticatedUser(
    id: Int,
    username: String,
    namaLengkap: String,
    role: Role
)

// Immutability
case class Panen(
    id: Int,
    komoditasId: Int,
    komoditas: String,
    umurSimpanHari: Int,
    lahan: String,
    beratKg: Double,
    tanggalPanen: LocalDate,
    lahanId: Option[Int] = None,
    userId: Option[Int] = None,
    diinputOleh: String = "-"
)

// Immutability
case class Batch(
    id: Int,
    idPanen: Int,
    sisaUmurHari: Int,
    status: StatusKesegaran,
    sudahDikirim: Boolean = false
)

// Immutability
case class Pengiriman(
    id: Int,
    idBatch: Int,
    tanggalKirim: LocalDate,
    tujuan: String,
    statusKirim: String
)
