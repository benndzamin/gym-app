package com.benndzamin.gymapp.core.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.benndzamin.gymapp.core.data.model.Role
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.sessionStore: DataStore<Preferences> by preferencesDataStore(name = "session")

/** Pamti zadnju ulogu, da se pri pokretanju odmah otvori pravi ekran, bez čekanja mreže. */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val roleKey = stringPreferencesKey("role")
    private val uidKey = stringPreferencesKey("uid")

    suspend fun cachedRole(uid: String): Role? {
        val prefs = context.sessionStore.data.first()
        return if (prefs[uidKey] == uid) Role.fromClaim(prefs[roleKey]) else null
    }

    suspend fun save(uid: String, role: Role) {
        context.sessionStore.edit {
            it[uidKey] = uid
            it[roleKey] = role.claim
        }
    }

    suspend fun clear() {
        context.sessionStore.edit { it.clear() }
    }
}
