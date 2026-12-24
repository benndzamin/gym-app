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
import com.benndzamin.gymapp.core.data.model.BlockedAccount
import com.benndzamin.gymapp.core.data.model.Person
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
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone

@Composable
internal fun PeopleTab(vm: PlatformViewModel, modifier: Modifier) {
    val people by vm.people.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var openUid by rememberSaveable { mutableStateOf<String?>(null) }
    val gymNames = gyms.orEmpty().associate { it.id to it.info.name }
    val owners = gyms.orEmpty().map { it.ownerUid }.toSet()
    val blockedIds = blocked.orEmpty().associateBy { it.uid }
    val list = people

    LazyColumn(modifier.fillMaxSize(), contentPadding = platformPadding) {
        item {
            ScreenHeader("Klijenti")
            GymButton("Dodaj klijenta", onClick = { adding = true })
            Spacer(Modifier.height(12.dp))
            GymTextField(query, vm::setQuery, "Pretraga po imenu")
            Spacer(Modifier.height(8.dp))
        }
        when {
            list == null -> item { LoadingBox(Modifier.height(200.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Group, "Nema klijenata s tim imenom.") }
            else -> items(list, key = { it.uid }) { p ->
                GymCard(onClick = { openUid = p.uid }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                gymNames[p.staffGymId ?: p.homeGymId] ?: "Bez teretane",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            p.uid in blockedIds -> StatusPill("Blokiran", Tone.Error)
                            p.uid in owners -> StatusPill("Vlasnik", Tone.Ok)
                            p.staffGymId != null -> StatusPill("Radnik", Tone.Neutral)
                            p.homeGymId != null -> StatusPill("Član", Tone.Neutral)
                        }
                    }
                }
            }
        }
        val deleted = blocked.orEmpty().filter { it.deleted }
        if (deleted.isNotEmpty()) item { SectionLabel("Obrisani računi") }
        items(deleted, key = { "d-${it.uid}" }) { DeletedRow(it, onRestore = { vm.unblock(it) }) }
    }

    if (adding) AddPersonSheet(vm, onClose = { adding = false })
    list?.firstOrNull { it.uid == openUid }?.let { person ->
        PersonSheet(vm, person, gymNames, person.uid in owners, blockedIds[person.uid], onClose = { openUid = null })
    }
}

@Composable
private fun DeletedRow(account: BlockedAccount, onRestore: () -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(account.name, style = MaterialTheme.typography.titleSmall)
            Text(account.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GymTextButton("Vrati pristup", onRestore)
    }
}

@Composable
private fun AddPersonSheet(vm: PlatformViewModel, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    PlatformSheet(vm, "Dodaj klijenta", onClose) {
        Text(
            "Klijent dobije link da postavi lozinku. Teretana mu se pojavi kad tamo plati članarinu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        Spacer(Modifier.height(12.dp))
        GymButton(
            "Napravi račun",
            onClick = { vm.addPerson(name, email, phone, onClose) },
            enabled = name.trim().length >= 3 && email.contains("@"),
            loading = busy,
        )
    }
}

@Composable
private fun PersonSheet(
    vm: PlatformViewModel,
    person: Person,
    gymNames: Map<String, String>,
    isOwner: Boolean,
    blocked: BlockedAccount?,
    onClose: () -> Unit,
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    PlatformSheet(vm, person.name, onClose) {
        InfoRow("E-mail", person.email)
        InfoRow("Telefon", person.phone.ifBlank { "Nije upisan" })
        InfoRow("Član", gymNames[person.homeGymId] ?: "Nema teretanu")
        person.staffGymId?.let { InfoRow(if (isOwner) "Vlasnik teretane" else "Radi u", gymNames[it] ?: "Nepoznato") }
        person.createdAt?.let { InfoRow("Račun napravljen", Fmt.date(it)) }
        Spacer(Modifier.height(12.dp))
        GymOutlinedButton("Pošalji link za novu lozinku", onClick = { vm.sendResetLink(person.email) }, enabled = !busy, icon = GymIcons.Mail)
        Spacer(Modifier.height(8.dp))
        if (blocked == null) {
            GymOutlinedButton("Blokiraj klijenta", onClick = { vm.block(person) }, enabled = !busy, icon = GymIcons.Lock)
        } else {
            GymButton("Odblokiraj klijenta", onClick = { vm.unblock(blocked) }, loading = busy)
        }
        Spacer(Modifier.height(8.dp))
        GymOutlinedButton("Obriši klijenta", onClick = { confirmDelete = true }, enabled = !busy, icon = GymIcons.Close)
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Obrisati klijenta ${person.name}?",
            text = "Brišu se podaci i članstvo, i to se ne može vratiti. Uplate i ulazi ostaju u evidenciji teretane.",
            action = "Obriši",
            onConfirm = { vm.deletePerson(person, onClose) },
            onDismiss = { confirmDelete = false },
        )
    }
}
