package com.benndzamin.gymapp.feature.staff

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInResult
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.data.repo.AccountCreator
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.repo.NewLogin
import com.benndzamin.gymapp.core.data.repo.SessionStore
import com.benndzamin.gymapp.core.data.repo.StaffRepository
import com.benndzamin.gymapp.core.data.util.isNetworkError
import com.benndzamin.gymapp.core.data.util.userMessage
import com.benndzamin.gymapp.core.domain.EntryCode
import com.benndzamin.gymapp.core.domain.matchesSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Šta radnik vidi nakon skena. */
sealed interface ScanUi {
    data object Idle : ScanUi
    data object Checking : ScanUi
    data class Done(val result: CheckInResult) : ScanUi
}

data class ExtendUi(val loading: Boolean = false, val error: String? = null, val newEnd: Long? = null)

data class NewMemberUi(
    val open: Boolean = false,
    val loading: Boolean = false,
    val person: Person? = null,
    /** Forma za člana koji nema račun. */
    val writing: Boolean = false,
    /** Osoba još nema račun. Napravi se tek uz uplatu, da ne ostane račun bez članstva. */
    val withoutAccount: Boolean = false,
    /** Podaci za prijavu novog računa, da ih osoblje preda članu. */
    val login: NewLogin? = null,
    val paidUntil: Long? = null,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StaffViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val checkIns: CheckInRepository,
    private val members: MemberRepository,
    private val gym: GymRepository,
    private val staff: StaffRepository,
    private val session: SessionStore,
    private val auth: AuthRepository,
    private val accounts: AccountCreator,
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

    val memberList: StateFlow<List<Member>?> = members.members()
        .catch { emit(emptyList()) }
        .combine(query) { list, q ->
            list.filter { matchesSearch(q, it.name, it.email, it.phone, it.memberNo?.toString()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val plans: StateFlow<List<Plan>> = gym.plans()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Prava prijavljenog radnika i opcije teretane. Dok se ne učitaju, dugmad ostaju skrivena. */
    val me: StateFlow<StaffMember?> = staff.me()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentGym: StateFlow<Gym?> = gym.gym()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _scan = MutableStateFlow<ScanUi>(ScanUi.Idle)
    val scan: StateFlow<ScanUi> = _scan.asStateFlow()

    private val selectedUid = MutableStateFlow<String?>(null)
    val selected: StateFlow<Member?> = selectedUid
        .flatMapLatest<String?, Member?> { uid -> if (uid == null) flowOf(null) else members.member(uid).catch { } }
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
        if (_scan.value != ScanUi.Idle || isRepeated(raw)) return
        submit(payload = raw, uid = null)
    }

    private fun isRepeated(raw: String): Boolean {
        val now = System.currentTimeMillis()
        if (raw == lastRaw && now - lastRawAt < 5_000) return true
        lastRaw = raw
        lastRawAt = now
        return false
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
                        PendingCheckInWorker.enqueue(context, session.gymId, payload, uid, requestId, scannedAt)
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
                            CheckInResult(CheckInStatus.DENIED, e.userMessage(), member = null, previousAt = null, at = scannedAt),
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
            runCatching { members.recordPayment(uid, planId, method) }
                .onSuccess { _extend.value = ExtendUi(newEnd = it) }
                .onFailure { _extend.value = ExtendUi(error = it.userMessage()) }
        }
    }

    // ---- dodavanje člana ----

    private val _newMember = MutableStateFlow(NewMemberUi())
    val newMember: StateFlow<NewMemberUi> = _newMember.asStateFlow()

    fun startNewMember() {
        _newMember.value = NewMemberUi(open = true)
    }

    fun closeNewMember() {
        _newMember.value = NewMemberUi()
    }

    fun findByEmail(email: String) = find { members.findPerson(email) }

    /** Lični kod iz aplikacije. Za dodavanje je dovoljan uid, a kod za ulaz se provjerava tek na ulazu. */
    fun findByCode(raw: String) {
        if (_newMember.value.loading || _newMember.value.person != null || isRepeated(raw)) return
        when (val code = EntryCode.parse(raw)) {
            is EntryCode.ByUid -> findByUid(code.uid)
            else -> _newMember.value = NewMemberUi(open = true, error = "Ovo nije lični kod iz ove aplikacije.")
        }
    }

    fun findByUid(uid: String) = find { members.person(uid) }

    fun writeNewMember() {
        _newMember.value = NewMemberUi(open = true, writing = true)
    }

    /** Član bez računa. Ako račun s tim e-mailom ipak postoji, nastavlja se s njim. */
    fun submitNewMember(name: String, email: String, phone: String) {
        viewModelScope.launch {
            _newMember.value = _newMember.value.copy(loading = true, error = null)
            runCatching { accounts.existing(email) }
                .onSuccess { uid ->
                    if (uid != null) {
                        findByUid(uid)
                    } else {
                        val person = Person("", name.trim(), email.trim().lowercase(), phone.trim(), null, null, null)
                        _newMember.value = NewMemberUi(open = true, person = person, withoutAccount = true)
                    }
                }
                .onFailure { _newMember.value = _newMember.value.copy(loading = false, error = it.userMessage()) }
        }
    }

    private fun find(load: suspend () -> Person) {
        viewModelScope.launch {
            _newMember.value = NewMemberUi(open = true, loading = true)
            runCatching {
                val person = load()
                person to members.isMember(person.uid)
            }.onSuccess { (person, isMember) ->
                if (isMember) {
                    closeNewMember()
                    select(person.uid)
                } else {
                    _newMember.value = NewMemberUi(open = true, person = person)
                }
            }.onFailure { _newMember.value = NewMemberUi(open = true, error = it.userMessage()) }
        }
    }

    /** Prva uplata: osoba postaje član i teretana joj se sama pojavi u aplikaciji. */
    fun recordFirstPayment(planId: String, method: String) {
        val person = _newMember.value.person ?: return
        if (_newMember.value.loading) return
        viewModelScope.launch {
            _newMember.update { it.copy(loading = true, error = null) }
            runCatching {
                if (_newMember.value.withoutAccount) {
                    val login = accounts.createMember(person.name, person.email, person.phone, session.gymId)
                    // Zapamti odmah: ako uplata ne uspije, ponovni pokušaj ne smije praviti drugi račun.
                    _newMember.update { it.copy(person = person.copy(uid = login.uid), login = login, withoutAccount = false) }
                }
                members.recordPayment(_newMember.value.person?.uid ?: person.uid, planId, method)
            }
                .onSuccess { until -> _newMember.update { it.copy(loading = false, paidUntil = until) } }
                .onFailure { e -> _newMember.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}
