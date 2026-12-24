package com.benndzamin.gymapp.feature.platform

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.ConfirmDialog
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.SwitchRow
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.domain.StaffRole
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Profil bilo koje osobe: vlasnika, radnika ili člana. Isti je odakle god da se otvori. */
@Composable
internal fun ProfileScreen(vm: PlatformViewModel, modifier: Modifier) {
    BackHandler(onBack = vm::closePerson)
    val profile by vm.profile.collectAsStateWithLifecycle()
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    val current = profile
    if (current == null) {
        Column(modifier.fillMaxSize().padding(platformPadding)) {
            BackHeader("Profil", "", vm::closePerson)
            LoadingBox()
        }
        return
    }
    val person = current.person
    val block = blocked?.firstOrNull { it.uid == person.uid }
    val workGym = gyms?.firstOrNull { it.id == person.staffGymId }
    val homeGym = gyms?.firstOrNull { it.id == person.homeGymId }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(platformPadding)) {
        BackHeader(person.name, listOfNotNull(workGym, homeGym).distinct().joinToString(", ") { it.info.name }.ifBlank { "Bez teretane" }, vm::closePerson) {
            when {
                block != null -> StatusPill("Blokiran", Tone.Error)
                current.staff?.role == StaffRole.OWNER -> StatusPill("Vlasnik", Tone.Ok)
                current.staff != null -> StatusPill("Radnik", Tone.Neutral)
                current.member != null -> StatusPill("Član", Tone.Neutral)
            }
        }
        InfoRow("E-mail", person.email)
        InfoRow("Telefon", person.phone.ifBlank { "Nije upisan" })
        person.createdAt?.let { InfoRow("Račun napravljen", Fmt.date(it)) }
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Uredi ime i telefon", onClick = { editing = true }, enabled = !busy, icon = GymIcons.Edit)

        if (current.staff != null && workGym != null) WorkSection(vm, workGym, current.staff, busy)
        if (current.member != null && homeGym != null) MembershipSection(vm, homeGym, current.member, busy)
        AccountSection(vm, person, blocked = block != null, busy = busy) { block?.let(vm::unblock) }
    }
    if (editing) EditSheet(vm, person, busy, onClose = { editing = false })
}

@Composable
private fun EditSheet(vm: PlatformViewModel, person: Person, busy: Boolean, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(person.name) }
    var phone by rememberSaveable { mutableStateOf(person.phone) }
    PlatformSheet(vm, "Uredi podatke", onClose) {
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        Spacer(Modifier.height(8.dp))
        Text(
            "E-mail za prijavu može promijeniti samo server, pa se ovdje ne mijenja.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        GymButton("Sačuvaj", onClick = { vm.updatePerson(person, name, phone, onClose) }, enabled = name.trim().length in 3..80, loading = busy)
    }
}

@Composable
private fun WorkSection(vm: PlatformViewModel, gym: Gym, staff: StaffMember, busy: Boolean) {
    var changingOwner by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var confirmOwner by rememberSaveable { mutableStateOf(false) }
    val owner = staff.role == StaffRole.OWNER

    SectionLabel(if (owner) "Vlasnik teretane ${gym.info.name}" else "Radi u teretani ${gym.info.name}")
    if (owner) {
        GymOutlinedButton("Postavi drugog vlasnika", onClick = { changingOwner = true }, enabled = !busy, icon = GymIcons.Badge)
    } else {
        SwitchRow("Dodaje članove i upisuje uplate", staff.canTakePayments, { vm.setPermissions(gym, staff, it, staff.canEnterManually) })
        SwitchRow("Upisuje ulaz bez koda", staff.canEnterManually, { vm.setPermissions(gym, staff, staff.canTakePayments, it) })
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Postavi za vlasnika", onClick = { confirmOwner = true }, enabled = !busy, icon = GymIcons.Badge)
    }
    Spacer(Modifier.height(8.dp))
    GymOutlinedButton(if (owner) "Ukloni kao vlasnika" else "Ukloni iz osoblja", onClick = { confirmRemove = true }, enabled = !busy, icon = GymIcons.Close)

    if (changingOwner) OwnerSheet(vm, gym, onClose = { changingOwner = false })
    if (confirmRemove) {
        ConfirmDialog(
            title = "Ukloniti ${staff.name}?",
            text = "Odmah gubi pristup teretani ${gym.info.name}. Račun ostaje, a uplate i ulazi koje je upisao ne brišu se." +
                if (owner) " Teretana ostaje bez vlasnika dok ne dodaš novog." else "",
            action = "Ukloni",
            onConfirm = { if (owner) vm.removeOwner(gym) {} else vm.removeWorker(gym, staff) {} },
            onDismiss = { confirmRemove = false },
        )
    }
    if (confirmOwner) {
        ConfirmDialog(
            title = "Postaviti ${staff.name} za vlasnika?",
            text = if (gym.ownerUid.isBlank()) "Dobija sva prava vlasnika." else "Dobija sva prava vlasnika, a ${gym.ownerName} odmah gubi pristup.",
            action = "Postavi",
            onConfirm = { vm.setOwner(gym, staff.name, staff.email) {} },
            onDismiss = { confirmOwner = false },
        )
    }
}

@Composable
private fun MembershipSection(vm: PlatformViewModel, gym: Gym, member: Member, busy: Boolean) {
    var paying by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    SectionLabel("Član teretane ${gym.info.name}")
    member.memberNo?.let { InfoRow("Članski broj", it.toString()) }
    InfoRow("Članarina", member.planName ?: "Nema")
    member.activeUntil?.let { InfoRow(if (member.isActive()) "Važi do" else "Istekla", Fmt.date(it)) }
    Spacer(Modifier.height(8.dp))
    GymButton("Produži članarinu", onClick = { paying = true }, enabled = !busy)
    Spacer(Modifier.height(8.dp))
    GymOutlinedButton("Ispravi datum isteka", onClick = { pickingDate = true }, enabled = !busy, icon = GymIcons.Today)
    Spacer(Modifier.height(8.dp))
    GymOutlinedButton("Ukloni iz teretane", onClick = { confirmRemove = true }, enabled = !busy, icon = GymIcons.Close)

    if (paying) {
        PlatformSheet(vm, "Produži članarinu", onClose = { paying = false }) {
            PaymentForm(vm, gym, busy, "Produži", ready = true) { plan, method -> vm.extend(gym, member, plan, method) { paying = false } }
        }
    }
    if (pickingDate) {
        ExpiryDialog(member.activeUntil ?: System.currentTimeMillis(), onDismiss = { pickingDate = false }) {
            pickingDate = false
            vm.setActiveUntil(gym, member, it)
        }
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Ukloniti člana ${member.name}?",
            text = "Gubi članarinu i više ne vidi teretanu ${gym.info.name}. Račun ostaje, a uplate i ulazi ostaju u evidenciji.",
            action = "Ukloni",
            onConfirm = { vm.removeMember(gym, member) {} },
            onDismiss = { confirmRemove = false },
        )
    }
}

/** Članarina važi do kraja izabranog dana. Birač radi s UTC datumom, pa se dan prevodi u lokalno vrijeme. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpiryDialog(current: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(current).atZone(zone).toLocalDate()
    val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            GymTextButton("Sačuvaj datum", onClick = {
                state.selectedDateMillis?.let {
                    val picked: LocalDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    onPick(picked.atTime(LocalTime.of(23, 59, 59)).atZone(zone).toInstant().toEpochMilli())
                }
            })
        },
        dismissButton = { GymTextButton("Odustani", onDismiss) },
    ) { DatePicker(state) }
}

@Composable
private fun AccountSection(vm: PlatformViewModel, person: Person, blocked: Boolean, busy: Boolean, onUnblock: () -> Unit) {
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    SectionLabel("Račun")
    if (blocked) {
        MessageBanner("Ova osoba trenutno nema pristup aplikaciji.", Tone.Warning)
        Spacer(Modifier.height(8.dp))
        GymButton("Vrati pristup", onClick = onUnblock, loading = busy)
    } else {
        GymOutlinedButton("Pošalji link za novu lozinku", onClick = { vm.sendResetLink(person.email) }, enabled = !busy, icon = GymIcons.Mail)
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Blokiraj račun", onClick = { confirmBlock = true }, enabled = !busy, icon = GymIcons.Lock)
    }
    Spacer(Modifier.height(8.dp))
    GymOutlinedButton("Obriši račun", onClick = { confirmDelete = true }, enabled = !busy, icon = GymIcons.Close)
    if (confirmBlock) {
        ConfirmDialog(
            title = "Blokirati ${person.name}?",
            text = "Više ne može koristiti aplikaciju dok ne vratiš pristup. Podaci ostaju sačuvani.",
            action = "Blokiraj",
            onConfirm = { vm.block(person) },
            onDismiss = { confirmBlock = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Obrisati račun ${person.name}?",
            text = "Brišu se podaci i članstvo, i to se ne može vratiti. Uplate i ulazi ostaju u evidenciji teretane.",
            action = "Obriši",
            onConfirm = { vm.deletePerson(person) },
            onDismiss = { confirmDelete = false },
        )
    }
}
