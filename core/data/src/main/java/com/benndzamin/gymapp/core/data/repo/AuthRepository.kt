package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val session: SessionStore,
    private val qrSecrets: QrSecretStore,
) {
    val currentUser: FirebaseUser? get() = auth.currentUser

    val authState: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    /** Registracija: račun, ime, verifikacioni e-mail i profil člana u bazi. */
    suspend fun register(name: String, email: String, phone: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Registracija nije uspjela.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        user.sendEmailVerification().await()
        completeRegistration(name.trim(), phone.trim())
    }

    /**
     * Pravi profil člana i dodjeljuje redni broj. Ako profil već postoji, samo mijenja ime i telefon.
     * Pravila baze dopuštaju novi profil samo s ulogom "member" i bez članarine.
     */
    suspend fun completeRegistration(name: String, phone: String) {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        val userRef = db.collection("users").document(user.uid)
        val counterRef = db.collection("counters").document("members")
        db.runTransaction { tx ->
            val existing = tx.get(userRef)
            if (existing.exists()) {
                tx.update(userRef, mapOf("name" to name, "nameLower" to name.lowercase(), "phone" to phone))
            } else {
                val next = tx.get(counterRef).getLong("next") ?: 1L
                tx.set(counterRef, mapOf("next" to next + 1), SetOptions.merge())
                tx.set(
                    userRef,
                    mapOf(
                        "name" to name,
                        "nameLower" to name.lowercase(),
                        "email" to user.email.orEmpty(),
                        "phone" to phone,
                        "photoUrl" to null,
                        "role" to Role.MEMBER.claim,
                        "memberNo" to next,
                        "activeUntil" to null,
                        "planName" to null,
                        "mustChangePassword" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            null
        }.await()
    }

    suspend fun resendVerification() {
        auth.currentUser?.sendEmailVerification()?.await()
    }

    /** Osvježi korisnika sa servera i vrati da li je e-mail potvrđen. */
    suspend fun reloadVerified(): Boolean {
        val user = auth.currentUser ?: return false
        user.reload().await()
        return auth.currentUser?.isEmailVerified == true
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun changePassword(current: String, newPassword: String) {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        val email = user.email ?: error("Račun nema e-mail.")
        user.reauthenticate(EmailAuthProvider.getCredential(email, current)).await()
        user.updatePassword(newPassword).await()
    }

    /**
     * Uloga iz profila u bazi (`users/{uid}.role`). Ako profil još ne postoji (npr. registracija
     * prekinuta), napravi ga.
     */
    suspend fun resolveRole(forceRefresh: Boolean = true): Role {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        // Svjež token, da pravila baze vide da je e-mail potvrđen.
        user.getIdToken(forceRefresh).await()
        val profile = db.collection("users").document(user.uid).get().await()
        if (!profile.exists()) {
            completeRegistration(user.displayName?.takeIf { it.isNotBlank() } ?: user.email.orEmpty().substringBefore('@'), "")
        }
        val resolved = Role.fromClaim(profile.getString("role")) ?: Role.MEMBER
        session.save(user.uid, resolved)
        return resolved
    }

    suspend fun cachedRole(): Role? = auth.currentUser?.let { session.cachedRole(it.uid) }

    suspend fun signOut() {
        qrSecrets.clear()
        session.clear()
        auth.signOut()
    }
}
