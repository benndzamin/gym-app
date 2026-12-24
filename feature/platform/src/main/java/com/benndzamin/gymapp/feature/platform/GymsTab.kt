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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.benndzamin.gymapp.core.domain.matchesSearch

@Composable
internal fun GymsTab(vm: PlatformViewModel, modifier: Modifier) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    val openGym by vm.openGymId.collectAsStateWithLifecycle()
    var openRequest by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val scroll = rememberLazyListState()
    val list = gyms ?: return LoadingBox(modifier)
    list.firstOrNull { it.id == openGym }?.let { return GymScreen(vm, it, modifier) }

    val found = list.filter { matchesSearch(query, it.info.name, it.info.city, it.ownerName) }
    LazyColumn(modifier.fillMaxSize(), state = scroll, contentPadding = platformPadding) {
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
        item {
            SectionLabel("Sve teretane")
            if (list.isNotEmpty()) GymTextField(query, { query = it }, "Pretraga: teretana, grad ili vlasnik")
            Spacer(Modifier.height(4.dp))
        }
        if (list.isEmpty()) item { EmptyState(GymIcons.Gym, "Još nema teretana. Dodaj prvu ili sačekaj prijavu vlasnika.") }
        if (list.isNotEmpty() && found.isEmpty()) item { EmptyState(GymIcons.Search, "Nema takve teretane.") }
        items(found, key = { it.id }) { g ->
            GymCard(onClick = { vm.openGym(g.id) }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                GymRow(g.info.name, listOf(g.info.city, g.ownerName.ifBlank { "Bez vlasnika" }).filter { it.isNotBlank() }.joinToString(", ")) {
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
}

@Composable
internal fun GymRow(title: String, subtitle: String, trailing: @Composable () -> Unit) {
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
