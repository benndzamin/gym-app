package com.benndzamin.gymapp.core.domain

enum class GymStatus(val key: String) {
    ACTIVE("active"),
    BLOCKED("blocked"),
    ;

    companion object {
        // Nepoznata vrijednost se tretira kao blokirana, da greška u podacima ne otvori pristup.
        fun fromKey(key: Any?): GymStatus = entries.firstOrNull { it.key == key } ?: BLOCKED
    }
}

enum class RequestStatus(val key: String) {
    PENDING("pending"),
    APPROVED("approved"),
    REJECTED("rejected"),
    ;

    companion object {
        fun fromKey(key: Any?): RequestStatus = entries.firstOrNull { it.key == key } ?: PENDING
    }
}

/** Šta se otvara nakon prijave. */
enum class HomeScreen {
    PLATFORM_ADMIN,
    OWNER,
    WORKER,
    GYM_BLOCKED,
    MEMBER,
    REQUEST_PENDING,
    REQUEST_REJECTED,
    NO_GYM,
    ACCOUNT_BLOCKED,
}

/** Sve što je poznato o prijavljenoj osobi, iz baze. */
data class AccountState(
    val isPlatformAdmin: Boolean = false,
    val isBlocked: Boolean = false,
    val staffRole: StaffRole? = null,
    val staffGymStatus: GymStatus? = null,
    val homeGymStatus: GymStatus? = null,
    val requestStatus: RequestStatus? = null,
) {
    /** Član ne bira teretanu: pojavi se kad mu osoblje upiše uplatu. Posao ima prednost nad članstvom. */
    fun homeScreen(): HomeScreen = when {
        isPlatformAdmin -> HomeScreen.PLATFORM_ADMIN
        isBlocked -> HomeScreen.ACCOUNT_BLOCKED
        staffRole != null && staffGymStatus == GymStatus.BLOCKED -> HomeScreen.GYM_BLOCKED
        staffRole == StaffRole.OWNER -> HomeScreen.OWNER
        staffRole == StaffRole.WORKER -> HomeScreen.WORKER
        homeGymStatus == GymStatus.BLOCKED -> HomeScreen.GYM_BLOCKED
        homeGymStatus == GymStatus.ACTIVE -> HomeScreen.MEMBER
        requestStatus == RequestStatus.PENDING -> HomeScreen.REQUEST_PENDING
        requestStatus == RequestStatus.REJECTED -> HomeScreen.REQUEST_REJECTED
        else -> HomeScreen.NO_GYM
    }
}

enum class StaffRole(val key: String) {
    OWNER("owner"),
    WORKER("worker"),
    ;

    companion object {
        fun fromKey(key: Any?): StaffRole? = entries.firstOrNull { it.key == key }
    }
}

private const val DAY_MS = 24L * 60 * 60 * 1000

/** Nova članarina počinje danas ili od kraja trenutne, ako je još aktivna. */
fun membershipPeriod(now: Long, activeUntil: Long?, days: Int): LongRange {
    require(days > 0) { "Članarina mora trajati barem jedan dan." }
    val from = maxOf(now, activeUntil ?: 0L)
    return from..(from + days * DAY_MS)
}
