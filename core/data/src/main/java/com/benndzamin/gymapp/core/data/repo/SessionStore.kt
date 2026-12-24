package com.benndzamin.gymapp.core.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.benndzamin.gymapp.core.domain.HomeScreen
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

private val Context.sessionStore: DataStore<Preferences> by preferencesDataStore(name = "session")

/** Zadnji početni ekran i teretana, da se pri pokretanju odmah otvori pravi ekran, bez čekanja mreže. */
data class CachedSession(val screen: HomeScreen, val gymId: String?)

@Singleton
class SessionStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val uidKey = stringPreferencesKey("uid")
    private val screenKey = stringPreferencesKey("screen")
    private val gymKey = stringPreferencesKey("gymId")
    private val wantsGymKey = booleanPreferencesKey("wantsGym")

    /** Teretana u kojoj prijavljena osoba trenutno radi ili trenira. Postavlja se prije otvaranja ekrana. */
    @Volatile
    private var currentGymId: String? = null

    val gymId: String get() = currentGymId ?: error("Teretana nije učitana.")

    suspend fun restore(uid: String): CachedSession? {
        val prefs = context.sessionStore.data.first()
        if (prefs[uidKey] != uid) return null
        val screen = HomeScreen.entries.firstOrNull { it.name == prefs[screenKey] } ?: return null
        currentGymId = prefs[gymKey]
        return CachedSession(screen, prefs[gymKey])
    }

    suspend fun save(uid: String, session: CachedSession) {
        currentGymId = session.gymId
        context.sessionStore.edit {
            it[uidKey] = uid
            it[screenKey] = session.screen.name
            if (session.gymId == null) it.remove(gymKey) else it[gymKey] = session.gymId
        }
    }

    /** Osoba je pri registraciji odabrala "Imam teretanu", pa joj se nakon potvrde e-maila otvara prijava. */
    suspend fun wantsGym(): Boolean = context.sessionStore.data.first()[wantsGymKey] == true

    suspend fun setWantsGym(value: Boolean) {
        context.sessionStore.edit { it[wantsGymKey] = value }
    }

    suspend fun clear() {
        currentGymId = null
        context.sessionStore.edit { it.clear() }
    }
}
