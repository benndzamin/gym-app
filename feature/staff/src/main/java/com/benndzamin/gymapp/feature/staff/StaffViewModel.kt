package com.benndzamin.gymapp.feature.staff

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInResult
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.util.isNetworkError
import com.benndzamin.gymapp.core.data.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Šta radnik vidi nakon skena. */
sealed interface ScanUi {
    data object Idle : ScanUi
    data object Checking : ScanUi
    data class Done(val result: CheckInResult) : ScanUi
}

data class ExtendUi(val loading: Boolean = false, val error: String? = null, val newEnd: Long? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StaffViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val checkIns: CheckInRepository,
    private val members: MemberRepository,
    private val gym: GymRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    /** Svake minute ponovo pitaj bazu, da članovi stariji od 90 min ispadnu s liste. */
    private val minuteTicker: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }

    val present: StateFlow<List<CheckIn>?> = minuteTicker
        .flatMapLatest { checkIns.presentNow().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val today: StateFlow<List<CheckIn>?> = checkIns.today()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val query = MutableStateFlow("")
    val searchQuery: StateFlow<String> = query.asStateFlow()

    val memberList: StateFlow<List<UserProfile>?> = members.usersWithRole(Role.MEMBER)
        .catch { emit(emptyList()) }
        .combine(query) { list, q ->
            val needle = q.trim().lowercase()
            if (needle.isEmpty()) list
            else list.filter {
                it.name.lowercase().contains(needle) || it.email.lowercase().contains(needle) ||
                    it.phone.contains(needle) || it.memberNo?.toString()?.contains(needle) == true
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val plans: StateFlow<List<Plan>> = gym.plans()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val staffName: StateFlow<String> = flow {
        emit(auth.currentUser?.displayName.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private val _scan = MutableStateFlow<ScanUi>(ScanUi.Idle)
    val scan: StateFlow<ScanUi> = _scan.asStateFlow()

    private val selectedUid = MutableStateFlow<String?>(null)
    val selected: StateFlow<UserProfile?> = selectedUid
        .flatMapLatest<String?, UserProfile?> { uid -> if (uid == null) flowOf(null) else members.profile(uid).catch { } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val selectedPayments: StateFlow<List<Membership>> = selectedUid
        .flatMapLatest<String?, List<Membership>> { uid -> if (uid == null) flowOf(emptyList()) else members.memberships(uid).catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _extend = MutableStateFlow(ExtendUi())
    val extend: StateFlow<ExtendUi> = _extend.asStateFlow()

    private var lastRaw: String? = null
    private var lastRawAt = 0L

    fun setQuery(q: String) {
        query.value = q
    }

    /** Pozvano kad kamera prepozna QR. Isti kod se ignoriše 5 s (kamera ga vidi više puta). */
    fun onScanned(raw: String) {
        val now = System.currentTimeMillis()
        if (_scan.value != ScanUi.Idle) return
        if (raw == lastRaw && now - lastRawAt < 5_000) return
        lastRaw = raw
        lastRawAt = now
        submit(payload = raw, uid = null)
    }

    /** Ručni ulaz: radnik je odabrao člana s liste (npr. član nema telefon). */
    fun manualCheckIn(uid: String) = submit(payload = null, uid = uid)

    private fun submit(payload: String?, uid: String?) {
        val requestId = UUID.randomUUID().toString().replace("-", "")
        val scannedAt = System.currentTimeMillis()
        _scan.value = ScanUi.Checking
        viewModelScope.launch {
            runCatching { checkIns.checkIn(payload, uid, requestId, scannedAt) }
                .onSuccess { _scan.value = ScanUi.Done(it) }
                .onFailure { e ->
                    if (e.isNetworkError()) {
                        PendingCheckInWorker.enqueue(context, payload, uid, requestId, scannedAt)
                        _scan.value = ScanUi.Done(
                            CheckInResult(
                                status = CheckInStatus.PENDING,
                                reason = "Nema interneta. Sken je sačuvan i provjerit će se čim se mreža vrati. Ti odlučuješ da li puštaš.",
                                member = null,
                                previousAt = null,
                                at = scannedAt,
                            ),
                        )
                    } else {
                        _scan.value = ScanUi.Done(
                            CheckInResult(CheckInStatus.DENIED, e.userMessage(), null, null, scannedAt),
                        )
                    }
                }
        }
    }

    fun resetScan() {
        _scan.value = ScanUi.Idle
    }

    fun select(uid: String?) {
        selectedUid.value = uid
        _extend.value = ExtendUi()
    }

    fun extendMembership(uid: String, planId: String, method: String) {
        viewModelScope.launch {
            _extend.value = ExtendUi(loading = true)
            runCatching { members.extendMembership(uid, planId, method) }
                .onSuccess { _extend.value = ExtendUi(newEnd = it) }
                .onFailure { _extend.value = ExtendUi(error = it.userMessage()) }
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}
