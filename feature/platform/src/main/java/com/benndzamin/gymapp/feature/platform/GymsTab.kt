package com.benndzamin.gymapp.feature.platform

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.benndzamin.gymapp.core.data.model.GymRequest
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.ConfirmDialog
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymStatus

@Composable
internal fun GymsTab(vm: PlatformViewModel, modifier: Modifier) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var openGym by rememberSaveable { mutableStateOf<String?>(null) }
    var openRequest by rememberSaveable { mutableStateOf<String?>(null) }
    val list = gyms ?: return LoadingBox(modifier)

    LazyColumn(modifier.fillMaxSize(), contentPadding = platformPadding) {
        item {
            ScreenHeader("Teretane", eyebrow = "${list.size} ukupno")
            GymButton("Dodaj teretanu", onClick = { adding = true })
        }
        if (!requests.isNullOrEmpty()) item { SectionLabel("Čekaju odobrenje") }
        items(requests.orEmpty(), key = { "r-${it.uid}" }) { r ->
            GymCard(onClick = { openRequest = r.uid }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                GymRow(r.gymName, "${r.city}, ${r.ownerName}") { StatusPill("Nova prijava", Tone.Warning) }
            }
        }
        item { SectionLabel("Sve teretane") }
        if (list.isEmpty()) item { EmptyState(GymIcons.Gym, "Još nema teretana. Dodaj prvu ili sačekaj prijavu vlasnika.") }
        items(list, key = { it.id }) { g ->
            GymCard(onClick = { openGym = g.id }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                GymRow(g.info.name, listOf(g.info.city, g.ownerName).filter { it.isNotBlank() }.joinToString(", ")) {
                    when {
                        g.status == GymStatus.BLOCKED -> StatusPill("Blokirana", Tone.Error)
                        g.requestedPackage != null -> StatusPill("Traži ${g.requestedPackage?.label}", Tone.Warning)
                        else -> StatusPill(g.pkg.label, Tone.Neutral)
                    }
                }
            }
        }
    }

    if (adding) AddGymSheet(vm, onClose = { adding = false })
    requests?.firstOrNull { it.uid == openRequest }?.let { RequestSheet(vm, it, onClose = { openRequest = null }) }
    list.firstOrNull { it.id == openGym }?.let { GymSheet(vm, it, onClose = { openGym = null }) }
}

@Composable
private fun GymRow(title: String, subtitle: String, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(title)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun RequestSheet(vm: PlatformViewModel, request: GymRequest, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var pkg by rememberSaveable { mutableStateOf(GymPackage.FREE) }
    var rejecting by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }

    PlatformSheet(vm, request.gymName, onClose) {
        InfoRow("Vlasnik", request.ownerName)
        InfoRow("E-mail", request.ownerEmail)
        InfoRow("Telefon", request.phone)
        InfoRow("Adresa", listOf(request.address, request.city).filter { it.isNotBlank() }.joinToString(", "))
        InfoRow("ID broj firme", request.companyId.ifBlank { "Nije upisan" })
        request.createdAt?.let { InfoRow("Poslano", Fmt.date(it)) }
        Spacer(Modifier.height(8.dp))
        MessageBanner("Prije odobrenja nazovi vlasnika i provjeri da teretana postoji.", Tone.Neutral)
        if (rejecting) {
            Spacer(Modifier.height(12.dp))
            GymTextField(reason, { reason = it }, "Razlog (vlasnik ga vidi)", singleLine = false)
            Spacer(Modifier.height(12.dp))
            GymButton("Odbij prijavu", onClick = { vm.reject(request, reason, onClose) }, enabled = reason.isNotBlank(), loading = busy)
            GymTextButton("Odustani", onClick = { rejecting = false })
        } else {
            SectionLabel("Paket")
            PackageChips(pkg) { pkg = it }
            Spacer(Modifier.height(12.dp))
            GymButton("Odobri", onClick = { vm.approve(request, pkg, onClose) }, loading = busy)
            Spacer(Modifier.height(8.dp))
            GymOutlinedButton("Odbij", onClick = { rejecting = true }, enabled = !busy)
        }
    }
}

@Composable
private fun AddGymSheet(vm: PlatformViewModel, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var owner by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var pkg by rememberSaveable { mutableStateOf(GymPackage.FREE) }

    PlatformSheet(vm, "Dodaj teretanu", onClose) {
        Text("Odmah je aktivna, bez prijave.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        GymTextField(name, { name = it }, "Naziv teretane")
        Spacer(Modifier.height(8.dp))
        GymTextField(owner, { owner = it }, "Ime i prezime vlasnika")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail vlasnika", supporting = "Novi vlasnik dobije link da postavi lozinku", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        SectionLabel("Paket")
        PackageChips(pkg) { pkg = it }
        Spacer(Modifier.height(12.dp))
        GymButton(
            "Napravi teretanu",
            onClick = { vm.addGym(name, owner, email, phone, pkg, onClose) },
            enabled = name.isNotBlank() && owner.trim().length >= 3 && email.contains("@"),
            loading = busy,
        )
    }
}

@Composable
private fun GymSheet(vm: PlatformViewModel, gym: Gym, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmPackage by rememberSaveable { mutableStateOf<GymPackage?>(null) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var typedName by rememberSaveable { mutableStateOf("") }
    val preset = packages?.get(gym.pkg)?.settings ?: gym.pkg.defaults

    PlatformSheet(vm, gym.info.name, onClose) {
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
            return@PlatformSheet
        }
        InfoRow("Vlasnik", gym.ownerName)
        InfoRow("E-mail", gym.ownerEmail)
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
                onClick = { vm.deleteGym(gym, onClose) },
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
