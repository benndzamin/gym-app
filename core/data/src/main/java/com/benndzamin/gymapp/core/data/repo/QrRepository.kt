package com.benndzamin.gymapp.core.data.repo

import android.util.Base64
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** Tajni ključ za QR: lokalno ako postoji, inače se napravi novi i upiše u bazu (jednom po uređaju). */
@Singleton
class QrRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val store: QrSecretStore,
) {
    val uid: String get() = auth.currentUser?.uid ?: error("Nisi prijavljen.")

    fun cachedSecret(): ByteArray? = store.load(uid)

    /** Novi ključ poništava stari (promjena uređaja). */
    suspend fun issueSecret(): ByteArray {
        val user = auth.currentUser ?: error("Nisi prijavljen.")
        user.getIdToken(true).await()
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        // Transakcija ne uspijeva bez mreže, pa se ključ ne pokaže dok ga baza ne prihvati.
        val ref = db.collection("qrSecrets").document(user.uid)
        db.runTransaction { tx ->
            tx.set(
                ref,
                mapOf(
                    "secret" to Base64.encodeToString(secret, Base64.NO_WRAP),
                    "lastStep" to 0L,
                    "issuedAt" to FieldValue.serverTimestamp(),
                ),
            )
            null
        }.await()
        store.save(user.uid, secret)
        return secret
    }
}
