package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.GymCounters
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.util.num
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toGym
import com.benndzamin.gymapp.core.data.util.toMap
import com.benndzamin.gymapp.core.data.util.toPlan
import com.benndzamin.gymapp.core.domain.GymPackage
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Podaci, opcije i vrste članarina teretane u kojoj je prijavljena osoba. */
@Singleton
class GymRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val session: SessionStore,
) {
    private val gymRef get() = db.collection("gyms").document(session.gymId)
    private fun plansRef(gymId: String) = db.collection("gyms").document(gymId).collection("plans")

    fun gym(): Flow<Gym> = gymRef.snapshots().filter { it.exists() }.map { it.toGym() }

    fun counters(): Flow<GymCounters> = gymRef.collection("state").document("counters").snapshots()
        .map { GymCounters(workers = it.num("workers").toInt(), members = it.num("members").toInt()) }

    suspend fun saveGymInfo(info: GymInfo) {
        gymRef.update(info.toMap()).await()
    }

    /** Vlasnik traži drugi paket, a mijenja ga samo glavni admin. */
    suspend fun requestPackage(pkg: GymPackage?) {
        gymRef.update("requestedPackage", pkg?.key).await()
    }

    fun plans(includeInactive: Boolean = false, gymId: String = session.gymId): Flow<List<Plan>> =
        plansRef(gymId).snapshots().map { snap ->
            snap.documents.map { it.toPlan() }
                .filter { includeInactive || it.active }
                .sortedBy { it.days }
        }

    suspend fun savePlan(plan: Plan, gymId: String = session.gymId) {
        val data = mapOf(
            "name" to plan.name.trim(),
            "price" to plan.price,
            "days" to plan.days,
            "description" to plan.description.trim(),
            "active" to plan.active,
        )
        val ref = if (plan.id.isBlank()) plansRef(gymId).document() else plansRef(gymId).document(plan.id)
        ref.set(data).await()
    }
}
