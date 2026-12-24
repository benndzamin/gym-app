package com.benndzamin.gymapp.core.data.repo

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/** Novi račun bez teretane. Isti zapis nastaje pri registraciji i kad račun pravi neko drugi. */
internal suspend fun FirebaseFirestore.createPerson(uid: String, name: String, email: String, phone: String) {
    val batch = batch()
    batch.set(
        collection("users").document(uid),
        mapOf(
            "name" to name,
            "nameLower" to name.lowercase(),
            "email" to email,
            "phone" to phone,
            "photoUrl" to null,
            "homeGymId" to null,
            "staffGymId" to null,
            "createdAt" to FieldValue.serverTimestamp(),
        ),
    )
    batch.set(collection("emailIndex").document(email), mapOf("uid" to uid))
    batch.commit().await()
}

/**
 * Pravi račun za drugu osobu (radnik, vlasnik, klijent) i šalje joj link da sama postavi lozinku.
 *
 * Firebase nakon pravljenja računa odmah prijavi novu osobu, pa se to radi u odvojenoj Firebase
 * instanci. Tako onaj ko pravi račun ostaje prijavljen.
 */
@Singleton
class AccountCreator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
) {
    private val mutex = Mutex()

    /** Vraća uid. Ako račun s tim e-mailom već postoji, koristi njega i ne šalje ništa. */
    suspend fun findOrCreate(name: String, email: String, phone: String): String = mutex.withLock {
        val address = email.trim().lowercase()
        existing(address)?.let { return@withLock it }

        val app = FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, APP_NAME)
        val otherAuth = FirebaseAuth.getInstance(app)
        try {
            val user = otherAuth.createUserWithEmailAndPassword(address, randomPassword()).await().user
                ?: error("Račun nije napravljen.")
            FirebaseFirestore.getInstance(app).createPerson(user.uid, name.trim(), address, phone.trim())
            auth.sendPasswordResetEmail(address).await()
            user.uid
        } catch (e: FirebaseAuthUserCollisionException) {
            throw IllegalStateException("Račun s tim e-mailom postoji, ali nije dovršen. Neka se osoba prvo prijavi u aplikaciju.", e)
        } finally {
            otherAuth.signOut()
        }
    }

    suspend fun existing(email: String): String? =
        db.collection("emailIndex").document(email.trim().lowercase()).get().await().getString("uid")

    // Niko ne vidi ovu lozinku. Osoba je zamijeni svojom preko linka iz e-maila.
    private fun randomPassword(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) } + "aA1!"
    }

    private companion object {
        const val APP_NAME = "account-creator"
    }
}
