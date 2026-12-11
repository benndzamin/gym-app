package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toCheckIn
import com.benndzamin.gymapp.core.data.util.toMembership
import com.benndzamin.gymapp.core.data.util.toUserProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Profili, članarine i historija ulazaka. */
@Singleton
class MemberRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
) {
    private val uid: String get() = auth.currentUser?.uid ?: error("Nisi prijavljen.")

    // ---- član: svoje ----

    fun myProfile(): Flow<UserProfile> = profile(uid)

    fun myMemberships(): Flow<List<Membership>> = memberships(uid)

    fun myCheckIns(limit: Long = 200): Flow<List<CheckIn>> =
        db.collection("checkins")
            .whereEqualTo("uid", uid)
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(limit)
            .snapshots()
            .map { snap -> snap.documents.map { it.toCheckIn() } }

    suspend fun updateMyProfile(name: String, phone: String) {
        db.collection("users").document(uid).update(
            mapOf("name" to name.trim(), "nameLower" to name.trim().lowercase(), "phone" to phone.trim()),
        ).await()
    }

    // ---- radnik / admin ----

    fun profile(uid: String): Flow<UserProfile> =
        db.collection("users").document(uid).snapshots()
            .filter { it.exists() }
            .map { it.toUserProfile() }

    fun memberships(uid: String): Flow<List<Membership>> =
        db.collection("memberships")
            .whereEqualTo("uid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshots()
            .map { snap -> snap.documents.map { it.toMembership() } }

    /** Svi korisnici s ulogom (članovi, radnici...). Za manju teretanu dovoljno je učitati sve i filtrirati lokalno. */
    fun usersWithRole(role: Role): Flow<List<UserProfile>> =
        db.collection("users")
            .whereEqualTo("role", role.claim)
            .orderBy("nameLower")
            .snapshots()
            .map { snap -> snap.documents.map { it.toUserProfile() } }

    /** Evidentira uplatu i produžava članarinu (Cloud Function). Vraća novi datum isteka. */
    suspend fun extendMembership(memberUid: String, planId: String, method: String): Long {
        val result = functions.getHttpsCallable("extendMembership").call(
            mapOf(
                "uid" to memberUid,
                "planId" to planId,
                "method" to method,
                "requestId" to UUID.randomUUID().toString().replace("-", ""),
            ),
        ).await()
        val data = result.data as? Map<*, *>
        return (data?.get("activeUntil") as? Number)?.toLong() ?: 0L
    }
}
