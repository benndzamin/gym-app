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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymNavBar
import com.benndzamin.gymapp.core.designsystem.component.NavItem

private val tabs = listOf(
    NavItem("QR", GymIcons.Qr),
    NavItem("Članarina", GymIcons.Card),
    NavItem("Ulasci", GymIcons.History),
    NavItem("Teretana", GymIcons.Gym),
    NavItem("Profil", GymIcons.Person),
)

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
    onRoleChanged: (Role) -> Unit,
    vm: MemberViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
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
        bottomBar = { GymNavBar(tabs, tab) { tab = it } },
    ) { inner ->
        val modifier = Modifier.padding(inner)
        when (tab) {
            0 -> QrTab(vm, modifier, onOpenGym = { tab = 3 })
            1 -> MembershipTab(vm, modifier)
            2 -> HistoryTab(vm, modifier)
            3 -> GymTab(vm, modifier)
            else -> ProfileTab(
                vm = vm,
                modifier = modifier,
                versionName = versionName,
                onChangePassword = onChangePassword,
                onSignedOut = onSignedOut,
                onRoleChanged = onRoleChanged,
            )
        }
    }
}
