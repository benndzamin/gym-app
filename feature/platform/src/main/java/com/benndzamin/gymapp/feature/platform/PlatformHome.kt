package com.benndzamin.gymapp.feature.platform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymNavBar
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.NavItem
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.GymPackage

private enum class Tab(val item: NavItem) {
    GYMS(NavItem("Teretane", GymIcons.Gym)),
    PEOPLE(NavItem("Klijenti", GymIcons.Group)),
    PACKAGES(NavItem("Paketi", GymIcons.Sell)),
    PROFILE(NavItem("Profil", GymIcons.Person)),
}

internal val platformPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

/** Glavni admin: sve teretane, svi klijenti, paketi i historija radnji. */
@Composable
fun PlatformHome(onChangePassword: () -> Unit, onSignedOut: () -> Unit, vm: PlatformViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf(Tab.GYMS) }
    val saved = rememberSaveableStateHolder()
    val openPerson by vm.openPersonUid.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val notice by vm.notice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it.text)
            vm.clearNotice()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { GymNavBar(Tab.entries.map { it.item }, tab.ordinal) {
            tab = Tab.entries[it]
            // Dodir na Teretane uvijek vodi na listu svih teretana.
            if (tab == Tab.GYMS) vm.closeGym()
            vm.closePerson()
        } },
    ) { inner ->
        val modifier = Modifier.padding(inner)
        val uid = openPerson
        // Lista ispod profila pamti gdje je stala, pa "nazad" vraća na isto mjesto.
        saved.SaveableStateProvider(if (uid != null) "profile-$uid" else tab.name) {
            when {
                uid != null -> ProfileScreen(vm, modifier)
                tab == Tab.GYMS -> GymsTab(vm, modifier)
                tab == Tab.PEOPLE -> PeopleTab(vm, modifier)
                tab == Tab.PACKAGES -> PackagesTab(vm, modifier)
                else -> ProfileTab(vm, modifier, onChangePassword, onSignedOut)
            }
        }
    }
}

@Composable
private fun ProfileTab(vm: PlatformViewModel, modifier: Modifier, onChangePassword: () -> Unit, onSignedOut: () -> Unit) {
    val log by vm.auditLog.collectAsStateWithLifecycle()
    LazyColumn(modifier.fillMaxSize(), contentPadding = platformPadding) {
        item {
            ScreenHeader("Profil", eyebrow = "Glavni admin")
            Text(vm.email, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            GymOutlinedButton("Promijeni lozinku", onClick = onChangePassword, icon = GymIcons.Lock)
            Spacer(Modifier.height(8.dp))
            GymOutlinedButton("Odjavi se", onClick = { vm.signOut(onSignedOut) }, icon = GymIcons.Logout)
            SectionLabel("Historija radnji")
            if (log?.isEmpty() == true) {
                Text("Još nema radnji.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(log.orEmpty(), key = { it.id }) { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(entry.text, style = MaterialTheme.typography.bodyMedium)
                entry.at?.let {
                    Text(
                        "${Fmt.date(it)} u ${Fmt.time(it)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Prozor odozdo. Greška se pokazuje u njemu, jer je poruka na dnu ekrana ispod prozora. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlatformSheet(vm: PlatformViewModel, title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val notice by vm.notice.collectAsStateWithLifecycle()
    // Poruka o prethodnoj radnji ne pripada novom prozoru.
    LaunchedEffect(Unit) { vm.clearNotice() }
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
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            notice?.let {
                Spacer(Modifier.height(8.dp))
                MessageBanner(it.text, if (it.isError) Tone.Error else Tone.Ok)
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun PackageChips(selected: GymPackage, onSelect: (GymPackage) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GymPackage.entries.forEach { pkg ->
            FilterChip(
                selected = pkg == selected,
                onClick = { onSelect(pkg) },
                label = { Text(pkg.label) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GymColors.Lime, selectedLabelColor = GymColors.OnLime),
            )
        }
    }
}
