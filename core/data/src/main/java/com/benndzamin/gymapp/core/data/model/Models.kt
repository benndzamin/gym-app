package com.benndzamin.gymapp.core.data.model

import com.benndzamin.gymapp.core.domain.AccountState
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymSettings
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.HomeScreen
import com.benndzamin.gymapp.core.domain.RequestStatus
import com.benndzamin.gymapp.core.domain.StaffRole

/** Osoba s računom (`users/{uid}`). Postoji i bez teretane. */
data class Person(
    val uid: String,
    val name: String,
    val email: String,
    val phone: String,
    val homeGymId: String?,
    val staffGymId: String?,
    val createdAt: Long?,
)

/** Član jedne teretane (`gyms/{gymId}/members/{uid}`). */
data class Member(
    val uid: String,
    val name: String,
    val email: String,
    val phone: String,
    val memberNo: Long?,
    val activeUntil: Long?,
    val planName: String?,
    val joinedAt: Long?,
) {
    fun isActive(now: Long = System.currentTimeMillis()): Boolean = activeUntil != null && activeUntil > now
    fun daysLeft(now: Long = System.currentTimeMillis()): Int =
        if (activeUntil == null) 0 else (((activeUntil - now).coerceAtLeast(0) + DAY_MS - 1) / DAY_MS).toInt()

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/** Vlasnik ili radnik jedne teretane (`gyms/{gymId}/staff/{uid}`). */
data class StaffMember(
    val uid: String,
    val name: String,
    val email: String,
    val role: StaffRole,
    private val paymentsAllowed: Boolean,
    private val manualEntryAllowed: Boolean,
) {
    val canTakePayments: Boolean get() = role == StaffRole.OWNER || paymentsAllowed
    val canEnterManually: Boolean get() = role == StaffRole.OWNER || manualEntryAllowed
}

/** Teretana s paketom i opcijama. Paket, opcije, reklame i status mijenja samo glavni admin. */
data class Gym(
    val id: String,
    val info: GymInfo,
    val status: GymStatus,
    val pkg: GymPackage,
    val settings: GymSettings,
    val requestedPackage: GymPackage?,
    val ownerUid: String,
    val ownerName: String,
    val ownerEmail: String,
    val createdAt: Long?,
)

/** Prijava teretane koju glavni admin odobrava. ID je uid vlasnika, pa je najviše jedna po računu. */
data class GymRequest(
    val uid: String,
    val gymName: String,
    val city: String,
    val address: String,
    val phone: String,
    val companyId: String,
    val ownerName: String,
    val ownerEmail: String,
    val status: RequestStatus,
    val reason: String?,
    val createdAt: Long?,
)

/** Paket s cijenom, onako kako ga je glavni admin podesio. */
data class PackagePreset(val pkg: GymPackage, val price: Double?, val settings: GymSettings)

/** Broj ljudi u teretani, za ograničenja paketa. */
data class GymCounters(val workers: Int, val members: Int)

data class BlockedAccount(val uid: String, val name: String, val email: String, val deleted: Boolean)

data class AuditEntry(val id: String, val text: String, val at: Long?)

/** Sve o prijavljenoj osobi. Mijenja se uživo, pa se teretana pojavi čim osoblje upiše uplatu. */
data class Account(
    val person: Person,
    val state: AccountState,
    val gym: Gym?,
    val request: GymRequest?,
) {
    val screen: HomeScreen get() = state.homeScreen()
}

data class OpeningHours(
    val day: String,
    val open: String,
    val close: String,
    val closed: Boolean = false,
)

data class GymInfo(
    val name: String = "Moja teretana",
    val address: String = "",
    val city: String = "",
    val phone: String = "",
    val note: String = "",
    val hours: List<OpeningHours> = DEFAULT_HOURS,
) {
    companion object {
        val DAYS = listOf("Ponedjeljak", "Utorak", "Srijeda", "Četvrtak", "Petak", "Subota", "Nedjelja")
        val DEFAULT_HOURS = DAYS.mapIndexed { i, d ->
            when (i) {
                5 -> OpeningHours(d, "08:00", "20:00")
                6 -> OpeningHours(d, "09:00", "15:00")
                else -> OpeningHours(d, "06:00", "23:00")
            }
        }
    }
}

data class Plan(
    val id: String,
    val name: String,
    val price: Double,
    val days: Int,
    val description: String = "",
    val active: Boolean = true,
)

data class Membership(
    val id: String,
    val uid: String,
    val memberName: String,
    val planName: String,
    val price: Double,
    val days: Int,
    val method: String,
    val from: Long,
    val to: Long,
    val createdByName: String,
    val createdAt: Long?,
)

enum class CheckInStatus { ALLOWED, REPEAT, DENIED, PENDING }

data class CheckIn(
    val id: String,
    val uid: String,
    val name: String,
    val planName: String?,
    val at: Long,
    val staffName: String,
    val status: CheckInStatus,
    val reason: String?,
    val manual: Boolean,
)

data class CheckInMember(
    val uid: String,
    val name: String,
    val memberNo: Long?,
    val planName: String?,
    val activeUntil: Long?,
)

data class CheckInResult(
    val status: CheckInStatus,
    val reason: String?,
    val member: CheckInMember?,
    /** Osoba koja ima račun, ali još nije član ove teretane. */
    val newPersonUid: String? = null,
    val previousAt: Long?,
    val at: Long,
)
