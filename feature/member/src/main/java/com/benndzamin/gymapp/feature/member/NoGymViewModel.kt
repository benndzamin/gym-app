package com.benndzamin.gymapp.feature.member

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.Account
import com.benndzamin.gymapp.core.data.repo.AccountRepository
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.GymRequestRepository
import com.benndzamin.gymapp.core.data.repo.SessionStore
import com.benndzamin.gymapp.core.data.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RequestUi(val open: Boolean = false, val loading: Boolean = false, val error: String? = null)

/** Osoba bez teretane: čeka uplatu na recepciji ili prijavljuje svoju teretanu. */
@HiltViewModel
class NoGymViewModel @Inject constructor(
    accounts: AccountRepository,
    private val requests: GymRequestRepository,
    private val session: SessionStore,
    private val auth: AuthRepository,
) : ViewModel() {

    val account: StateFlow<Account?> = (auth.currentUser?.let { accounts.account(it.uid) } ?: emptyFlow())
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _request = MutableStateFlow(RequestUi())
    val request: StateFlow<RequestUi> = _request.asStateFlow()

    init {
        // Ko je pri registraciji odabrao "Imam teretanu", odmah dobije prijavu.
        viewModelScope.launch { if (session.wantsGym()) openRequest() }
    }

    fun openRequest() {
        _request.value = RequestUi(open = true)
    }

    fun closeRequest() {
        _request.value = RequestUi()
        viewModelScope.launch { session.setWantsGym(false) }
    }

    fun submit(gymName: String, city: String, address: String, phone: String, companyId: String) {
        if (gymName.isBlank() || city.isBlank() || phone.isBlank()) {
            _request.value = RequestUi(open = true, error = "Upiši naziv teretane, grad i telefon.")
            return
        }
        viewModelScope.launch {
            _request.value = RequestUi(open = true, loading = true)
            runCatching { requests.submit(gymName, city, address, phone, companyId) }
                .onSuccess { closeRequest() }
                .onFailure { _request.value = RequestUi(open = true, error = it.userMessage()) }
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}
