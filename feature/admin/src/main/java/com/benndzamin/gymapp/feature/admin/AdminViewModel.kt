package com.benndzamin.gymapp.feature.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Membership
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.data.repo.GymRepository
import com.benndzamin.gymapp.core.data.repo.MemberRepository
import com.benndzamin.gymapp.core.data.repo.StaffRepository
import com.benndzamin.gymapp.core.data.util.userMessage
import com.benndzamin.gymapp.core.domain.GymPackage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AdminViewModel @Inject constructor(
    private val workers: StaffRepository,
    private val members: MemberRepository,
    private val gym: GymRepository,
    checkIns: CheckInRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    val memberList: StateFlow<List<Member>?> = members.members()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Vlasnik i radnici. */
    val staff: StateFlow<List<StaffMember>?> = workers.staff()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentGym: StateFlow<Gym?> = gym.gym()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val plans: StateFlow<List<Plan>?> = gym.plans(includeInactive = true)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val present: StateFlow<List<CheckIn>?> = checkIns.presentNow()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Ulazi zadnjih 30 dana (za pregled i statistiku). */
    val last30Days: StateFlow<List<CheckIn>?> = checkIns.since(CheckInRepository.startOfDay(29))
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val paymentsThisMonth: StateFlow<List<Membership>?> = members.paymentsSince(
        LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    )
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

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

    fun sendResetLink(member: Member) =
        action("Link za novu lozinku poslan na ${member.email}.") { members.sendResetLink(member.email) }

    fun addWorker(name: String, email: String, payments: Boolean, manualEntry: Boolean, onDone: () -> Unit) =
        action("Račun radnika je dodan. Novi radnik dobije e-mail da postavi lozinku.") {
            workers.addWorker(name, email, payments, manualEntry)
            onDone()
        }

    fun setPermissions(worker: StaffMember, payments: Boolean, manualEntry: Boolean) =
        action { workers.setPermissions(worker.uid, payments, manualEntry) }

    fun removeWorker(worker: StaffMember) = action("${worker.name} više nema pristup.") { workers.removeWorker(worker.uid) }

    fun removeMember(member: Member) = action("${member.name} više nije član.") { members.removeMember(member.uid) }

    fun requestPackage(pkg: GymPackage) = action("Zahtjev za paket ${pkg.label} je poslan.") { gym.requestPackage(pkg) }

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
