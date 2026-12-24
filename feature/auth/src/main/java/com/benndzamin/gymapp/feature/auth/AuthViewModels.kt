package com.benndzamin.gymapp.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FormState(
    val loading: Boolean = false,
    val error: String? = null,
    val info: String? = null,
)

/** Šta se desilo nakon prijave: ide se na verifikaciju e-maila ili na početni ekran. */
sealed interface AuthResult {
    data object NeedsVerification : AuthResult
    data object SignedIn : AuthResult
}

internal fun validEmail(email: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())
internal fun validPassword(password: String) = password.length >= 8 && password.any { it.isDigit() }

@HiltViewModel
class LoginViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = _state.asStateFlow()

    fun signIn(email: String, password: String, onResult: (AuthResult) -> Unit) {
        if (!validEmail(email) || password.isEmpty()) {
            _state.value = FormState(error = "Upiši e-mail i lozinku.")
            return
        }
        viewModelScope.launch {
            _state.value = FormState(loading = true)
            runCatching {
                auth.signIn(email, password)
                if (!auth.reloadVerified()) {
                    AuthResult.NeedsVerification
                } else {
                    auth.ensureProfile()
                    AuthResult.SignedIn
                }
            }.onSuccess {
                _state.value = FormState()
                onResult(it)
            }.onFailure { e -> _state.value = FormState(error = e.userMessage()) }
        }
    }
}

@HiltViewModel
class RegisterViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = _state.asStateFlow()

    fun register(name: String, email: String, phone: String, password: String, accepted: Boolean, ownsGym: Boolean, onDone: () -> Unit) {
        val error = when {
            name.trim().length < 3 -> "Upiši ime i prezime."
            !validEmail(email) -> "E-mail nije ispravan."
            !validPassword(password) -> "Lozinka: najmanje 8 znakova i barem jedan broj."
            !accepted -> "Potrebno je prihvatiti pravila."
            else -> null
        }
        if (error != null) {
            _state.value = FormState(error = error)
            return
        }
        viewModelScope.launch {
            _state.value = FormState(loading = true)
            runCatching { auth.register(name, email, phone, password, ownsGym) }
                .onSuccess {
                    _state.value = FormState()
                    onDone()
                }
                .onFailure { e -> _state.value = FormState(error = e.userMessage()) }
        }
    }
}

@HiltViewModel
class VerifyEmailViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = _state.asStateFlow()

    val email: String get() = auth.currentUser?.email.orEmpty()

    fun check(onVerified: () -> Unit) {
        viewModelScope.launch {
            _state.value = FormState(loading = true)
            runCatching { auth.reloadVerified().also { if (it) auth.ensureProfile() } }
                .onSuccess { verified ->
                    if (verified) {
                        _state.value = FormState()
                        onVerified()
                    } else {
                        _state.value = FormState(error = "E-mail još nije potvrđen. Otvori link iz e-maila pa pokušaj ponovo.")
                    }
                }
                .onFailure { e -> _state.value = FormState(error = e.userMessage()) }
        }
    }

    fun resend() {
        viewModelScope.launch {
            runCatching { auth.resendVerification() }
                .onSuccess { _state.update { FormState(info = "Poslali smo novi link na $email.") } }
                .onFailure { e -> _state.update { FormState(error = e.userMessage()) } }
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}

@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = _state.asStateFlow()

    private val _sentTo = MutableStateFlow<String?>(null)
    val sentTo: StateFlow<String?> = _sentTo.asStateFlow()

    fun send(email: String) {
        if (!validEmail(email)) {
            _state.value = FormState(error = "E-mail nije ispravan.")
            return
        }
        viewModelScope.launch {
            _state.value = FormState(loading = true)
            // Uvijek prikaži isti odgovor, da se ne otkriva koji e-mail ima račun.
            runCatching { auth.sendPasswordReset(email) }
            _state.value = FormState()
            _sentTo.value = email.trim()
        }
    }
}

@HiltViewModel
class ChangePasswordViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(FormState())
    val state: StateFlow<FormState> = _state.asStateFlow()

    fun change(current: String, new: String, repeat: String, onDone: () -> Unit) {
        val error = when {
            current.isEmpty() -> "Upiši trenutnu lozinku."
            !validPassword(new) -> "Nova lozinka: najmanje 8 znakova i barem jedan broj."
            new != repeat -> "Lozinke se ne poklapaju."
            else -> null
        }
        if (error != null) {
            _state.value = FormState(error = error)
            return
        }
        viewModelScope.launch {
            _state.value = FormState(loading = true)
            runCatching { auth.changePassword(current, new) }
                .onSuccess {
                    _state.value = FormState()
                    onDone()
                }
                .onFailure { e -> _state.value = FormState(error = e.userMessage()) }
        }
    }
}
