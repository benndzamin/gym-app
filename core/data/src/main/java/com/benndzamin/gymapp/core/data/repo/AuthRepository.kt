package com.benndzamin.gymapp.core.data.repo

import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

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

    /** Registracija: račun, ime, verifikacioni e-mail i profil u bazi. [ownsGym]: želi prijaviti svoju teretanu. */
    suspend fun register(name: String, email: String, phone: String, password: String, ownsGym: Boolean) {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Registracija nije uspjela.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        session.setWantsGym(ownsGym)
        user.sendEmailVerification().await()
        db.createPerson(user.uid, name.trim(), user.email.orEmpty(), phone.trim())
    }

    /**
     * Dopuni profil ako registracija nije dovršena (npr. pukla mreža) ili je račun iz stare verzije.
     * Token se osvježi, da pravila baze vide da je e-mail potvrđen.
     */
    suspend fun ensureProfile() {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        user.getIdToken(true).await()
        val email = user.email.orEmpty()
        val profile = db.collection("users").document(user.uid).get().await()
        if (!profile.exists()) {
            if (db.collection("blocked").document(user.uid).get().await().exists()) return
            val name = user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
            db.createPerson(user.uid, name, email, "")
            return
        }
        val index = db.collection("emailIndex").document(email)
        if (!index.get().await().exists()) index.set(mapOf("uid" to user.uid)).await()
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

    /**
     * Smije li prijavljena osoba u aplikaciju. Ko se sam registrovao mora potvrditi e-mail. Član kojem je
     * račun napravila teretana ulazi odmah, ali ako počne raditi u teretani, i on mora potvrditi e-mail.
     * Probne prijave, koje pravi glavni admin, uvijek ulaze.
     */
    suspend fun canEnter(): Boolean {
        if (reloadVerified()) return true
        val uid = auth.currentUser?.uid ?: return false
        if (db.collection("testAccounts").document(uid).get().await().exists()) return true
        if (!db.collection("gymAccounts").document(uid).get().await().exists()) return false
        return db.collection("users").document(uid).get().await().getString("staffGymId") == null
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

    suspend fun signOut() {
        qrSecrets.clear()
        session.clear()
        auth.signOut()
    }
}
