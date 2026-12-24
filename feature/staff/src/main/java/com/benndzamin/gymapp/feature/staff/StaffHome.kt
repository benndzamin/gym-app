package com.benndzamin.gymapp.feature.staff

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.CheckIn
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymNavBar
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.NavItem
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.StatTile
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.GymOption
import kotlinx.coroutines.delay

private enum class Tab(val item: NavItem) {
    SCANNER(NavItem("Skener", GymIcons.Scanner)),
    MEMBERS(NavItem("Članovi", GymIcons.Group)),
    INSIDE(NavItem("Unutra", GymIcons.Inside)),
    TODAY(NavItem("Danas", GymIcons.Today)),
}

private val listPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

/**
 * Recepcija: skener, članovi i produženje, ko je unutra, današnji ulazi.
 * Koristi je radnik, a admin preko "Recepcija" na svom pregledu ([onBack] tada vraća na admin).
 */
@Composable
fun StaffHome(
    onSignedOut: () -> Unit,
    onBack: (() -> Unit)? = null,
    vm: StaffViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(Tab.SCANNER) }
    val selected by vm.selected.collectAsStateWithLifecycle()
    val newMember by vm.newMember.collectAsStateWithLifecycle()
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    val tabs = Tab.entries.filter { it != Tab.INSIDE || gym?.settings?.has(GymOption.INSIDE_NOW) == true }
    if (tab !in tabs) tab = Tab.SCANNER
    val scan by vm.scan.collectAsStateWithLifecycle()
    // Ručni ulaz iz liste članova: rezultat se prikazuje na skeneru.
    LaunchedEffect(scan) { if (scan != ScanUi.Idle) tab = Tab.SCANNER }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { GymNavBar(tabs.map { it.item }, tabs.indexOf(tab)) { tab = tabs[it] } },
    ) { inner ->
        val modifier = Modifier.padding(inner)
        when (tab) {
            Tab.SCANNER -> ScannerTab(
                vm = vm,
                modifier = modifier,
                onManualEntry = { tab = Tab.MEMBERS },
                onExtend = { uid -> vm.select(uid) },
                onAddMember = { uid -> vm.findByUid(uid) },
            )
            Tab.MEMBERS -> MembersTab(vm, modifier, onSignedOut, onBack)
            Tab.INSIDE -> InsideTab(vm, modifier)
            Tab.TODAY -> TodayTab(vm, modifier)
        }
    }

    if (newMember.open) NewMemberSheet(vm)

    selected?.let { member ->
        MemberSheet(
            vm = vm,
            member = member,
            onDismiss = { vm.select(null) },
        )
    }
}

@Composable
private fun MembersTab(vm: StaffViewModel, modifier: Modifier, onSignedOut: () -> Unit, onBack: (() -> Unit)?) {
    val me by vm.me.collectAsStateWithLifecycle()
    val list by vm.memberList.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()

    LazyColumn(modifier.fillMaxSize(), contentPadding = listPadding) {
        item {
            ScreenHeader("Članovi", eyebrow = "Recepcija") {
                if (onBack != null) {
                    IconButton(onClick = onBack) { GymIcon(GymIcons.Dashboard, "Nazad na administraciju") }
                } else {
                    IconButton(onClick = { vm.signOut(onSignedOut) }) { GymIcon(GymIcons.Logout, "Odjavi se") }
                }
            }
            if (me?.canTakePayments == true) {
                GymButton("Dodaj člana", onClick = vm::startNewMember)
                Spacer(Modifier.height(12.dp))
            }
            GymTextField(query, vm::setQuery, "Ime, telefon ili broj člana")
            Spacer(Modifier.height(12.dp))
        }
        val l = list
        when {
            l == null -> item { LoadingBox(Modifier.height(200.dp)) }
            l.isEmpty() -> item { EmptyState(GymIcons.Group, if (query.isBlank()) "Još nema članova." else "Nema članova za \"$query\".") }
            else -> items(l, key = { it.uid }) { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(m.name)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOfNotNull(m.memberNo?.let { "#%05d".format(it) }, m.planName).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        m.isActive(now) -> StatusPill("do ${Fmt.shortDate(m.activeUntil!!)}", Tone.Ok)
                        m.activeUntil != null -> StatusPill("Istekla", Tone.Error)
                        else -> StatusPill("Nova", Tone.Warning)
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { vm.select(m.uid) }) { GymIcon(GymIcons.Card, "Otvori ${m.name}") }
                }
                HorizontalDivider(color = GymColors.OutlineVariant)
            }
        }
    }
}

@Composable
internal fun InsideTab(vm: StaffViewModel, modifier: Modifier) {
    val present by vm.present.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val window = CheckInRepository.PRESENCE_MINUTES * 60_000L
    val list = present?.filter { now - it.at < window }

    LazyColumn(modifier.fillMaxSize(), contentPadding = listPadding) {
        item {
            ScreenHeader("Trenutno unutra", eyebrow = "Recepcija")
            StatTile("${list?.size ?: 0}", "članova u teretani. Svako se računa 90 min od skeniranja, pa automatski izlazi s liste.", highlight = true)
            Spacer(Modifier.height(12.dp))
        }
        when {
            list == null -> item { LoadingBox(Modifier.height(200.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Inside, "Trenutno nema nikoga.") }
            else -> items(list, key = { it.id }) { c -> PresentRow(c, now, window) }
        }
    }
}

@Composable
fun PresentRow(c: CheckIn, now: Long, window: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(c.name)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull("Ušao/la ${Fmt.time(c.at)}", c.planName, c.staffName.takeIf { it.isNotBlank() }?.let { "skenirao/la $it" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${((window - (now - c.at)) / 60_000).coerceAtLeast(0)} min", style = MaterialTheme.typography.titleSmall, color = GymColors.Lime)
            Text("preostalo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = GymColors.OutlineVariant)
}

@Composable
private fun TodayTab(vm: StaffViewModel, modifier: Modifier) {
    val today by vm.today.collectAsStateWithLifecycle()
    val present by vm.present.collectAsStateWithLifecycle()
    val list = today ?: return LoadingBox(modifier)
    val denied = list.count { it.status == CheckInStatus.DENIED }

    LazyColumn(modifier.fillMaxSize(), contentPadding = listPadding) {
        item {
            ScreenHeader("Danas na ulazu", eyebrow = Fmt.today())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("${present?.size ?: 0}", "unutra", Modifier.weight(1f), highlight = true)
                StatTile("${list.size - denied}", "ulaza danas", Modifier.weight(1f))
                StatTile("$denied", "odbijena", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
        if (list.isEmpty()) item { EmptyState(GymIcons.Today, "Danas još nema skeniranja.") }
        items(list, key = { it.id }) { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.time(c.at), style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(56.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name.ifBlank { "Nepoznat kod" }, style = MaterialTheme.typography.titleSmall)
                    val note = c.reason ?: c.planName ?: if (c.manual) "Ručni unos" else ""
                    if (note.isNotBlank()) {
                        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                when (c.status) {
                    CheckInStatus.ALLOWED -> StatusPill("Ušao", Tone.Ok)
                    CheckInStatus.REPEAT -> StatusPill("Ponovo", Tone.Warning)
                    CheckInStatus.PENDING -> StatusPill("Čeka", Tone.Warning)
                    CheckInStatus.DENIED -> StatusPill("Odbijen", Tone.Error)
                }
            }
            HorizontalDivider(color = GymColors.OutlineVariant)
        }
    }
}
