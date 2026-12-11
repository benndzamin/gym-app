package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.benndzamin.gymapp.core.data.util.millis
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.str
import com.benndzamin.gymapp.core.data.util.toCheckIn
import com.benndzamin.gymapp.core.data.util.toMembership
import com.benndzamin.gymapp.core.data.util.toUserProfile
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Profili, članarine i historija ulazaka. */
@Singleton
class MemberRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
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

    /**
     * Evidentira uplatu i produžava članarinu. Nova počinje danas ili od kraja trenutne, ako je još
     * aktivna. Vraća novi datum isteka.
     */
    suspend fun extendMembership(memberUid: String, planId: String, method: String): Long {
        val staffUid = uid
        val staffName = db.collection("users").document(staffUid).get().await().str("name")
        val membershipRef = db.collection("memberships").document(UUID.randomUUID().toString().replace("-", ""))
        val userRef = db.collection("users").document(memberUid)
        val planRef = db.collection("plans").document(planId)

        return db.runTransaction { tx ->
            val user = tx.get(userRef)
            val plan = tx.get(planRef)
            if (!user.exists()) error("Član nije pronađen.")
            if (!plan.exists() || plan.getBoolean("active") == false) error("Vrsta članarine ne postoji.")

            val from = maxOf(System.currentTimeMillis(), user.millis("activeUntil") ?: 0L)
            val days = plan.getLong("days") ?: error("Vrsta članarine nema trajanje.")
            val to = from + days * UserProfile.DAY_MS

            tx.set(
                membershipRef,
                mapOf(
                    "uid" to memberUid,
                    "memberName" to user.str("name"),
                    "planId" to planId,
                    "planName" to plan.str("name"),
                    "price" to plan.get("price"),
                    "days" to days,
                    "method" to if (method == "card") "card" else "cash",
                    "from" to Timestamp(Date(from)),
                    "to" to Timestamp(Date(to)),
                    "createdBy" to staffUid,
                    "createdByName" to staffName,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(
                userRef,
                mapOf("activeUntil" to Timestamp(Date(to)), "planName" to plan.str("name"), "planId" to planId),
            )
            to
        }.await()
    }
}
