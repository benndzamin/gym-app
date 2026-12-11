package com.benndzamin.gymapp.core.data.repo

import android.util.Base64
import com.benndzamin.gymapp.core.data.qr.QrSecretStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Tajni ključ za QR: lokalno ako postoji, inače ga izda server (jednom po uređaju). */
@Singleton
class QrRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
    private val store: QrSecretStore,
) {
    val uid: String get() = auth.currentUser?.uid ?: error("Nisi prijavljen.")

    fun cachedSecret(): ByteArray? = store.load(uid)

    suspend fun issueSecret(): ByteArray {
        val data = functions.getHttpsCallable("issueQrSecret").call().await().data as Map<*, *>
        val secret = Base64.decode(data["secret"] as String, Base64.NO_WRAP)
        store.save(uid, secret)
        return secret
    }
}
