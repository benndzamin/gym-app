package com.benndzamin.gymapp.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.ConfirmDialog
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymNavBar
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.NavItem
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatTile
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.GymOption
import com.benndzamin.gymapp.feature.staff.MemberSheet
import com.benndzamin.gymapp.feature.staff.PresentRow
import com.benndzamin.gymapp.feature.staff.StaffViewModel

private enum class Tab(val item: NavItem) {
    OVERVIEW(NavItem("Pregled", GymIcons.Dashboard)),
    MEMBERS(NavItem("Članovi", GymIcons.Group)),
    WORKERS(NavItem("Radnici", GymIcons.Badge)),
    PLANS(NavItem("Članarine", GymIcons.Sell)),
    STATS(NavItem("Statistika", GymIcons.Chart)),
}

internal val adminPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
private const val DAY_MS = 24L * 60 * 60 * 1000

@Composable
fun AdminHome(
    onOpenReception: () -> Unit,
    onChangePassword: () -> Unit,
    onSignedOut: () -> Unit,
    vm: AdminViewModel = hiltViewModel(),
    staffVm: StaffViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(Tab.OVERVIEW) }
    var showPackage by rememberSaveable { mutableStateOf(false) }
    var editGym by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    val tabs = Tab.entries.filter { it != Tab.STATS || gym?.settings?.has(GymOption.STATISTICS) == true }
    if (tab !in tabs) tab = Tab.OVERVIEW
    val selected by staffVm.selected.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { GymNavBar(tabs.map { it.item }, tabs.indexOf(tab)) { tab = tabs[it] } },
    ) { inner ->
        val modifier = Modifier.padding(inner)
        when (tab) {
            Tab.OVERVIEW -> OverviewTab(
                vm = vm,
                modifier = modifier,
                onOpenReception = onOpenReception,
                onEditGym = { editGym = true },
                onOpenPackage = { showPackage = true },
                onShowExpiring = { tab = Tab.MEMBERS },
                onChangePassword = onChangePassword,
                onSignOut = { vm.signOut(onSignedOut) },
            )
            Tab.MEMBERS -> AdminMembersTab(vm, modifier, onOpen = { staffVm.select(it.uid) })
            Tab.WORKERS -> WorkersTab(vm, modifier)
            Tab.PLANS -> PlansTab(vm, modifier)
            Tab.STATS -> StatsTab(vm, modifier)
        }
    }

    if (showPackage) {
        PackageSheet(vm, onClose = { showPackage = false })
    }

    if (editGym) {
        GymInfoEditor(vm, onClose = { editGym = false })
    }

    selected?.let { member ->
        MemberSheet(vm = staffVm, member = member, onDismiss = { staffVm.select(null) }) {
            var confirmRemove by rememberSaveable(member.uid) { mutableStateOf(false) }
            SectionLabel("Račun člana")
            GymOutlinedButton("Pošalji link za novu lozinku", onClick = { vm.sendResetLink(member) }, icon = GymIcons.Mail)
            Spacer(Modifier.height(8.dp))
            GymOutlinedButton("Ukloni iz teretane", onClick = { confirmRemove = true }, icon = GymIcons.Close)
            if (confirmRemove) {
                ConfirmDialog(
                    title = "Ukloniti člana ${member.name}?",
                    text = "Gubi članarinu i više ne vidi ovu teretanu. Uplate i ulazi ostaju u evidenciji.",
                    action = "Ukloni",
                    onConfirm = {
                        vm.removeMember(member)
                        staffVm.select(null)
                    },
                    onDismiss = { confirmRemove = false },
                )
            }
        }
    }
}

@Composable
private fun OverviewTab(
    vm: AdminViewModel,
    modifier: Modifier,
    onOpenReception: () -> Unit,
    onEditGym: () -> Unit,
    onOpenPackage: () -> Unit,
    onShowExpiring: () -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
) {
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    val showInside = gym?.settings?.has(GymOption.INSIDE_NOW) == true
    val present by vm.present.collectAsStateWithLifecycle()
    val members by vm.memberList.collectAsStateWithLifecycle()
    val last30 by vm.last30Days.collectAsStateWithLifecycle()
    val payments by vm.paymentsThisMonth.collectAsStateWithLifecycle()
    var showPresent by rememberSaveable { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val todayStart = CheckInRepository.startOfDay(0)
    val today = last30.orEmpty().filter { it.at >= todayStart }
    val deniedToday = today.count { it.status == CheckInStatus.DENIED }
    val active = members.orEmpty().count { it.isActive(now) }
    val expiring = members.orEmpty().count { it.isActive(now) && it.activeUntil!! - now < 7 * DAY_MS }
    val newThisMonth = members.orEmpty().count { (it.joinedAt ?: 0) >= now - 30 * DAY_MS }
    val income = payments.orEmpty().sumOf { it.price }

    LazyColumn(modifier.fillMaxSize(), contentPadding = adminPadding) {
        item {
            ScreenHeader(gym?.info?.name ?: "Pregled", eyebrow = Fmt.today()) {
                IconButton(onClick = onSignOut) { GymIcon(GymIcons.Logout, "Odjavi se") }
            }
            if (showInside) {
                GymCard(containerColor = GymColors.LimeContainer, borderColor = GymColors.Lime, onClick = { showPresent = true }) {
                    Column {
                        Text("${present?.size ?: 0}", style = MaterialTheme.typography.displayMedium, color = GymColors.Lime)
                        Text("trenutno u teretani", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Skenirani u zadnjih 90 min · pogledaj ko je tu",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnLimeContainer,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            GymButton("Otvori recepciju (skener)", onClick = onOpenReception)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("$active", "aktivnih članova · +$newThisMonth novih", Modifier.weight(1f))
                StatTile("${today.size - deniedToday}", "ulaza danas · $deniedToday odbijeno", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("$expiring", "ističe u 7 dana", Modifier.weight(1f))
                StatTile(Fmt.km(income), "uplate ovaj mjesec", Modifier.weight(1f))
            }
            if (expiring > 0) {
                Spacer(Modifier.height(10.dp))
                GymCard(onClick = onShowExpiring, containerColor = GymColors.WarningContainer, borderColor = GymColors.WarningContainer) {
                    Text("$expiring članarina ističe ove sedmice. Pogledaj listu", color = GymColors.OnWarningContainer)
                }
            }
            SectionLabel("Teretana")
            GymOutlinedButton("Radno vrijeme, adresa i kontakt", onClick = onEditGym, icon = GymIcons.Schedule)
            Spacer(Modifier.height(8.dp))
            GymOutlinedButton("Moj paket: ${gym?.pkg?.label.orEmpty()}", onClick = onOpenPackage, icon = GymIcons.Sell)
            Spacer(Modifier.height(8.dp))
            GymOutlinedButton("Promijeni lozinku", onClick = onChangePassword, icon = GymIcons.Lock)
            SectionLabel("Zadnja aktivnost")
        }
        val recent = today.take(8)
        if (recent.isEmpty()) item { EmptyState(GymIcons.Today, "Danas još nema ulazaka.") }
        items(recent, key = { it.id }) { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.name, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    "${c.name.ifBlank { "Nepoznat kod" }} · " + when (c.status) {
                        CheckInStatus.ALLOWED -> "ušao/la"
                        CheckInStatus.REPEAT -> "ponovni ulaz"
                        else -> "odbijen/a"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(Fmt.time(c.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = GymColors.OutlineVariant)
        }
    }

    if (showPresent) {
        val window = CheckInRepository.PRESENCE_MINUTES * 60_000L
        AlertDialog(
            onDismissRequest = { showPresent = false },
            confirmButton = { TextButton(onClick = { showPresent = false }) { Text("Zatvori") } },
            title = { Text("Trenutno u teretani · ${present?.size ?: 0}") },
            text = {
                LazyColumn {
                    item {
                        Text(
                            "Vidljivo samo administratoru i radnicima.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(present.orEmpty(), key = { it.id }) { c ->
                        PresentRow(c, now, window)
                    }
                }
            },
        )
    }
}

private enum class MemberFilter(val label: String) { ALL("Svi"), ACTIVE("Aktivni"), EXPIRING("Ističu"), EXPIRED("Istekli") }

@Composable
private fun AdminMembersTab(vm: AdminViewModel, modifier: Modifier, onOpen: (Member) -> Unit) {
    val members by vm.memberList.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(MemberFilter.ALL) }
    val now = System.currentTimeMillis()
    val list = members?.filter { m ->
        val q = query.trim().lowercase()
        (q.isEmpty() || m.name.lowercase().contains(q) || m.email.lowercase().contains(q) || m.phone.contains(q)) &&
            when (filter) {
                MemberFilter.ALL -> true
                MemberFilter.ACTIVE -> m.isActive(now)
                MemberFilter.EXPIRING -> m.isActive(now) && m.activeUntil!! - now < 7 * DAY_MS
                MemberFilter.EXPIRED -> m.activeUntil != null && !m.isActive(now)
            }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = adminPadding) {
        item {
            ScreenHeader("Članovi", eyebrow = "${members?.size ?: 0} ukupno")
            GymTextField(query, { query = it }, "Pretraga")
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MemberFilter.entries) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GymColors.Lime, selectedLabelColor = GymColors.OnLime),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        when {
            list == null -> item { LoadingBox(Modifier.height(200.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Group, "Nema članova za ovaj filter.") }
            else -> items(list, key = { it.uid }) { m ->
                GymCard(onClick = { onOpen(m) }, contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m.name)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(m.planName, m.activeUntil?.let { "do ${Fmt.date(it)}" }).joinToString(" · ").ifBlank { m.email },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            m.isActive(now) && m.activeUntil!! - now < 7 * DAY_MS -> StatusPill("Ističe", Tone.Warning)
                            m.isActive(now) -> StatusPill("Aktivan", Tone.Ok)
                            m.activeUntil != null -> StatusPill("Istekla", Tone.Error)
                            else -> StatusPill("Nova", Tone.Neutral)
                        }
                    }
                }
            }
        }
    }
}
