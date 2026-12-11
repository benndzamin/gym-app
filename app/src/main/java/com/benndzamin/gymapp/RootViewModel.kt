package com.benndzamin.gymapp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Odlučuje koji ekran se otvara pri pokretanju. Dok je null, splash ostaje na ekranu. */
@HiltViewModel
class RootViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val members: MemberRepository,
) : ViewModel() {

    private val _start = MutableStateFlow<String?>(null)
    val start: StateFlow<String?> = _start.asStateFlow()

    init {
        viewModelScope.launch { _start.value = decide() }
    }

    private suspend fun decide(): String {
        val user = auth.currentUser ?: return Routes.LOGIN
        if (!user.isEmailVerified) return Routes.VERIFY
        // Zadnja uloga je zapamćena: ekran se otvara odmah, bez čekanja mreže.
        val role = auth.cachedRole()
            ?: runCatching { auth.resolveRole() }.getOrNull()
            ?: return Routes.LOGIN
        val mustChange = withTimeoutOrNull(1_500) {
            runCatching { members.myProfile().first().mustChangePassword }.getOrNull()
        } ?: false
        return if (mustChange) Routes.FORCE_PASSWORD else Routes.home(role)
    }

    /** Osvježi ulogu sa servera u pozadini (npr. admin je promijenio ulogu). */
    fun refreshRole(onChanged: (Role) -> Unit) {
        viewModelScope.launch {
            val cached = auth.cachedRole()
            val fresh = runCatching { auth.resolveRole() }.getOrNull() ?: return@launch
            if (cached != null && fresh != cached) onChanged(fresh)
        }
    }

    suspend fun currentRole(): Role =
        auth.cachedRole() ?: runCatching { auth.resolveRole() }.getOrDefault(Role.MEMBER)

    suspend fun mustChangePassword(): Boolean =
        withTimeoutOrNull(3_000) { runCatching { members.myProfile().first().mustChangePassword }.getOrNull() } ?: false
}

object Routes {
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val VERIFY = "verify"
    const val FORGOT = "forgot"
    const val CHANGE_PASSWORD = "change_password"
    const val FORCE_PASSWORD = "force_password"
    const val MEMBER = "member"
    const val STAFF = "staff"
    const val ADMIN = "admin"
    const val RECEPTION = "reception"

    fun home(role: Role) = when (role) {
        Role.ADMIN -> ADMIN
        Role.STAFF -> STAFF
        Role.MEMBER -> MEMBER
    }
}
