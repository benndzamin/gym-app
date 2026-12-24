package com.benndzamin.gymapp.feature.auth

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors

@Composable
private fun AuthScaffold(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) { content() }
}

@Composable
private fun Title(eyebrow: String?, title: String, subtitle: String) {
    if (eyebrow != null) {
        Text(
            eyebrow,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(32.dp))
    }
    Text(title, style = MaterialTheme.typography.displaySmall)
    Spacer(Modifier.height(8.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(28.dp))
}

@Composable
fun LoginScreen(
    onSignedIn: () -> Unit,
    onNeedsVerification: () -> Unit,
    onRegister: () -> Unit,
    onForgotPassword: () -> Unit,
    vm: LoginViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    AuthScaffold {
        Spacer(Modifier.height(24.dp))
        Title("GYM APP", "Prijavi se", "Izgled tvoje teretane učita se čim uđeš.")
        GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        GymTextField(password, { password = it }, "Lozinka", password = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            GymTextButton("Zaboravljena lozinka?", onForgotPassword)
        }
        state.error?.let {
            MessageBanner(it, Tone.Error)
            Spacer(Modifier.height(12.dp))
        }
        GymButton("Prijavi se", onClick = {
            vm.signIn(email, password) { result ->
                when (result) {
                    AuthResult.SignedIn -> onSignedIn()
                    AuthResult.NeedsVerification -> onNeedsVerification()
                }
            }
        }, loading = state.loading)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("Nemaš račun?", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            GymTextButton("Registruj se", onRegister)
        }
    }
}

@Composable
fun RegisterChoiceScreen(onMember: () -> Unit, onGymOwner: () -> Unit, onBackToLogin: () -> Unit) {
    AuthScaffold {
        Title(null, "Kako želiš koristiti aplikaciju?", "Oba računa su besplatna.")
        ChoiceCard("Ja sam član", "Članstvo dobijaš kad platiš na recepciji.", GymIcons.Person, onMember)
        Spacer(Modifier.height(12.dp))
        ChoiceCard("Imam teretanu", "Prijavljujem svoju teretanu na odobrenje.", GymIcons.Gym, onGymOwner)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("Već imaš račun?", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            GymTextButton("Prijavi se", onBackToLogin)
        }
    }
}

@Composable
private fun ChoiceCard(title: String, text: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    GymCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GymIcon(icon, null, tint = MaterialTheme.colorScheme.primary, size = 32.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun RegisterScreen(
    ownsGym: Boolean,
    onRegistered: () -> Unit,
    onBackToLogin: () -> Unit,
    vm: RegisterViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }

    AuthScaffold {
        Title(
            null,
            "Napravi račun",
            if (ownsGym) "Prvo tvoj račun, a zatim podaci o teretani." else "E-mail koristimo za potvrdu računa i za oporavak lozinke.",
        )
        GymTextField(name, { name = it }, "Ime i prezime")
        Spacer(Modifier.height(12.dp))
        GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        GymTextField(phone, { phone = it }, "Broj telefona", keyboardType = KeyboardType.Phone)
        Spacer(Modifier.height(12.dp))
        GymTextField(password, { password = it }, "Lozinka", supporting = "Najmanje 8 znakova, barem jedan broj", password = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = accepted,
                onCheckedChange = { accepted = it },
                colors = CheckboxDefaults.colors(checkedColor = GymColors.Lime, checkmarkColor = GymColors.OnLime),
            )
            Text("Prihvatam pravila i obradu podataka", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        state.error?.let {
            MessageBanner(it, Tone.Error)
            Spacer(Modifier.height(12.dp))
        }
        GymButton("Registruj se", onClick = { vm.register(name, email, phone, password, accepted, ownsGym, onRegistered) }, loading = state.loading)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("Već imaš račun?", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            GymTextButton("Prijavi se", onBackToLogin)
        }
    }
}

@Composable
fun VerifyEmailScreen(
    onVerified: () -> Unit,
    onSignedOut: () -> Unit,
    vm: VerifyEmailViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    AuthScaffold {
        Spacer(Modifier.height(24.dp))
        Title(null, "Potvrdi svoj e-mail", "Poslali smo link na ${vm.email}. Otvori ga i vrati se ovdje. Bez potvrde se ne možeš prijaviti.")
        MessageBanner("Nema e-maila? Provjeri folder Spam ili Promocije.", Tone.Neutral)
        Spacer(Modifier.height(16.dp))
        state.error?.let {
            MessageBanner(it, Tone.Error)
            Spacer(Modifier.height(12.dp))
        }
        state.info?.let {
            MessageBanner(it, Tone.Ok)
            Spacer(Modifier.height(12.dp))
        }
        GymButton("Potvrdio/la sam, nastavi", onClick = { vm.check(onVerified) }, loading = state.loading)
        Spacer(Modifier.height(12.dp))
        GymOutlinedButton("Pošalji ponovo", onClick = vm::resend)
        Spacer(Modifier.height(12.dp))
        GymTextButton("Pogrešan e-mail? Odjavi se", onClick = { vm.signOut(onSignedOut) })
    }
}

@Composable
fun ForgotPasswordScreen(onBack: () -> Unit, vm: ForgotPasswordViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sentTo by vm.sentTo.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }

    AuthScaffold {
        val target = sentTo
        if (target == null) {
            Title("OPORAVAK", "Zaboravljena lozinka", "Upiši e-mail s kojim si se registrovao/la. Poslat ćemo ti link za novu lozinku.")
            GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
            Spacer(Modifier.height(16.dp))
            state.error?.let {
                MessageBanner(it, Tone.Error)
                Spacer(Modifier.height(12.dp))
            }
            GymButton("Pošalji link", onClick = { vm.send(email) }, loading = state.loading)
            Spacer(Modifier.height(16.dp))
            MessageBanner(
                "Nemaš pristup e-mailu? Javi se na recepciju svoje teretane.",
                Tone.Neutral,
            )
        } else {
            Title("OPORAVAK", "Provjeri e-mail", "Ako račun postoji, link je poslan na $target. Otvori ga, postavi novu lozinku i vrati se na prijavu.")
            GymOutlinedButton("Pošalji ponovo", onClick = { vm.send(target) })
        }
        Spacer(Modifier.height(12.dp))
        GymTextButton("Nazad na prijavu", onBack)
    }
}

@Composable
fun ChangePasswordScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    vm: ChangePasswordViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }

    AuthScaffold {
        Title(null, "Nova lozinka", "Promijeni lozinku svog računa.")
        GymTextField(current, { current = it }, "Trenutna lozinka", password = true)
        Spacer(Modifier.height(12.dp))
        GymTextField(new, { new = it }, "Nova lozinka", password = true)
        Spacer(Modifier.height(12.dp))
        GymTextField(repeat, { repeat = it }, "Ponovi lozinku", password = true)
        Spacer(Modifier.height(12.dp))
        PasswordRule("Najmanje 8 znakova", new.length >= 8)
        PasswordRule("Barem jedan broj", new.any { it.isDigit() })
        PasswordRule("Lozinke se poklapaju", new.isNotEmpty() && new == repeat)
        Spacer(Modifier.height(16.dp))
        state.error?.let {
            MessageBanner(it, Tone.Error)
            Spacer(Modifier.height(12.dp))
        }
        GymButton("Sačuvaj lozinku", onClick = { vm.change(current, new, repeat, onDone) }, loading = state.loading)
        Spacer(Modifier.height(12.dp))
        GymTextButton("Nazad", onBack)
    }
}

@Composable
private fun PasswordRule(text: String, ok: Boolean) {
    Text(
        (if (ok) "✓ " else "• ") + text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (ok) FontWeight.SemiBold else FontWeight.Normal),
        color = if (ok) GymColors.Lime else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}
