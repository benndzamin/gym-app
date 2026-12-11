package com.benndzamin.gymapp

import android.app.Application
import com.google.firebase.FirebaseApp
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GymApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // App Check se instalira prije ostalih Firebase poziva. Ništa teško ovdje, zbog brzog pokretanja.
        if (FirebaseApp.getApps(this).isNotEmpty()) installAppCheck()
    }
}
