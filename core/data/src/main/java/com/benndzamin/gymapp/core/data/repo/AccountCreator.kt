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
internal suspend fun FirebaseFirestore.createPerson(uid: String, name: String, email: String, phone: String, addedByGym: String? = null) {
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
        ) + (if (addedByGym == null) emptyMap() else mapOf("addedByGym" to addedByGym)),
    )
    batch.set(collection("emailIndex").document(email), mapOf("uid" to uid))
    batch.commit().await()
}

/** Podaci za prvu prijavu koje osoblje preda članu. */
data class NewLogin(val uid: String, val name: String, val email: String, val password: String)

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
        create(name, address, phone, randomPassword(), addedByGym = null).also { auth.sendPasswordResetEmail(address).await() }
    }

    /**
     * Račun člana koji pravi teretana. Ulazi odmah, bez potvrde e-maila, s lozinkom koju mu osoblje preda.
     * Lozinka se nigdje ne čuva, pa se vidi samo ovaj put.
     */
    suspend fun createMember(name: String, email: String, phone: String, gymId: String): NewLogin = mutex.withLock {
        val address = email.trim().lowercase()
        val password = readablePassword()
        val uid = create(name, address, phone, password, gymId)
        db.collection("gymAccounts").document(uid)
            .set(mapOf("gymId" to gymId, "by" to auth.currentUser?.uid, "at" to FieldValue.serverTimestamp()))
            .await()
        NewLogin(uid, name.trim(), address, password)
    }

    private suspend fun create(name: String, address: String, phone: String, password: String, addedByGym: String?): String {
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, APP_NAME)
        val otherAuth = FirebaseAuth.getInstance(app)
        try {
            val user = otherAuth.createUserWithEmailAndPassword(address, password).await().user
                ?: error("Račun nije napravljen.")
            FirebaseFirestore.getInstance(app).createPerson(user.uid, name.trim(), address, phone.trim(), addedByGym)
            return user.uid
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

    // Bez znakova koji se lako pomiješaju (0 i o, 1 i l), jer se lozinka često prepisuje.
    private fun readablePassword(): String {
        val random = SecureRandom()
        fun pick(from: String, count: Int) = (1..count).map { from[random.nextInt(from.length)] }.joinToString("")
        return pick("abcdefghjkmnpqrstuvwxyz", 6) + pick("23456789", 4)
    }

    private companion object {
        const val APP_NAME = "account-creator"
    }
}
