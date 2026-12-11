package com.benndzamin.gymapp.feature.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.model.UserProfile
import com.benndzamin.gymapp.core.data.repo.AdminRepository
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.util.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class AdminViewModel @Inject constructor(
    private val admin: AdminRepository,
    private val members: MemberRepository,
    private val gym: GymRepository,
    checkIns: CheckInRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    val memberList: StateFlow<List<UserProfile>?> = members.usersWithRole(Role.MEMBER)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Radnici i administratori. */
    val staff: StateFlow<List<UserProfile>?> = combine(
        members.usersWithRole(Role.STAFF).catch { emit(emptyList()) },
        members.usersWithRole(Role.ADMIN).catch { emit(emptyList()) },
    ) { s, a -> a + s }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val plans: StateFlow<List<Plan>?> = gym.plans(includeInactive = true)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val gymInfo: StateFlow<GymInfo?> = gym.gymInfo()
        .catch { emit(GymInfo()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val present: StateFlow<List<CheckIn>?> = checkIns.presentNow()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ulazi zadnjih 30 dana (za pregled i statistiku). */
    val last30Days: StateFlow<List<CheckIn>?> = checkIns.since(CheckInRepository.startOfDay(29))
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val paymentsThisMonth: StateFlow<List<Membership>?> = admin.paymentsSince(
        LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    )
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _tempPassword = MutableStateFlow<Pair<String, String>?>(null)
    /** (uid, lozinka) zadnje postavljene privremene lozinke, da je admin vidi i kaže članu. */
    val tempPassword: StateFlow<Pair<String, String>?> = _tempPassword.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private fun action(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { block() }
                .onSuccess { if (success != null) _message.value = success }
                .onFailure { _message.value = it.userMessage() }
            _busy.value = false
        }
    }

    fun sendResetLink(member: UserProfile) =
        action("Link za novu lozinku poslan na ${member.email}.") { admin.sendResetLink(member.email) }

    fun setTempPassword(member: UserProfile) = action {
        _tempPassword.value = member.uid to admin.setTempPassword(member.uid)
    }

    fun addStaff(email: String) = action("$email je sada radnik.") { admin.setRole(email, Role.STAFF) }

    fun setRole(user: UserProfile, role: Role) =
        action("${user.name}: ${role.label.lowercase()}.") { admin.setRole(user.email, role) }

    fun savePlan(plan: Plan) = action("Članarina sačuvana.") { gym.savePlan(plan) }

    fun saveGymInfo(info: GymInfo) = action("Podaci o teretani sačuvani.") { gym.saveGymInfo(info) }

    fun clearMessage() {
        _message.value = null
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}
