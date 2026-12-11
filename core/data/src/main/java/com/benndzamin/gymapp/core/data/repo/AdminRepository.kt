package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toMembership
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Radnje koje smije samo administrator. */
@Singleton
class AdminRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
) {
    suspend fun setRole(email: String, role: Role) {
        functions.getHttpsCallable("setRole").call(mapOf("email" to email.trim(), "role" to role.claim)).await()
    }

    /** Postavlja privremenu lozinku i vraća je (admin je kaže članu). */
    suspend fun setTempPassword(uid: String): String {
        val data = functions.getHttpsCallable("setTempPassword").call(mapOf("uid" to uid)).await().data as Map<*, *>
        return data["password"] as String
    }

    /** Firebase šalje članu e-mail s linkom za novu lozinku. */
    suspend fun sendResetLink(email: String) {
        auth.sendPasswordResetEmail(email).await()
    }

    /** Uplate od [fromMillis] do sada (za pregled prihoda). */
    fun paymentsSince(fromMillis: Long): Flow<List<Membership>> =
        db.collection("memberships")
            .whereGreaterThanOrEqualTo("createdAt", Timestamp(Date(fromMillis)))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.map { it.toMembership() } }
}
