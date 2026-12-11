package com.benndzamin.gymapp.feature.member

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.repo.QrRepository
import com.benndzamin.gymapp.core.data.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface QrState {
    data object Loading : QrState
    data class Ready(val uid: String, val secret: ByteArray) : QrState
    data class Error(val message: String) : QrState
}

@HiltViewModel
class MemberViewModel @Inject constructor(
    private val members: MemberRepository,
    private val gym: GymRepository,
    private val qr: QrRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    val profile: StateFlow<UserProfile?> = members.myProfile()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val gymInfo: StateFlow<GymInfo?> = gym.gymInfo()
        .catch { emit(GymInfo()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val memberships: StateFlow<List<Membership>?> = members.myMemberships()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val checkIns: StateFlow<List<CheckIn>?> = members.myCheckIns()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _qr = MutableStateFlow<QrState>(QrState.Loading)
    val qrState: StateFlow<QrState> = _qr.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        loadSecret(forceNew = false)
    }

    /** Ključ je lokalno: QR se pokaže odmah i bez interneta. Server se pita samo prvi put na uređaju. */
    fun loadSecret(forceNew: Boolean) {
        viewModelScope.launch {
            val cached = if (forceNew) null else runCatching { qr.cachedSecret() }.getOrNull()
            if (cached != null) {
                _qr.value = QrState.Ready(qr.uid, cached)
                return@launch
            }
            _qr.value = QrState.Loading
            runCatching { qr.issueSecret() }
                .onSuccess { _qr.value = QrState.Ready(qr.uid, it) }
                .onFailure { _qr.value = QrState.Error(it.userMessage()) }
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }

    fun bootstrapAdmin(onRole: (Role) -> Unit) {
        viewModelScope.launch {
            runCatching { auth.bootstrapAdmin() }
                .onSuccess(onRole)
                .onFailure { _message.value = it.userMessage() }
        }
    }

    fun updateProfile(name: String, phone: String) {
        viewModelScope.launch {
            runCatching { members.updateMyProfile(name, phone) }
                .onSuccess { _message.value = "Podaci sačuvani." }
                .onFailure { _message.value = it.userMessage() }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
