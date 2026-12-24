package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.domain.RequestStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/** Vlasnik prijavljuje svoju teretanu. Jedan račun može imati samo jednu prijavu. */
@Singleton
class GymRequestRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) {
    /** Nova prijava, ispravka dok čeka ili ponovno slanje nakon odbijanja. */
    suspend fun submit(gymName: String, city: String, address: String, phone: String, companyId: String) {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        val ownerName = db.collection("users").document(user.uid).get().await().getString("name").orEmpty()
        db.collection("gymRequests").document(user.uid).set(
            mapOf(
                "gymName" to gymName.trim(),
                "city" to city.trim(),
                "address" to address.trim(),
                "phone" to phone.trim(),
                "companyId" to companyId.trim(),
                "ownerName" to ownerName,
                "ownerEmail" to user.email.orEmpty(),
                "status" to RequestStatus.PENDING.key,
                "reason" to null,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }
}
