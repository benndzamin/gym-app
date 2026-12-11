package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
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

    /** Registracija: račun, ime, verifikacioni e-mail i profil člana na serveru. */
    suspend fun register(name: String, email: String, phone: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Registracija nije uspjela.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        user.sendEmailVerification().await()
        completeRegistration(name.trim(), phone.trim())
    }

    suspend fun completeRegistration(name: String, phone: String) {
        functions.getHttpsCallable("completeRegistration")
            .call(mapOf("name" to name, "phone" to phone))
            .await()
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
        functions.getHttpsCallable("passwordChanged").call().await()
    }

    /**
     * Uloga iz tokena (custom claim). Ako profil još ne postoji (npr. registracija prekinuta),
     * napravi ga i pročitaj ulogu ponovo.
     */
    suspend fun resolveRole(forceRefresh: Boolean = true): Role {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        var role = Role.fromClaim(user.getIdToken(forceRefresh).await().claims["role"])
        if (role == null) {
            completeRegistration(user.displayName?.takeIf { it.isNotBlank() } ?: user.email.orEmpty().substringBefore('@'), "")
            role = Role.fromClaim(user.getIdToken(true).await().claims["role"])
        }
        val resolved = role ?: Role.MEMBER
        session.save(user.uid, resolved)
        return resolved
    }

    suspend fun cachedRole(): Role? = auth.currentUser?.let { session.cachedRole(it.uid) }

    /** Prvo podešavanje: e-mail iz BOOTSTRAP_ADMIN_EMAIL postaje administrator. */
    suspend fun bootstrapAdmin(): Role {
        functions.getHttpsCallable("bootstrapAdmin").call().await()
        return resolveRole(forceRefresh = true)
    }

    suspend fun signOut() {
        qrSecrets.clear()
        session.clear()
        auth.signOut()
    }
}
