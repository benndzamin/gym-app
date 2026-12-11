package com.benndzamin.gymapp.core.data.util

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.OpeningHours
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.google.firebase.firestore.DocumentSnapshot

fun DocumentSnapshot.toUserProfile(): UserProfile = UserProfile(
    uid = id,
    name = str("name"),
    email = str("email"),
    phone = str("phone"),
    role = Role.fromClaim(getString("role")) ?: Role.MEMBER,
    memberNo = getLong("memberNo"),
    activeUntil = millis("activeUntil"),
    planName = getString("planName"),
    mustChangePassword = getBoolean("mustChangePassword") == true,
    createdAt = millis("createdAt"),
)

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toGymInfo(): GymInfo {
    if (!exists()) return GymInfo()
    val hours = (get("hours") as? List<Map<String, Any?>>)?.map {
        OpeningHours(
            day = it["day"] as? String ?: "",
            open = it["open"] as? String ?: "",
            close = it["close"] as? String ?: "",
            closed = it["closed"] as? Boolean ?: false,
        )
    }
    return GymInfo(
        name = getString("name") ?: GymInfo().name,
        address = str("address"),
        city = str("city"),
        phone = str("phone"),
        note = str("note"),
        hours = hours?.takeIf { it.isNotEmpty() } ?: GymInfo.DEFAULT_HOURS,
    )
}

fun GymInfo.toMap(): Map<String, Any> = mapOf(
    "name" to name,
    "address" to address,
    "city" to city,
    "phone" to phone,
    "note" to note,
    "hours" to hours.map { mapOf("day" to it.day, "open" to it.open, "close" to it.close, "closed" to it.closed) },
)

fun DocumentSnapshot.toPlan(): Plan = Plan(
    id = id,
    name = str("name"),
    price = num("price"),
    days = num("days").toInt(),
    description = str("description"),
    active = getBoolean("active") != false,
)

fun DocumentSnapshot.toMembership(): Membership = Membership(
    id = id,
    uid = str("uid"),
    memberName = str("memberName"),
    planName = str("planName"),
    price = num("price"),
    days = num("days").toInt(),
    method = str("method"),
    from = millis("from") ?: 0L,
    to = millis("to") ?: 0L,
    createdByName = str("createdByName"),
    createdAt = millis("createdAt"),
)

fun parseStatus(value: String?): CheckInStatus = when (value) {
    "allowed" -> CheckInStatus.ALLOWED
    "repeat" -> CheckInStatus.REPEAT
    else -> CheckInStatus.DENIED
}

fun DocumentSnapshot.toCheckIn(): CheckIn = CheckIn(
    id = id,
    uid = str("uid"),
    name = str("name"),
    planName = getString("planName"),
    at = millis("at") ?: 0L,
    staffName = str("staffName"),
    status = parseStatus(getString("result")),
    reason = getString("reason"),
    manual = getBoolean("manual") == true,
)
