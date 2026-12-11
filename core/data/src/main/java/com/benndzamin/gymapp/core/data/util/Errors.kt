package com.benndzamin.gymapp.core.data.util

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException

/** Poruka greške koju korisnik razumije. */
fun Throwable.userMessage(): String = when (this) {
    is FirebaseNetworkException -> "Nema internet konekcije. Pokušaj ponovo."
    is FirebaseAuthWeakPasswordException -> "Lozinka je preslaba. Najmanje 8 znakova i barem jedan broj."
    is FirebaseAuthUserCollisionException -> "Račun s tim e-mailom već postoji."
    is FirebaseAuthInvalidUserException -> "Pogrešan e-mail ili lozinka."
    is FirebaseAuthInvalidCredentialsException -> "Pogrešan e-mail ili lozinka."
    is FirebaseFunctionsException -> when (code) {
        FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
            "Server nije dostupan. Provjeri internet."
        else -> message ?: "Greška na serveru."
    }
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Nemaš dozvolu za ovo."
        FirebaseFirestoreException.Code.UNAVAILABLE -> "Nema internet konekcije."
        else -> message ?: "Greška baze podataka."
    }
    else -> message ?: "Nešto nije u redu. Pokušaj ponovo."
}

/** Da li je greška nastala zbog mreže (pa radnja može čekati da se mreža vrati). */
fun Throwable.isNetworkError(): Boolean = this is FirebaseNetworkException ||
    (this is FirebaseFunctionsException && (code == FirebaseFunctionsException.Code.UNAVAILABLE || code == FirebaseFunctionsException.Code.DEADLINE_EXCEEDED)) ||
    cause?.isNetworkError() == true
