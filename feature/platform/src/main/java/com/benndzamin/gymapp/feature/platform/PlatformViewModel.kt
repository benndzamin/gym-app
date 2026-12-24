package com.benndzamin.gymapp.feature.platform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.benndzamin.gymapp.core.data.model.AuditEntry
import com.benndzamin.gymapp.core.data.model.BlockedAccount
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.GymRequest
import com.benndzamin.gymapp.core.data.model.PackagePreset
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.repo.AuthRepository
import com.benndzamin.gymapp.core.data.repo.PlatformRepository
import com.benndzamin.gymapp.core.data.util.userMessage
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymSettings
import com.benndzamin.gymapp.core.domain.GymStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Poruka na dnu ekrana ili u otvorenom prozoru. */
data class Notice(val text: String, val isError: Boolean)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class PlatformViewModel @Inject constructor(
    private val platform: PlatformRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    val gyms: StateFlow<List<Gym>?> = platform.gyms().state()
    val requests: StateFlow<List<GymRequest>?> = platform.pendingRequests().state()
    val packages: StateFlow<Map<GymPackage, PackagePreset>?> = platform.packages().state()
    val blocked: StateFlow<List<BlockedAccount>?> = platform.blockedAccounts().state()
    val auditLog: StateFlow<List<AuditEntry>?> = platform.auditLog().state()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val people: StateFlow<List<Person>?> = _query.debounce(300).flatMapLatest { platform.people(it) }.state()

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val email: String get() = auth.currentUser?.email.orEmpty()

    private fun <T> Flow<T>.state(): StateFlow<T?> =
        catch { _notice.value = Notice(it.userMessage(), isError = true) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun action(success: String, onDone: () -> Unit = {}, block: suspend () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _notice.value = null
            runCatching { block() }
                .onSuccess {
                    onDone()
                    _notice.value = Notice(success, isError = false)
                }
                .onFailure { _notice.value = Notice(it.userMessage(), isError = true) }
            _busy.value = false
        }
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun clearNotice() {
        _notice.value = null
    }

    // ---- teretane ----

    fun approve(request: GymRequest, pkg: GymPackage, onDone: () -> Unit) =
        action("${request.gymName} je odobrena.", onDone) { platform.approve(request, pkg) }

    fun reject(request: GymRequest, reason: String, onDone: () -> Unit) =
        action("Prijava je odbijena.", onDone) { platform.reject(request, reason) }

    fun addGym(name: String, ownerName: String, ownerEmail: String, phone: String, pkg: GymPackage, onDone: () -> Unit) =
        action("Teretana $name je dodana.", onDone) { platform.addGym(name, ownerName, ownerEmail, phone, pkg) }

    fun setStatus(gym: Gym, status: GymStatus) =
        action(if (status == GymStatus.BLOCKED) "${gym.info.name} je blokirana." else "${gym.info.name} ponovo radi.") {
            platform.setStatus(gym, status)
        }

    fun setPackage(gym: Gym, pkg: GymPackage) =
        action("${gym.info.name} sada ima paket ${pkg.label}.") { platform.setPackage(gym, pkg) }

    fun saveSettings(gym: Gym, settings: GymSettings) = action("Opcije su sačuvane.") { platform.saveSettings(gym, settings) }

    fun deleteGym(gym: Gym, onDone: () -> Unit) =
        action("Teretana ${gym.info.name} je obrisana.", onDone) { platform.deleteGym(gym) }

    // ---- klijenti ----

    fun addPerson(name: String, email: String, phone: String, onDone: () -> Unit) =
        action("Račun je napravljen, a link za lozinku poslan.", onDone) { platform.addPerson(name, email, phone) }

    fun sendResetLink(person: Person) =
        action("Link za novu lozinku poslan na ${person.email}.") { platform.sendResetLink(person.email) }

    fun block(person: Person) = action("${person.name} više nema pristup.") { platform.block(person) }

    fun unblock(account: BlockedAccount) = action("${account.name} ponovo ima pristup.") { platform.unblock(account) }

    fun deletePerson(person: Person, onDone: () -> Unit) =
        action("Podaci klijenta ${person.name} su obrisani.", onDone) { platform.deletePerson(person) }

    // ---- paketi ----

    fun savePackage(preset: PackagePreset, onDone: () -> Unit) =
        action("Paket ${preset.pkg.label} je sačuvan.", onDone) { platform.savePackage(preset) }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onDone()
        }
    }
}
