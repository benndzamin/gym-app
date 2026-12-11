package com.benndzamin.gymapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.designsystem.theme.GymTheme
import com.benndzamin.gymapp.feature.admin.AdminHome
import com.benndzamin.gymapp.feature.auth.ChangePasswordScreen
import com.benndzamin.gymapp.feature.auth.ForgotPasswordScreen
import com.benndzamin.gymapp.feature.auth.LoginScreen
import com.benndzamin.gymapp.feature.auth.RegisterScreen
import com.benndzamin.gymapp.feature.auth.VerifyEmailScreen
import com.benndzamin.gymapp.feature.member.MemberHome
import com.benndzamin.gymapp.feature.staff.StaffHome
import com.google.firebase.FirebaseApp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Bez google-services.json Firebase nije podešen: pokaži uputstvo umjesto pada aplikacije.
        if (FirebaseApp.getApps(this).isEmpty()) {
            setContent { GymTheme { FirebaseMissingScreen() } }
            return
        }

        setContent {
            GymTheme {
                val root: RootViewModel = hiltViewModel()
                val start by root.start.collectAsStateWithLifecycle()
                splash.setKeepOnScreenCondition { root.start.value == null }
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    start?.let { GymNavHost(startDestination = it, root = root) }
                }
            }
        }
    }
}

@Composable
private fun GymNavHost(startDestination: String, root: RootViewModel) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()

    fun goHome(role: Role) {
        scope.launch {
            val target = if (root.mustChangePassword()) Routes.FORCE_PASSWORD else Routes.home(role)
            nav.resetTo(target)
        }
    }

    val signedOut = { nav.resetTo(Routes.LOGIN) }

    LaunchedEffect(Unit) {
        root.refreshRole { role -> nav.resetTo(Routes.home(role)) }
    }

    NavHost(navController = nav, startDestination = startDestination) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onSignedIn = ::goHome,
                onNeedsVerification = { nav.resetTo(Routes.VERIFY) },
                onRegister = { nav.navigate(Routes.REGISTER) },
                onForgotPassword = { nav.navigate(Routes.FORGOT) },
            )
        }
        composable(Routes.REGISTER) {
            RegisterScreen(
                onRegistered = { nav.resetTo(Routes.VERIFY) },
                onBackToLogin = { nav.popBackStack() },
            )
        }
        composable(Routes.VERIFY) {
            VerifyEmailScreen(onVerified = ::goHome, onSignedOut = signedOut)
        }
        composable(Routes.FORGOT) {
            ForgotPasswordScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.CHANGE_PASSWORD) {
            ChangePasswordScreen(forced = false, onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() })
        }
        composable(Routes.FORCE_PASSWORD) {
            ChangePasswordScreen(
                forced = true,
                onDone = { scope.launch { nav.resetTo(Routes.home(root.currentRole())) } },
                onBack = null,
            )
        }
        composable(Routes.MEMBER) {
            MemberHome(
                versionName = BuildConfig.VERSION_NAME,
                onChangePassword = { nav.navigate(Routes.CHANGE_PASSWORD) },
                onSignedOut = signedOut,
                onRoleChanged = { role -> nav.resetTo(Routes.home(role)) },
            )
        }
        composable(Routes.STAFF) {
            StaffHome(onSignedOut = signedOut)
        }
        composable(Routes.RECEPTION) {
            StaffHome(onSignedOut = signedOut, onBack = { nav.popBackStack() })
        }
        composable(Routes.ADMIN) {
            AdminHome(
                onOpenReception = { nav.navigate(Routes.RECEPTION) },
                onChangePassword = { nav.navigate(Routes.CHANGE_PASSWORD) },
                onSignedOut = signedOut,
            )
        }
    }
}

/** Očisti historiju i otvori [route] (npr. nakon prijave ili odjave, da "nazad" ne vraća na staro). */
private fun NavHostController.resetTo(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
private fun FirebaseMissingScreen() {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            Text("Firebase nije podešen", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Dodaj google-services.json u folder app/ i ponovo pokreni aplikaciju. Koraci su u README.md.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
