package com.benndzamin.gymapp.core.data.util

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Prati dokument uživo. Firestore prvo vrati keš, pa svježe podatke. */
fun DocumentReference.snapshots(): Flow<DocumentSnapshot> = callbackFlow {
    val reg = addSnapshotListener { snap, err ->
        if (err != null) {
            close(err)
            return@addSnapshotListener
        }
        if (snap != null) trySend(snap)
    }
    awaitClose { reg.remove() }
}

/**
 * Kao [snapshots], ali "dokument ne postoji" javlja tek kad to potvrdi server. Bez toga bi aplikacija
 * bez interneta mogla pomisliti da osoba nema teretanu.
 */
fun DocumentReference.confirmedSnapshots(): Flow<DocumentSnapshot> = callbackFlow {
    val reg = addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
        if (err != null) {
            close(err)
            return@addSnapshotListener
        }
        if (snap != null && (snap.exists() || !snap.metadata.isFromCache)) trySend(snap)
    }
    awaitClose { reg.remove() }
}

fun Query.snapshots(): Flow<QuerySnapshot> = callbackFlow {
    val reg = addSnapshotListener { snap, err ->
        if (err != null) {
            close(err)
            return@addSnapshotListener
        }
        if (snap != null) trySend(snap)
    }
    awaitClose { reg.remove() }
}

fun DocumentSnapshot.millis(field: String): Long? = (get(field) as? Timestamp)?.toDate()?.time

fun DocumentSnapshot.str(field: String): String = getString(field) ?: ""

fun DocumentSnapshot.num(field: String): Double = (get(field) as? Number)?.toDouble() ?: 0.0
