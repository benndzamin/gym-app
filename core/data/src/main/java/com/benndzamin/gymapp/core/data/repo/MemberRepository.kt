package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.util.millis
import com.benndzamin.gymapp.core.data.util.num
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.str
import com.benndzamin.gymapp.core.data.util.toCheckIn
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.data.util.toMember
import com.benndzamin.gymapp.core.data.util.toMembership
import com.benndzamin.gymapp.core.data.util.toPerson
import com.benndzamin.gymapp.core.domain.membershipPeriod
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Članovi teretane, članarine i historija ulazaka. */
@Singleton
class MemberRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val session: SessionStore,
) {
    private val uid: String get() = auth.currentUser?.uid ?: error("Nisi prijavljen.")
    private val gymRef get() = db.collection("gyms").document(session.gymId)
    private val membersRef get() = gymRef.collection("members")
    private val paymentsRef get() = gymRef.collection("payments")

    // ---- član: svoje ----

    fun myProfile(): Flow<Member> = member(uid)

    fun myMemberships(): Flow<List<Membership>> = memberships(uid)

    fun myCheckIns(limit: Long = 200): Flow<List<CheckIn>> =
        gymRef.collection("checkins")
            .whereEqualTo("uid", uid)
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(limit)
            .snapshots()
            .map { snap -> snap.documents.map { it.toCheckIn() } }

    /** Ime i telefon stoje u računu i u teretani, pa se mijenjaju zajedno. */
    suspend fun updateMyProfile(name: String, phone: String) {
        val data = mapOf("name" to name.trim(), "nameLower" to name.trim().lowercase(), "phone" to phone.trim())
        db.batch()
            .update(db.collection("users").document(uid), data)
            .update(membersRef.document(uid), data)
            .commit()
            .await()
    }

    // ---- osoblje ----

    fun member(uid: String): Flow<Member> =
        membersRef.document(uid).snapshots().filter { it.exists() }.map { it.toMember() }

    /** Za teretanu od nekoliko stotina članova dovoljno je učitati sve i filtrirati lokalno. */
    fun members(gymId: String = session.gymId): Flow<List<Member>> =
        db.collection("gyms").document(gymId).collection("members").orderBy("nameLower").snapshots().map { snap -> snap.documents.map { it.toMember() } }

    fun memberships(uid: String): Flow<List<Membership>> =
        paymentsRef
            .whereEqualTo("uid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshots()
            .map { snap -> snap.documents.map { it.toMembership() } }

    /** Uplate od [fromMillis] do sada (za pregled prihoda). */
    fun paymentsSince(fromMillis: Long): Flow<List<Membership>> =
        paymentsRef
            .whereGreaterThanOrEqualTo("createdAt", Timestamp(Date(fromMillis)))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.map { it.toMembership() } }

    /** Osoba s računom u aplikaciji, i kad još nije član nijedne teretane. */
    suspend fun findPerson(email: String): Person {
        val uid = db.collection("emailIndex").document(email.trim().lowercase()).get().await().getString("uid")
            ?: error("Nema računa s tim e-mailom. Napravi članu račun ili neka se sam registruje.")
        return person(uid)
    }

    suspend fun person(uid: String): Person {
        val doc = db.collection("users").document(uid).get().await()
        if (!doc.exists()) error("Račun ne postoji.")
        return doc.toPerson()
    }

    suspend fun isMember(uid: String, gymId: String = session.gymId): Boolean =
        db.collection("gyms").document(gymId).collection("members").document(uid).get().await().exists()

    /**
     * Upisuje uplatu. Prva uplata osobu učini članom, i tada joj se ova teretana sama pojavi u
     * aplikaciji. Sve je jedan korak: ili se upiše sve, ili ništa. Vraća novi datum isteka.
     */
    suspend fun recordPayment(
        memberUid: String,
        planId: String,
        method: String,
        gymId: String = session.gymId,
    ): Long {
        val staffUid = uid
        val gymRef = db.collection("gyms").document(gymId)
        val userRef = db.collection("users").document(memberUid)
        val memberRef = gymRef.collection("members").document(memberUid)
        val planRef = gymRef.collection("plans").document(planId)
        val countersRef = gymRef.collection("state").document("counters")
        val staffRef = gymRef.collection("staff").document(staffUid)
        val paymentRef = gymRef.collection("payments").document()

        return db.runTransaction { tx ->
            val user = tx.get(userRef)
            val member = tx.get(memberRef)
            val plan = tx.get(planRef)
            // Glavni admin nije među osobljem teretane.
            val staffName = tx.get(staffRef).str("name").ifBlank { "Glavni admin" }
            val counters = if (member.exists()) null else tx.get(countersRef)
            val settings = if (member.exists()) null else tx.get(gymRef).toGym().settings
            if (!user.exists()) error("Račun ovog člana više ne postoji.")
            if (!plan.exists() || plan.getBoolean("active") == false) error("Vrsta članarine ne postoji.")

            val days = plan.num("days").toInt()
            val period = membershipPeriod(System.currentTimeMillis(), member.millis("activeUntil"), days)
            val until = Timestamp(Date(period.last))
            val membership = mapOf(
                "activeUntil" to until,
                "planId" to planId,
                "planName" to plan.str("name"),
                "lastPaymentId" to paymentRef.id,
            )

            if (counters == null) {
                tx.update(memberRef, membership)
            } else {
                val count = counters.num("members").toInt()
                if (settings?.canAddMember(count) == false) {
                    error("Paket dozvoljava najviše ${settings.maxMembers} članova. Uzmi veći paket.")
                }
                val memberNo = counters.getLong("nextMemberNo") ?: 1L
                tx.set(
                    memberRef,
                    membership + mapOf(
                        "name" to user.str("name"),
                        "nameLower" to user.str("name").lowercase(),
                        "email" to user.str("email"),
                        "phone" to user.str("phone"),
                        "memberNo" to memberNo,
                        "joinedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.update(countersRef, mapOf("members" to count + 1, "nextMemberNo" to memberNo + 1, "last" to memberUid))
            }
            tx.set(
                paymentRef,
                mapOf(
                    "uid" to memberUid,
                    "memberName" to user.str("name"),
                    "planId" to planId,
                    "planName" to plan.str("name"),
                    "price" to plan.get("price"),
                    "days" to days,
                    "method" to if (method == "card") "card" else "cash",
                    "from" to Timestamp(Date(period.first)),
                    "to" to until,
                    "createdBy" to staffUid,
                    "createdByName" to staffName,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (user.getString("homeGymId") != gymRef.id) tx.update(userRef, "homeGymId", gymRef.id)
            period.last
        }.await()
    }

    /** Uklanja člana iz teretane. Uplate i ulazi ostaju u evidenciji. Smije samo vlasnik ili glavni admin. */
    suspend fun removeMember(memberUid: String, gymId: String = session.gymId) {
        val gymRef = db.collection("gyms").document(gymId)
        val userRef = db.collection("users").document(memberUid)
        val countersRef = gymRef.collection("state").document("counters")
        db.runTransaction { tx ->
            val user = tx.get(userRef)
            val count = tx.get(countersRef).num("members").toInt()
            tx.delete(gymRef.collection("members").document(memberUid))
            tx.update(countersRef, mapOf("members" to count - 1, "last" to memberUid))
            if (user.getString("homeGymId") == gymRef.id) tx.update(userRef, "homeGymId", null)
            null
        }.await()
    }

    /** Firebase šalje članu e-mail s linkom za novu lozinku. */
    suspend fun sendResetLink(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }
}
