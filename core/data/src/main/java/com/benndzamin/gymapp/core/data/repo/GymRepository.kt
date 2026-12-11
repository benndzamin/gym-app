package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toGymInfo
import com.benndzamin.gymapp.core.data.util.toMap
import com.benndzamin.gymapp.core.data.util.toPlan
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Podaci o teretani (radno vrijeme, adresa) i vrste članarina. */
@Singleton
class GymRepository @Inject constructor(private val db: FirebaseFirestore) {
    private val infoRef get() = db.collection("gym").document("info")

    fun gymInfo(): Flow<GymInfo> = infoRef.snapshots().map { it.toGymInfo() }

    suspend fun saveGymInfo(info: GymInfo) {
        infoRef.set(info.toMap()).await()
    }

    fun plans(includeInactive: Boolean = false): Flow<List<Plan>> =
        db.collection("plans").snapshots().map { snap ->
            snap.documents.map { it.toPlan() }
                .filter { includeInactive || it.active }
                .sortedBy { it.days }
        }

    suspend fun savePlan(plan: Plan) {
        val data = mapOf(
            "name" to plan.name.trim(),
            "price" to plan.price,
            "days" to plan.days,
            "description" to plan.description.trim(),
            "active" to plan.active,
        )
        val ref = if (plan.id.isBlank()) db.collection("plans").document() else db.collection("plans").document(plan.id)
        ref.set(data).await()
    }
}
