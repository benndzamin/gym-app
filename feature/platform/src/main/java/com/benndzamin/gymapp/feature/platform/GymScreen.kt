package com.benndzamin.gymapp.feature.platform

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.Gym
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.ConfirmDialog
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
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
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.StaffRole
import com.benndzamin.gymapp.feature.staff.PlanPicker

private enum class GymSection(val label: String) { STAFF("Osoblje"), MEMBERS("Članovi"), SETTINGS("Postavke") }

private enum class Adding { OWNER, WORKER, MEMBER }

private const val EXISTING_ACCOUNT = "Ako račun s tim e-mailom već postoji, koristi se on. Inače se napravi novi i osoba dobije link da postavi lozinku."

/** Jedna teretana: njen vlasnik, radnici, članovi i postavke. */
@Composable
internal fun GymScreen(vm: PlatformViewModel, gym: Gym, modifier: Modifier) {
    val staff by vm.gymStaff.collectAsStateWithLifecycle()
    val members by vm.gymMembers.collectAsStateWithLifecycle()
    var section by rememberSaveable(gym.id) { mutableStateOf(GymSection.STAFF) }
    var query by rememberSaveable(gym.id) { mutableStateOf("") }
    var adding by rememberSaveable(gym.id) { mutableStateOf<Adding?>(null) }
    var openStaff by rememberSaveable(gym.id) { mutableStateOf<String?>(null) }
    var openMember by rememberSaveable(gym.id) { mutableStateOf<String?>(null) }
    BackHandler(onBack = vm::closeGym)

    LazyColumn(modifier.fillMaxSize(), contentPadding = platformPadding) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::closeGym) { GymIcon(GymIcons.Back, "Nazad na sve teretane") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(gym.info.name, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        listOf(gym.info.city, "paket ${gym.pkg.label}").filter { it.isNotBlank() }.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (gym.status == GymStatus.BLOCKED) StatusPill("Blokirana", Tone.Error)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GymSection.entries.forEach { s ->
                    FilterChip(
                        selected = s == section,
                        onClick = { section = s },
                        label = { Text(if (s == GymSection.MEMBERS && members != null) "${s.label} (${members?.size})" else s.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GymColors.Lime, selectedLabelColor = GymColors.OnLime),
                    )
                }
            }
        }
        when (section) {
            GymSection.STAFF -> staffSection(gym, staff, onAdd = { adding = it }, onOpen = { openStaff = it })
            GymSection.MEMBERS -> membersSection(members, query, { query = it }, onAdd = { adding = Adding.MEMBER }, onOpen = { openMember = it })
            GymSection.SETTINGS -> item { GymSettingsSection(vm, gym) }
        }
    }

    when (adding) {
        Adding.OWNER -> OwnerSheet(vm, gym, onClose = { adding = null })
        Adding.WORKER -> AddWorkerSheet(vm, gym, onClose = { adding = null })
        Adding.MEMBER -> AddMemberSheet(vm, gym, onClose = { adding = null })
        null -> Unit
    }
    staff?.firstOrNull { it.uid == openStaff }?.let { person ->
        StaffSheet(
            vm,
            gym,
            person,
            onChangeOwner = {
                openStaff = null
                adding = Adding.OWNER
            },
            onClose = { openStaff = null },
        )
    }
    members?.firstOrNull { it.uid == openMember }?.let { MemberSheet(vm, gym, it, onClose = { openMember = null }) }
}

private fun LazyListScope.staffSection(gym: Gym, staff: List<StaffMember>?, onAdd: (Adding) -> Unit, onOpen: (String) -> Unit) {
    if (staff == null) {
        item { LoadingBox(Modifier.height(200.dp)) }
        return
    }
    val owner = staff.filter { it.role == StaffRole.OWNER }
    val workers = staff.filter { it.role == StaffRole.WORKER }
    val max = gym.settings.maxWorkers
    item { SectionLabel("Vlasnik") }
    if (owner.isEmpty()) {
        item {
            MessageBanner("Teretana trenutno nema vlasnika.", Tone.Warning)
            Spacer(Modifier.height(8.dp))
            GymButton("Dodaj vlasnika", onClick = { onAdd(Adding.OWNER) })
        }
    }
    items(owner, key = { it.uid }) { StaffRow(it, onOpen) }
    item { SectionLabel(if (max == null) "Radnici: ${workers.size}, bez ograničenja" else "Radnici: ${workers.size} od $max") }
    items(workers, key = { it.uid }) { StaffRow(it, onOpen) }
    item {
        Spacer(Modifier.height(8.dp))
        if (gym.settings.canAddWorker(workers.size)) {
            GymButton("Dodaj radnika", onClick = { onAdd(Adding.WORKER) })
        } else {
            MessageBanner(
                "Paket ${gym.pkg.label} " + (if (max == 0) "nema račune radnika." else "nema više mjesta za radnike.") +
                    " Paket ili broj radnika mijenjaš u kartici Postavke.",
                Tone.Neutral,
            )
        }
    }
}

@Composable
private fun StaffRow(person: StaffMember, onOpen: (String) -> Unit) {
    val owner = person.role == StaffRole.OWNER
    GymCard(onClick = { onOpen(person.uid) }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        GymRow(person.name, person.email) { StatusPill(if (owner) "Vlasnik" else "Radnik", if (owner) Tone.Ok else Tone.Neutral) }
    }
}

private fun LazyListScope.membersSection(
    members: List<Member>?,
    query: String,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
) {
    if (members == null) {
        item { LoadingBox(Modifier.height(200.dp)) }
        return
    }
    val found = members.filter { it.name.contains(query.trim(), ignoreCase = true) || it.email.contains(query.trim(), ignoreCase = true) }
    item {
        Spacer(Modifier.height(12.dp))
        GymButton("Dodaj člana", onClick = onAdd)
        if (members.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            GymTextField(query, onQuery, "Pretraga po imenu ili e-mailu")
        }
        Spacer(Modifier.height(8.dp))
    }
    if (found.isEmpty()) {
        item { EmptyState(GymIcons.Group, if (members.isEmpty()) "Teretana još nema članova." else "Nema takvog člana.") }
    }
    items(found, key = { it.uid }) { m ->
        GymCard(onClick = { onOpen(m.uid) }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            GymRow(m.name, m.activeUntil?.let { "${m.planName.orEmpty()}, do ${Fmt.date(it)}" } ?: m.email) {
                if (m.isActive()) StatusPill("Aktivan", Tone.Ok) else StatusPill("Istekla", Tone.Error)
            }
        }
    }
}

// ---------------- Dodavanje ----------------

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

private fun validPerson(name: String, email: String) = name.trim().length >= 3 && email.contains("@")

@Composable
private fun OwnerSheet(vm: PlatformViewModel, gym: Gym, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val hasOwner = gym.ownerUid.isNotBlank()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    PlatformSheet(vm, if (hasOwner) "Promijeni vlasnika" else "Dodaj vlasnika", onClose) {
        Hint(EXISTING_ACCOUNT)
        if (hasOwner) {
            MessageBanner("${gym.ownerName} odmah gubi pristup teretani.", Tone.Warning)
            Spacer(Modifier.height(12.dp))
        }
        GymTextField(name, { name = it }, "Ime i prezime vlasnika")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail vlasnika", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        GymButton("Postavi vlasnika", onClick = { vm.setOwner(gym, name, email, onClose) }, enabled = validPerson(name, email), loading = busy)
    }
}

@Composable
private fun AddWorkerSheet(vm: PlatformViewModel, gym: Gym, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var payments by rememberSaveable { mutableStateOf(true) }
    var manualEntry by rememberSaveable { mutableStateOf(true) }
    PlatformSheet(vm, "Dodaj radnika", onClose) {
        Hint(EXISTING_ACCOUNT)
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail radnika", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        SwitchRow("Dodaje članove i upisuje uplate", payments, { payments = it })
        SwitchRow("Upisuje ulaz bez koda", manualEntry, { manualEntry = it })
        Spacer(Modifier.height(12.dp))
        GymButton(
            "Dodaj radnika",
            onClick = { vm.addWorker(gym, name, email, payments, manualEntry, onClose) },
            enabled = validPerson(name, email),
            loading = busy,
        )
    }
}

@Composable
private fun AddMemberSheet(vm: PlatformViewModel, gym: Gym, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    PlatformSheet(vm, "Dodaj člana", onClose) {
        Hint(EXISTING_ACCOUNT)
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail člana", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        PaymentForm(vm, gym, busy, "Dodaj člana", validPerson(name, email)) { plan, method ->
            vm.addMember(gym, name, email, phone, plan, method, onClose)
        }
    }
}

/** Izbor članarine. Nova teretana još nema nijednu, pa se prva može dodati ovdje. */
@Composable
private fun PaymentForm(
    vm: PlatformViewModel,
    gym: Gym,
    busy: Boolean,
    action: String,
    ready: Boolean,
    onPay: (Plan, String) -> Unit,
) {
    val plans by vm.gymPlans.collectAsStateWithLifecycle()
    var planId by rememberSaveable { mutableStateOf<String?>(null) }
    var method by rememberSaveable { mutableStateOf("cash") }
    val list = plans ?: return LoadingBox(Modifier.height(120.dp))
    SectionLabel("Članarina")
    if (list.isEmpty()) return NewPlanForm(vm, gym, busy)
    PlanPicker(list, planId, { planId = it }, method, { method = it })
    Spacer(Modifier.height(12.dp))
    val plan = list.firstOrNull { it.id == planId }
    GymButton(
        if (plan == null) action else "$action, uplata ${Fmt.km(plan.price)}",
        onClick = { plan?.let { onPay(it, method) } },
        enabled = ready && plan != null,
        loading = busy,
    )
}

@Composable
private fun NewPlanForm(vm: PlatformViewModel, gym: Gym, busy: Boolean) {
    var name by rememberSaveable { mutableStateOf("Mjesečna") }
    var price by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("30") }
    val priceValue = price.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    val daysValue = days.toIntOrNull()?.takeIf { it > 0 }
    Column(Modifier.fillMaxWidth()) {
        MessageBanner("Teretana još nema vrste članarina. Prvo dodaj jednu.", Tone.Warning)
        Spacer(Modifier.height(12.dp))
        GymTextField(name, { name = it }, "Naziv članarine")
        Spacer(Modifier.height(8.dp))
        GymTextField(price, { price = it }, "Cijena (KM)", keyboardType = KeyboardType.Decimal)
        Spacer(Modifier.height(8.dp))
        GymTextField(days, { days = it }, "Trajanje (dana)", keyboardType = KeyboardType.Number)
        Spacer(Modifier.height(12.dp))
        GymButton(
            "Sačuvaj članarinu",
            onClick = { vm.addPlan(gym, Plan("", name, priceValue ?: 0.0, daysValue ?: 30)) },
            enabled = name.isNotBlank() && priceValue != null && daysValue != null,
            loading = busy,
        )
    }
}

// ---------------- Osoba u teretani ----------------

@Composable
private fun StaffSheet(vm: PlatformViewModel, gym: Gym, person: StaffMember, onChangeOwner: () -> Unit, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var confirmOwner by rememberSaveable { mutableStateOf(false) }
    val owner = person.role == StaffRole.OWNER
    PlatformSheet(vm, person.name, onClose) {
        InfoRow("Uloga", if (owner) "Vlasnik" else "Radnik")
        InfoRow("E-mail", person.email)
        if (!owner) {
            SectionLabel("Prava")
            SwitchRow("Dodaje članove i upisuje uplate", person.canTakePayments, { vm.setPermissions(gym, person, it, person.canEnterManually) })
            SwitchRow("Upisuje ulaz bez koda", person.canEnterManually, { vm.setPermissions(gym, person, person.canTakePayments, it) })
        }
        Spacer(Modifier.height(12.dp))
        GymOutlinedButton("Pošalji link za novu lozinku", onClick = { vm.sendResetLink(person.email) }, enabled = !busy, icon = GymIcons.Mail)
        Spacer(Modifier.height(8.dp))
        if (owner) {
            GymOutlinedButton("Promijeni vlasnika", onClick = onChangeOwner, enabled = !busy, icon = GymIcons.Edit)
        } else {
            GymOutlinedButton("Postavi za vlasnika", onClick = { confirmOwner = true }, enabled = !busy, icon = GymIcons.Badge)
        }
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton(
            if (owner) "Ukloni vlasnika" else "Ukloni radnika",
            onClick = { confirmRemove = true },
            enabled = !busy,
            icon = GymIcons.Close,
        )
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Ukloniti ${person.name}?",
            text = "Odmah gubi pristup teretani ${gym.info.name}. Račun ostaje, a uplate i ulazi koje je upisao ne brišu se." +
                if (owner) " Teretana ostaje bez vlasnika dok ne dodaš novog." else "",
            action = "Ukloni",
            onConfirm = { if (owner) vm.removeOwner(gym, onClose) else vm.removeWorker(gym, person, onClose) },
            onDismiss = { confirmRemove = false },
        )
    }
    if (confirmOwner) {
        ConfirmDialog(
            title = "Postaviti ${person.name} za vlasnika?",
            text = if (gym.ownerUid.isBlank()) "Dobija sva prava vlasnika." else "Dobija sva prava vlasnika, a ${gym.ownerName} odmah gubi pristup.",
            action = "Postavi",
            onConfirm = { vm.setOwner(gym, person.name, person.email, onClose) },
            onDismiss = { confirmOwner = false },
        )
    }
}

@Composable
private fun MemberSheet(vm: PlatformViewModel, gym: Gym, member: Member, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var paying by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    PlatformSheet(vm, member.name, onClose) {
        InfoRow("E-mail", member.email)
        InfoRow("Telefon", member.phone.ifBlank { "Nije upisan" })
        member.memberNo?.let { InfoRow("Članski broj", it.toString()) }
        InfoRow("Članarina", member.planName ?: "Nema")
        member.activeUntil?.let { InfoRow(if (member.isActive()) "Važi do" else "Istekla", Fmt.date(it)) }
        if (paying) {
            PaymentForm(vm, gym, busy, "Produži", ready = true) { plan, method ->
                vm.extend(gym, member, plan, method) { paying = false }
            }
            GymTextButton("Odustani", onClick = { paying = false })
            return@PlatformSheet
        }
        Spacer(Modifier.height(12.dp))
        GymButton("Produži članarinu", onClick = { paying = true }, enabled = !busy)
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Pošalji link za novu lozinku", onClick = { vm.sendResetLink(member.email) }, enabled = !busy, icon = GymIcons.Mail)
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Ukloni iz teretane", onClick = { confirmRemove = true }, enabled = !busy, icon = GymIcons.Close)
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Ukloniti člana ${member.name}?",
            text = "Gubi članarinu i više ne vidi teretanu ${gym.info.name}. Račun ostaje, a uplate i ulazi ostaju u evidenciji.",
            action = "Ukloni",
            onConfirm = { vm.removeMember(gym, member, onClose) },
            onDismiss = { confirmRemove = false },
        )
    }
}

// ---------------- Postavke ----------------

@Composable
private fun GymSettingsSection(vm: PlatformViewModel, gym: Gym) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmPackage by rememberSaveable { mutableStateOf<GymPackage?>(null) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var typedName by rememberSaveable { mutableStateOf("") }
    val preset = packages?.get(gym.pkg)?.settings ?: gym.pkg.defaults

    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        if (editing) {
            SettingsEditor(
                initial = gym.settings,
                saving = busy,
                showEntryCode = true,
                onSave = {
                    vm.saveSettings(gym, it)
                    editing = false
                },
                onCancel = { editing = false },
            )
            return@Column
        }
        InfoRow("Telefon", gym.info.phone.ifBlank { "Nije upisan" })
        InfoRow("Status", if (gym.status == GymStatus.ACTIVE) "Aktivna" else "Blokirana")
        gym.createdAt?.let { InfoRow("Dodana", Fmt.date(it)) }

        SectionLabel(if (gym.settings.isCustomizedFrom(preset)) "Paket ${gym.pkg.label}, prilagođen" else "Paket")
        gym.requestedPackage?.let {
            MessageBanner("Vlasnik traži paket ${it.label}.", Tone.Warning)
            Spacer(Modifier.height(8.dp))
        }
        PackageChips(gym.pkg) { if (it != gym.pkg) confirmPackage = it }
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Opcije i reklame", onClick = { editing = true }, icon = GymIcons.Edit)

        SectionLabel("Račun teretane")
        if (gym.status == GymStatus.ACTIVE) {
            GymOutlinedButton("Blokiraj teretanu", onClick = { confirmBlock = true }, enabled = !busy, icon = GymIcons.Lock)
        } else {
            GymButton("Odblokiraj teretanu", onClick = { vm.setStatus(gym, GymStatus.ACTIVE) }, loading = busy)
        }
        Spacer(Modifier.height(8.dp))
        if (deleting) {
            MessageBanner("Briše se teretana sa svim članarinama, uplatama i ulazima. Ovo se ne može vratiti.", Tone.Error)
            Spacer(Modifier.height(8.dp))
            GymTextField(typedName, { typedName = it }, "Za potvrdu upiši: ${gym.info.name}")
            Spacer(Modifier.height(8.dp))
            GymButton(
                "Obriši zauvijek",
                onClick = { vm.deleteGym(gym) },
                enabled = typedName.trim() == gym.info.name.trim(),
                loading = busy,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            GymTextButton("Odustani", onClick = { deleting = false })
        } else {
            GymOutlinedButton("Obriši teretanu", onClick = { deleting = true }, enabled = !busy, icon = GymIcons.Close)
        }
    }

    confirmPackage?.let { pkg ->
        ConfirmDialog(
            title = "Prebaciti na ${pkg.label}?",
            text = "Sve opcije se vraćaju na postavke paketa ${pkg.label}. Postojeći radnici i članovi ostaju.",
            action = "Prebaci",
            onConfirm = { vm.setPackage(gym, pkg) },
            onDismiss = { confirmPackage = null },
        )
    }
    if (confirmBlock) {
        ConfirmDialog(
            title = "Blokirati ${gym.info.name}?",
            text = "Vlasnik, radnici i članovi odmah gube pristup. Podaci ostaju sačuvani dok je ne odblokiraš.",
            action = "Blokiraj",
            onConfirm = { vm.setStatus(gym, GymStatus.BLOCKED) },
            onDismiss = { confirmBlock = false },
        )
    }
}
