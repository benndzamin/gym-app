package com.benndzamin.gymapp.feature.platform

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymStatus
import com.benndzamin.gymapp.core.domain.StaffRole
import com.benndzamin.gymapp.core.domain.matchesSearch
import com.benndzamin.gymapp.feature.staff.NewLoginCard
import com.benndzamin.gymapp.feature.staff.PlanPicker

private enum class GymSection(val label: String) { SUMMARY("Pregled"), STAFF("Osoblje"), MEMBERS("Članovi"), SETTINGS("Paket i postavke") }

private enum class Adding { OWNER, WORKER, MEMBER }

private const val EXISTING_ACCOUNT = "Ako račun s tim e-mailom već postoji, koristi se on. Inače se napravi novi i osoba dobije link da postavi lozinku."

/** Jedna teretana: pregled s vlasnikom i brojem ljudi, a iz njega liste i postavke. */
@Composable
internal fun GymScreen(vm: PlatformViewModel, gym: Gym, modifier: Modifier) {
    val staff by vm.gymStaff.collectAsStateWithLifecycle()
    val members by vm.gymMembers.collectAsStateWithLifecycle()
    var section by rememberSaveable(gym.id) { mutableStateOf(GymSection.SUMMARY) }
    var query by rememberSaveable(gym.id) { mutableStateOf("") }
    var adding by rememberSaveable(gym.id) { mutableStateOf<Adding?>(null) }
    val back = { if (section == GymSection.SUMMARY) vm.closeGym() else section = GymSection.SUMMARY }
    BackHandler(onBack = back)

    LazyColumn(modifier.fillMaxSize(), contentPadding = platformPadding) {
        item {
            BackHeader(
                title = if (section == GymSection.SUMMARY) gym.info.name else section.label,
                subtitle = if (section == GymSection.SUMMARY) gym.info.city else gym.info.name,
                onBack = back,
            ) { if (gym.status == GymStatus.BLOCKED) StatusPill("Blokirana", Tone.Error) }
        }
        when (section) {
            GymSection.SUMMARY -> item { Summary(vm, gym, staff, members, onAddOwner = { adding = Adding.OWNER }) { section = it } }
            GymSection.STAFF -> staffSection(gym, staff, query, { query = it }, onAdd = { adding = Adding.WORKER }, onOpen = vm::openPerson)
            GymSection.MEMBERS -> membersSection(members, query, { query = it }, onAdd = { adding = Adding.MEMBER }, onOpen = vm::openPerson)
            GymSection.SETTINGS -> item { GymSettingsSection(vm, gym) }
        }
    }

    when (adding) {
        Adding.OWNER -> OwnerSheet(vm, gym, onClose = { adding = null })
        Adding.WORKER -> AddWorkerSheet(vm, gym, onClose = { adding = null })
        Adding.MEMBER -> AddMemberSheet(vm, gym, onClose = { adding = null })
        null -> Unit
    }
}

@Composable
internal fun BackHeader(title: String, subtitle: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { GymIcon(GymIcons.Back, "Nazad") }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
private fun Summary(
    vm: PlatformViewModel,
    gym: Gym,
    staff: List<StaffMember>?,
    members: List<Member>?,
    onAddOwner: () -> Unit,
    onOpen: (GymSection) -> Unit,
) {
    val max = gym.settings.maxWorkers
    val hasOwner = gym.ownerUid.isNotBlank()
    Column {
        SummaryCard("Vlasnik", if (hasOwner) gym.ownerName else "Dodaj vlasnika", gym.ownerEmail) {
            if (hasOwner) vm.openPerson(gym.ownerUid) else onAddOwner()
        }
        SummaryCard(
            "Osoblje",
            staff?.count { it.role == StaffRole.WORKER }?.toString() ?: "...",
            if (max == null) "Bez ograničenja" else "Paket dozvoljava: $max",
        ) { onOpen(GymSection.STAFF) }
        SummaryCard(
            "Članova",
            members?.size?.toString() ?: "...",
            members?.let { list -> "S važećom članarinom: ${list.count { it.isActive() }}" }.orEmpty(),
        ) { onOpen(GymSection.MEMBERS) }
        SummaryCard("Paket", gym.pkg.label, if (gym.settings.ads) "S reklamama" else "Bez reklama") { onOpen(GymSection.SETTINGS) }
    }
}

@Composable
private fun SummaryCard(label: String, value: String, detail: String, onClick: () -> Unit) {
    GymCard(onClick = onClick, contentPadding = PaddingValues(18.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                value,
                modifier = Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.End,
            )
        }
    }
}

private fun LazyListScope.staffSection(
    gym: Gym,
    staff: List<StaffMember>?,
    query: String,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
) {
    if (staff == null) {
        item { LoadingBox(Modifier.height(200.dp)) }
        return
    }
    val workers = staff.filter { it.role == StaffRole.WORKER }
    val max = gym.settings.maxWorkers
    item {
        if (gym.settings.canAddWorker(workers.size)) {
            GymButton("Dodaj radnika", onClick = onAdd)
        } else {
            MessageBanner(
                "Paket ${gym.pkg.label} " + (if (max == 0) "nema račune radnika." else "nema više mjesta za radnike.") +
                    " Mijenjaš ga u kartici Paket.",
                Tone.Neutral,
            )
        }
        if (workers.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            GymTextField(query, onQuery, "Pretraga po imenu ili prezimenu")
        }
        Spacer(Modifier.height(8.dp))
    }
    if (workers.isEmpty()) item { EmptyState(GymIcons.Badge, "Teretana još nema radnika.") }
    items(workers.filter { matchesSearch(query, it.name, it.email) }, key = { it.uid }) { StaffRow(it, onOpen) }
}

@Composable
private fun StaffRow(person: StaffMember, onOpen: (String) -> Unit) {
    GymCard(onClick = { onOpen(person.uid) }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        GymRow(person.name, person.email) { StatusPill("Radnik", Tone.Neutral) }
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
    val found = members.filter { matchesSearch(query, it.name, it.email, it.phone) }
    item {
        GymButton("Dodaj člana", onClick = onAdd)
        if (members.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            GymTextField(query, onQuery, "Pretraga po imenu ili prezimenu")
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
internal fun OwnerSheet(vm: PlatformViewModel, gym: Gym, onClose: () -> Unit) {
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
    val login by vm.newLogin.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var added by rememberSaveable { mutableStateOf(false) }
    val close = {
        vm.clearNewLogin()
        onClose()
    }
    PlatformSheet(vm, if (added) "Član je dodan" else "Dodaj člana", close) {
        if (added) {
            val account = login
            if (account == null) Hint("${name.trim()} već ima račun i prijavljuje se svojom lozinkom.") else NewLoginCard(account)
            Spacer(Modifier.height(16.dp))
            GymButton("Gotovo", onClick = close)
            return@PlatformSheet
        }
        Hint("Novi račun radi odmah, bez potvrde e-maila. Ako račun s tim e-mailom već postoji, koristi se on.")
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail člana", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        PaymentForm(vm, gym, busy, "Dodaj člana", validPerson(name, email)) { plan, method ->
            vm.addMember(gym, name, email, phone, plan, method) { added = true }
        }
    }
}

/** Izbor članarine. Nova teretana još nema nijednu, pa se prva može dodati ovdje. */
@Composable
internal fun PaymentForm(
    vm: PlatformViewModel,
    gym: Gym,
    busy: Boolean,
    action: String,
    ready: Boolean,
    onPay: (Plan, String) -> Unit,
) {
    val plans by remember(gym.id) { vm.plans(gym) }.collectAsStateWithLifecycle(null)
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
