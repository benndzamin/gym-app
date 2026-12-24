package com.benndzamin.gymapp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.Account
import com.benndzamin.gymapp.core.data.repo.AccountRepository
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CachedSession
import com.benndzamin.gymapp.core.data.repo.SessionStore
import com.benndzamin.gymapp.core.domain.HomeScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

/** Gdje aplikacija treba biti. [id] je nov za svaku promjenu, pa ista ruta može doći dva puta. */
data class Destination(val id: String, val route: String, val gymName: String = "")

/**
 * Prati račun uživo i odlučuje koji se početni ekran otvara. Dok je [start] null, splash ostaje na ekranu.
 * Kad osoblje upiše prvu uplatu, ekran "Nisi član" se sam zamijeni teretanom.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RootViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val accounts: AccountRepository,
    private val session: SessionStore,
) : ViewModel() {

    private val _start = MutableStateFlow<String?>(null)
    val start: StateFlow<String?> = _start.asStateFlow()

    private val _destination = MutableStateFlow<Destination?>(null)
    val destination: StateFlow<Destination?> = _destination.asStateFlow()

    /** Šta je trenutno otvoreno, da se ekran ne resetuje kad se promijeni nešto nebitno (npr. napomena teretane). */
    private var opened: CachedSession? = null

    /** Uid čiji se račun prati. Prazno dok osoba nije prijavljena i dok e-mail nije potvrđen. */
    private val watched = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            val user = auth.currentUser
            // Zapamćen ekran postoji samo ako je osoba već ulazila, pa ga ima i član kojem je račun napravila teretana.
            val restored = user?.let { session.restore(it.uid) }
            when {
                user == null -> _start.value = Routes.LOGIN
                !user.isEmailVerified && restored == null -> _start.value = Routes.VERIFY
                else -> {
                    // Zadnji ekran je zapamćen, pa se otvara odmah i bez interneta.
                    opened = restored
                    _start.value = opened?.let { Routes.home(it.screen) } ?: Routes.LOADING
                    watched.value = user.uid
                }
            }
        }
        viewModelScope.launch {
            watched.flatMapLatest { uid -> if (uid == null) emptyFlow() else watch(uid) }.collect { (uid, account) -> open(uid, account) }
        }
    }

    private fun watch(uid: String): Flow<Pair<String, Account>> =
        accounts.account(uid)
            .distinctUntilChanged { a, b -> a.screen == b.screen && a.gym?.id == b.gym?.id && a.person.staffGymId == b.person.staffGymId }
            .map { uid to it }
            .retryWhen { _, attempt ->
                delay((attempt + 1).coerceAtMost(6) * 5_000)
                true
            }

    private suspend fun open(uid: String, account: Account) {
        // Pri odjavi baza zabrani čitanje prije nego što se praćenje ugasi.
        if (auth.currentUser?.uid != uid) return
        // Član bez potvrđenog e-maila je dobio posao u teretani, a osoblje mora potvrditi e-mail.
        if (account.person.staffGymId != null && !account.state.isPlatformAdmin && auth.currentUser?.isEmailVerified == false && !auth.canEnter()) {
            session.clear()
            opened = null
            watched.value = null
            _destination.value = Destination(UUID.randomUUID().toString(), Routes.VERIFY)
            return
        }
        val next = CachedSession(account.screen, account.gym?.id)
        val previous = opened
        if (next == previous) return
        session.save(uid, next)
        opened = next
        val joined = next.screen == HomeScreen.MEMBER && previous?.screen in WITHOUT_GYM
        val route = if (joined) Routes.JOINED else Routes.home(next.screen)
        // NO_GYM, čekanje i odbijena prijava su isti ekran, koji se sam osvježi.
        if (previous != null && route == Routes.home(previous.screen) && next.gymId == previous.gymId) return
        _destination.value = Destination(UUID.randomUUID().toString(), route, account.gym?.info?.name.orEmpty())
    }

    /** Nakon prijave ili potvrde e-maila. */
    fun onSignedIn() {
        opened = null
        watched.value = auth.currentUser?.uid
    }

    fun onSignedOut() {
        opened = null
        watched.value = null
        _destination.value = null
    }

    private companion object {
        val WITHOUT_GYM = setOf(HomeScreen.NO_GYM, HomeScreen.REQUEST_PENDING, HomeScreen.REQUEST_REJECTED)
    }
}

object Routes {
    const val LOADING = "loading"
    const val LOGIN = "login"
    const val REGISTER_CHOICE = "register_choice"
    const val REGISTER_MEMBER = "register_member"
    const val REGISTER_OWNER = "register_owner"
    const val VERIFY = "verify"
    const val FORGOT = "forgot"
    const val CHANGE_PASSWORD = "change_password"
    const val NO_GYM = "no_gym"
    const val JOINED = "joined"
    const val MEMBER = "member"
    const val STAFF = "staff"
    const val ADMIN = "admin"
    const val RECEPTION = "reception"
    const val PLATFORM = "platform"
    const val GYM_BLOCKED = "gym_blocked"
    const val ACCOUNT_BLOCKED = "account_blocked"

    fun home(screen: HomeScreen) = when (screen) {
        HomeScreen.PLATFORM_ADMIN -> PLATFORM
        HomeScreen.OWNER -> ADMIN
        HomeScreen.WORKER -> STAFF
        HomeScreen.MEMBER -> MEMBER
        HomeScreen.GYM_BLOCKED -> GYM_BLOCKED
        HomeScreen.ACCOUNT_BLOCKED -> ACCOUNT_BLOCKED
        HomeScreen.NO_GYM, HomeScreen.REQUEST_PENDING, HomeScreen.REQUEST_REJECTED -> NO_GYM
    }
}
