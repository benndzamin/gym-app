package com.benndzamin.gymapp

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug build: App Check s debug providerom. Pri prvom pokretanju Logcat ispiše debug token
 * ("DebugAppCheckProvider") koji se doda u Firebase konzoli > App Check > Manage debug tokens.
 */
internal fun installAppCheck() {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
}
