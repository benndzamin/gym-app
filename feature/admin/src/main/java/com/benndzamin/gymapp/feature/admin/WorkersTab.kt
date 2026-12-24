package com.benndzamin.gymapp.feature.admin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.benndzamin.gymapp.core.data.model.StaffMember
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.ConfirmDialog
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.SwitchRow
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.GymOption
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.StaffRole

private const val PAYMENTS = "Dodaje članove i upisuje uplate"
private const val MANUAL_ENTRY = "Upisuje ulaz bez koda"

@Composable
internal fun WorkersTab(vm: AdminViewModel, modifier: Modifier) {
    val staff by vm.staff.collectAsStateWithLifecycle()
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var openUid by rememberSaveable { mutableStateOf<String?>(null) }
    val list = staff
    val current = gym
    if (list == null || current == null) return LoadingBox(modifier)

    val workers = list.count { it.role == StaffRole.WORKER }
    val max = current.settings.maxWorkers
    LazyColumn(modifier.fillMaxSize(), contentPadding = adminPadding) {
        item {
            ScreenHeader(
                "Radnici",
                eyebrow = if (max == null) "$workers računa, bez ograničenja" else "$workers od $max računa u paketu ${current.pkg.label}",
            )
        }
        items(list, key = { it.uid }) { w ->
            val worker = w.role == StaffRole.WORKER
            GymCard(
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.padding(vertical = 4.dp),
                onClick = if (worker) ({ openUid = w.uid }) else null,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(w.name, highlight = !worker)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(w.name, style = MaterialTheme.typography.titleSmall)
                        Text(w.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(if (worker) "Radnik" else "Vlasnik", if (worker) Tone.Neutral else Tone.Ok)
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            if (current.settings.canAddWorker(workers)) {
                GymButton("Napravi račun radnika", onClick = { adding = true })
            } else {
                MessageBanner(
                    if (max == 0) "Paket ${current.pkg.label} nema račune radnika." else "Sva mjesta za radnike su popunjena. Ukloni nekoga ili zatraži veći paket.",
                    Tone.Neutral,
                )
                nextPackageWithMoreWorkers(current.pkg, max)?.let { next ->
                    Spacer(Modifier.height(8.dp))
                    if (current.requestedPackage == next) {
                        MessageBanner("Zahtjev za paket ${next.label} je poslan.", Tone.Ok)
                    } else {
                        GymButton("Zatraži ${next.label}", onClick = { vm.requestPackage(next) })
                    }
                }
            }
        }
    }

    if (adding) AddWorkerSheet(vm, onClose = { adding = false })
    list.firstOrNull { it.uid == openUid }?.let { WorkerSheet(vm, it, onClose = { openUid = null }) }
}

private fun nextPackageWithMoreWorkers(current: GymPackage, max: Int?): GymPackage? =
    GymPackage.entries.firstOrNull { p ->
        val limit = p.defaults.maxWorkers
        p > current && (limit == null || limit > (max ?: Int.MAX_VALUE))
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminSheet(onClose: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GymColors.Surface,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) { content() }
    }
}

@Composable
private fun AddWorkerSheet(vm: AdminViewModel, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var payments by rememberSaveable { mutableStateOf(true) }
    var manualEntry by rememberSaveable { mutableStateOf(true) }

    AdminSheet(onClose) {
        Text("Napravi račun radnika", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Radnik dobije e-mail s linkom da postavi svoju lozinku.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(8.dp))
        GymTextField(email, { email = it }, "E-mail radnika", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        SwitchRow(PAYMENTS, payments, { payments = it }, supporting = "Može i produžiti članarinu")
        SwitchRow(MANUAL_ENTRY, manualEntry, { manualEntry = it }, supporting = "Kad član nema telefon kod sebe")
        // Snackbar je ispod ovog prozora, pa se greška pokazuje ovdje.
        message?.let {
            Spacer(Modifier.height(8.dp))
            MessageBanner(it, Tone.Error)
        }
        Spacer(Modifier.height(12.dp))
        GymButton(
            "Napravi račun",
            onClick = { vm.addWorker(name, email, payments, manualEntry, onClose) },
            enabled = name.trim().length >= 3 && email.contains("@"),
            loading = busy,
        )
    }
}

@Composable
private fun WorkerSheet(vm: AdminViewModel, worker: StaffMember, onClose: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    AdminSheet(onClose) {
        Text(worker.name, style = MaterialTheme.typography.headlineSmall)
        Text(worker.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionLabel("Prava")
        SwitchRow(PAYMENTS, worker.canTakePayments, { vm.setPermissions(worker, it, worker.canEnterManually) })
        SwitchRow(MANUAL_ENTRY, worker.canEnterManually, { vm.setPermissions(worker, worker.canTakePayments, it) })
        Spacer(Modifier.height(12.dp))
        GymOutlinedButton("Ukloni radnika", onClick = { confirm = true }, icon = GymIcons.Close)
    }
    if (confirm) {
        ConfirmDialog(
            title = "Ukloniti radnika ${worker.name}?",
            text = "Odmah gubi pristup teretani. Uplate i ulazi koje je upisao ostaju.",
            action = "Ukloni",
            onConfirm = {
                vm.removeWorker(worker)
                onClose()
            },
            onDismiss = { confirm = false },
        )
    }
}

/** Šta paket sadrži i zahtjev za drugi paket. Mijenja ga samo glavni admin. */
@Composable
internal fun PackageSheet(vm: AdminViewModel, onClose: () -> Unit) {
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    val members by vm.memberList.collectAsStateWithLifecycle()
    val g = gym ?: return
    AdminSheet(onClose) {
        Text("Paket ${g.pkg.label}", style = MaterialTheme.typography.headlineSmall)
        g.createdAt?.let {
            Text("Teretana je dodana ${Fmt.date(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SectionLabel("Uključeno")
        InfoRow("Računi radnika", g.settings.maxWorkers?.toString() ?: "Bez ograničenja")
        InfoRow("Članovi", g.settings.maxMembers?.let { "${members?.size ?: 0} od $it" } ?: "Bez ograničenja")
        InfoRow("Reklame", if (g.settings.ads) "Da" else "Ne")
        GymOption.entries.forEach { InfoRow(it.label, if (g.settings.has(it)) "Da" else "Ne") }
        val higher = GymPackage.entries.filter { it > g.pkg }
        if (higher.isNotEmpty()) SectionLabel("Želiš više?")
        higher.forEach { pkg ->
            if (g.requestedPackage == pkg) {
                MessageBanner("Zahtjev za paket ${pkg.label} je poslan.", Tone.Ok)
            } else {
                GymOutlinedButton("Zatraži ${pkg.label}", onClick = { vm.requestPackage(pkg) })
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
