package com.benndzamin.gymapp.core.data.util

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.GymRequest
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.OpeningHours
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymSettings
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.RequestStatus
import com.benndzamin.gymapp.core.domain.StaffRole
import com.google.firebase.firestore.DocumentSnapshot

fun DocumentSnapshot.toPerson(): Person = Person(
    uid = id,
    name = str("name"),
    email = str("email"),
    phone = str("phone"),
    homeGymId = getString("homeGymId"),
    staffGymId = getString("staffGymId"),
    createdAt = millis("createdAt"),
)

fun DocumentSnapshot.toMember(): Member = Member(
    uid = id,
    name = str("name"),
    email = str("email"),
    phone = str("phone"),
    memberNo = getLong("memberNo"),
    activeUntil = millis("activeUntil"),
    planName = getString("planName"),
    joinedAt = millis("joinedAt"),
)

fun DocumentSnapshot.toStaffMember(): StaffMember? = StaffRole.fromKey(getString("role"))?.let { role ->
    StaffMember(
        uid = id,
        name = str("name"),
        email = str("email"),
        role = role,
        paymentsAllowed = getBoolean("canTakePayments") == true,
        manualEntryAllowed = getBoolean("canEnterManually") == true,
    )
}

fun DocumentSnapshot.toGym(): Gym = Gym(
    id = id,
    info = toGymInfo(),
    status = GymStatus.fromKey(getString("status")),
    pkg = GymPackage.fromKey(getString("package")) ?: GymPackage.FREE,
    settings = GymSettings.fromMap(get("settings") as? Map<*, *>),
    requestedPackage = GymPackage.fromKey(getString("requestedPackage")),
    ownerUid = str("ownerUid"),
    ownerName = str("ownerName"),
    ownerEmail = str("ownerEmail"),
    createdAt = millis("createdAt"),
)

fun DocumentSnapshot.toGymRequest(): GymRequest = GymRequest(
    uid = id,
    gymName = str("gymName"),
    city = str("city"),
    address = str("address"),
    phone = str("phone"),
    companyId = str("companyId"),
    ownerName = str("ownerName"),
    ownerEmail = str("ownerEmail"),
    status = RequestStatus.fromKey(getString("status")),
    reason = getString("reason"),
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
