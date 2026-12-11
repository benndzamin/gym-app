package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.util.snapshots
import com.benndzamin.gymapp.core.data.util.toMembership
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Radnje koje smije samo administrator (provjeravaju ih pravila baze). */
@Singleton
class AdminRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) {
    /** Mijenja ulogu korisnika po e-mailu. Važi kad korisnik ponovo otvori aplikaciju. */
    suspend fun setRole(email: String, role: Role) {
        val target = db.collection("users")
            .whereEqualTo("email", email.trim().lowercase())
            .limit(1)
            .get()
            .await()
            .documents
            .firstOrNull()
            ?: error("Nema korisnika s tim e-mailom. Neka se prvo registruje u aplikaciji.")
        if (target.id == auth.currentUser?.uid) error("Ne možete mijenjati svoju ulogu.")
        target.reference.update("role", role.claim).await()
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
