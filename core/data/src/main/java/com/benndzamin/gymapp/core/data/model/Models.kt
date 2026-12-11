package com.benndzamin.gymapp.core.data.model

enum class Role(val claim: String, val label: String) {
    ADMIN("admin", "Administrator"),
    STAFF("staff", "Radnik"),
    MEMBER("member", "Član"),
    ;

    companion object {
        fun fromClaim(value: Any?): Role? = entries.firstOrNull { it.claim == value }
    }
}

data class UserProfile(
    val uid: String,
    val name: String,
    val email: String,
    val phone: String,
    val role: Role,
    val memberNo: Long?,
    val activeUntil: Long?,
    val planName: String?,
    val mustChangePassword: Boolean,
    val createdAt: Long?,
) {
    fun isActive(now: Long = System.currentTimeMillis()): Boolean = activeUntil != null && activeUntil > now
    fun daysLeft(now: Long = System.currentTimeMillis()): Int =
        if (activeUntil == null) 0 else (((activeUntil - now).coerceAtLeast(0) + DAY_MS - 1) / DAY_MS).toInt()

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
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
    val previousAt: Long?,
    val at: Long,
)
