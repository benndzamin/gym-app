package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.data.util.num
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.str
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.data.util.toStaffMember
import com.benndzamin.gymapp.core.domain.StaffRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.tasks.await

/**
 * Računi radnika. Pravi ih vlasnik, a koliko ih smije biti određuje paket (provjerava i baza).
 * Glavni admin iste radnje radi u bilo kojoj teretani, pa navodi `gymId`.
 */
@Singleton
class StaffRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val session: SessionStore,
    private val accounts: AccountCreator,
) {
    private fun gym(id: String) = db.collection("gyms").document(id)
    private fun counters(gymId: String) = gym(gymId).collection("state").document("counters")

    /** Vlasnik prvi, pa radnici po imenu. */
    fun staff(gymId: String = session.gymId): Flow<List<StaffMember>> = gym(gymId).collection("staff").snapshots().map { snap ->
        snap.documents.mapNotNull { it.toStaffMember() }.sortedWith(compareBy({ it.role }, { it.name.lowercase() }))
    }

    fun me(): Flow<StaffMember> =
        gym(session.gymId).collection("staff").document(auth.currentUser?.uid ?: error("Nisi prijavljen.")).snapshots()
            .mapNotNull { it.toStaffMember() }

    suspend fun addWorker(
        name: String,
        email: String,
        canTakePayments: Boolean,
        canEnterManually: Boolean,
        gymId: String = session.gymId,
    ) {
        val gymRef = gym(gymId)
        val countersRef = counters(gymId)
        // Prvo ograničenje, da se ne napravi račun koji se ne može dodati.
        val max = gymRef.get().await().toGym().settings
        if (!max.canAddWorker(countersRef.get().await().num("workers").toInt())) error(LIMIT_REACHED)

        val uid = accounts.findOrCreate(name, email, "")
        val userRef = db.collection("users").document(uid)
        val staffRef = gymRef.collection("staff").document(uid)
        db.runTransaction { tx ->
            val user = tx.get(userRef)
            val counters = tx.get(countersRef)
            val settings = tx.get(gymRef).toGym().settings
            if (!user.exists()) error("Račun ne postoji.")
            when (user.getString("staffGymId")) {
                null -> Unit
                gymRef.id -> error("Ova osoba već radi u ovoj teretani.")
                else -> error("Ova osoba već radi u drugoj teretani.")
            }
            val workers = counters.num("workers").toInt()
            if (!settings.canAddWorker(workers)) error(LIMIT_REACHED)
            tx.set(
                staffRef,
                mapOf(
                    "role" to StaffRole.WORKER.key,
                    "name" to user.str("name"),
                    "email" to user.str("email"),
                    "canTakePayments" to canTakePayments,
                    "canEnterManually" to canEnterManually,
                    "addedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(countersRef, mapOf("workers" to workers + 1, "last" to uid))
            tx.update(userRef, "staffGymId", gymRef.id)
            null
        }.await()
    }

    suspend fun setPermissions(
        uid: String,
        canTakePayments: Boolean,
        canEnterManually: Boolean,
        gymId: String = session.gymId,
    ) {
        gym(gymId).collection("staff").document(uid)
            .update(mapOf("canTakePayments" to canTakePayments, "canEnterManually" to canEnterManually))
            .await()
    }

    /** Radnik gubi pristup odmah. Njegove upisane uplate i ulazi ostaju. */
    suspend fun removeWorker(uid: String, gymId: String = session.gymId) {
        val gymRef = gym(gymId)
        val countersRef = counters(gymId)
        db.runTransaction { tx ->
            val workers = tx.get(countersRef).num("workers").toInt()
            tx.delete(gymRef.collection("staff").document(uid))
            tx.update(countersRef, mapOf("workers" to workers - 1, "last" to uid))
            tx.update(db.collection("users").document(uid), "staffGymId", null)
            null
        }.await()
    }

    private companion object {
        const val LIMIT_REACHED = "Paket nema više mjesta za radnike. Ukloni nekoga ili uzmi veći paket."
    }
}
