package com.benndzamin.gymapp.feature.member

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymNavBar
import com.benndzamin.gymapp.core.designsystem.component.NavItem
import com.benndzamin.gymapp.core.domain.GymOption

private enum class Tab(val item: NavItem) {
    ENTRY(NavItem("Ulaz", GymIcons.Qr)),
    MEMBERSHIP(NavItem("Članarina", GymIcons.Card)),
    HISTORY(NavItem("Ulasci", GymIcons.History)),
    GYM(NavItem("Teretana", GymIcons.Gym)),
    PROFILE(NavItem("Profil", GymIcons.Person)),
}

internal val screenPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

/**
 * Početni ekran člana. Član vidi samo svoj QR, članarinu, ulaske, radno vrijeme i adresu.
 * Član NE vidi ko je u teretani.
 */
@Composable
fun MemberHome(
    versionName: String,
    onChangePassword: () -> Unit,
    onSignedOut: () -> Unit,
    vm: MemberViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(Tab.ENTRY) }
    val snackbar = remember { SnackbarHostState() }
    val gym by vm.gym.collectAsStateWithLifecycle()
    val tabs = Tab.entries.filter { it != Tab.HISTORY || gym?.settings?.has(GymOption.ENTRY_HISTORY) == true }
    // Opcija se može isključiti dok je kartica otvorena.
    if (tab !in tabs) tab = Tab.ENTRY
    val message by vm.message.collectAsStateWithLifecycle()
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
            Tab.ENTRY -> QrTab(vm, modifier, onOpenGym = { tab = Tab.GYM })
            Tab.MEMBERSHIP -> MembershipTab(vm, modifier)
            Tab.HISTORY -> HistoryTab(vm, modifier)
            Tab.GYM -> GymTab(vm, modifier)
            Tab.PROFILE -> ProfileTab(
                vm = vm,
                modifier = modifier,
                versionName = versionName,
                onChangePassword = onChangePassword,
                onSignedOut = onSignedOut,
            )
        }
    }
}
