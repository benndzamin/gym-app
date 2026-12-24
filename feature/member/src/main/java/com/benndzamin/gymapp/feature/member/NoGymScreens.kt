package com.benndzamin.gymapp.feature.member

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.GymRequest
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.QrCode
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.domain.EntryCode
import com.benndzamin.gymapp.core.domain.HomeScreen

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) { content() }
}

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.displaySmall)
    Spacer(Modifier.height(8.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(20.dp))
}

/**
 * Sve što osoba bez teretane može vidjeti. Kad joj osoblje upiše uplatu ili glavni admin odobri
 * teretanu, aplikacija sama otvori pravi ekran.
 */
@Composable
fun NoGymHome(onSignedOut: () -> Unit, vm: NoGymViewModel = hiltViewModel()) {
    val account by vm.account.collectAsStateWithLifecycle()
    val request by vm.request.collectAsStateWithLifecycle()
    val signOut = { vm.signOut(onSignedOut) }
    val a = account ?: return LoadingBox()

    when {
        request.open -> RequestForm(a.request, request, vm)
        a.screen == HomeScreen.REQUEST_PENDING -> RequestPending(a.request!!, vm::openRequest, signOut)
        a.screen == HomeScreen.REQUEST_REJECTED -> RequestRejected(a.request!!, vm::openRequest, signOut)
        else -> NotAMember(a.person, vm::openRequest, signOut)
    }
}

@Composable
internal fun NotAMember(person: Person, onOwnGym: () -> Unit, onSignOut: () -> Unit) {
    Page {
        PageTitle("Nisi član nijedne teretane", "Teretana se pojavi sama čim ti upišu uplatu.")
        GymCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(color = Color.White, shape = RoundedCornerShape(20.dp), modifier = Modifier.size(220.dp)) {
                    // Lični kod samo kaže ko si. Ulaz otvara tek kod koji dobiješ uz članarinu.
                    QrCode(EntryCode.qr(person.uid, "00000000"), Modifier.padding(14.dp).fillMaxSize(), "Tvoj lični kod")
                }
                Spacer(Modifier.height(12.dp))
                Text(person.name, style = MaterialTheme.typography.titleLarge)
                Text(person.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        listOf("Dođi na recepciju svoje teretane.", "Pokaži ovaj kod i plati članarinu.", "Ovdje se otvori tvoja teretana.")
            .forEachIndexed { i, step ->
                Row(Modifier.padding(vertical = 6.dp)) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(24.dp))
                    Text(step, style = MaterialTheme.typography.bodyLarge)
                }
            }
        Spacer(Modifier.height(20.dp))
        GymOutlinedButton("Imam teretanu", onClick = onOwnGym, icon = GymIcons.Gym)
        SignOutLink(onSignOut)
    }
}

@Composable
internal fun RequestForm(previous: GymRequest?, ui: RequestUi, vm: NoGymViewModel) {
    var name by rememberSaveable { mutableStateOf(previous?.gymName.orEmpty()) }
    var city by rememberSaveable { mutableStateOf(previous?.city.orEmpty()) }
    var address by rememberSaveable { mutableStateOf(previous?.address.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(previous?.phone.orEmpty()) }
    var companyId by rememberSaveable { mutableStateOf(previous?.companyId.orEmpty()) }
    Page {
        PageTitle("Prijavi teretanu", "Prijavu pregledamo i javimo ti u aplikaciji.")
        GymTextField(name, { name = it }, "Naziv teretane")
        Spacer(Modifier.height(10.dp))
        GymTextField(city, { city = it }, "Grad")
        Spacer(Modifier.height(10.dp))
        GymTextField(address, { address = it }, "Adresa")
        Spacer(Modifier.height(10.dp))
        GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
        Spacer(Modifier.height(10.dp))
        GymTextField(companyId, { companyId = it }, "ID broj firme", supporting = "Nije obavezno, ali ubrzava odobrenje", keyboardType = KeyboardType.Number)
        Spacer(Modifier.height(16.dp))
        ui.error?.let {
            MessageBanner(it, Tone.Error)
            Spacer(Modifier.height(12.dp))
        }
        GymButton("Pošalji prijavu", onClick = { vm.submit(name, city, address, phone, companyId) }, loading = ui.loading)
        Spacer(Modifier.height(8.dp))
        GymTextButton("Odustani", onClick = vm::closeRequest)
    }
}

@Composable
internal fun RequestPending(request: GymRequest, onEdit: () -> Unit, onSignOut: () -> Unit) {
    Page {
        BigIcon(GymIcons.Schedule)
        PageTitle("Prijava čeka odobrenje", "Kad bude odobrena, ovdje se sama otvori tvoja teretana.")
        GymCard {
            Column {
                InfoRow("Teretana", request.gymName)
                InfoRow("Grad", request.city)
                InfoRow("Telefon", request.phone)
                request.createdAt?.let { InfoRow("Poslano", Fmt.date(it)) }
            }
        }
        Spacer(Modifier.height(16.dp))
        GymOutlinedButton("Ispravi podatke", onClick = onEdit, icon = GymIcons.Edit)
        SignOutLink(onSignOut)
    }
}

@Composable
internal fun RequestRejected(request: GymRequest, onRetry: () -> Unit, onSignOut: () -> Unit) {
    Page {
        BigIcon(GymIcons.Block)
        PageTitle("Prijava nije odobrena", "Ispravi podatke i pošalji ponovo.")
        request.reason?.takeIf { it.isNotBlank() }?.let {
            MessageBanner("Razlog: $it", Tone.Warning)
            Spacer(Modifier.height(16.dp))
        }
        GymButton("Ispravi i pošalji ponovo", onClick = onRetry)
        SignOutLink(onSignOut)
    }
}

/** Prvi ekran nakon prve uplate. */
@Composable
fun JoinedGymScreen(gymName: String, onContinue: () -> Unit) {
    Page {
        BigIcon(GymIcons.Check)
        PageTitle("Sada si član teretane $gymName", "Recepcija je upisala tvoju uplatu.")
        GymButton("Pokaži kod za ulaz", onClick = onContinue)
    }
}

/** Blokiran račun ili blokirana teretana. */
@Composable
fun BlockedScreen(gymBlocked: Boolean, onSignedOut: () -> Unit, vm: NoGymViewModel = hiltViewModel()) {
    Page {
        BigIcon(GymIcons.Lock)
        if (gymBlocked) {
            PageTitle("Teretana je privremeno isključena", "Podaci i članarine su sačuvani. Za više informacija javi se teretani.")
        } else {
            PageTitle("Račun je blokiran", "Ako misliš da je greška, javi se svojoj teretani.")
        }
        SignOutLink { vm.signOut(onSignedOut) }
    }
}

@Composable
private fun BigIcon(@DrawableRes icon: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GymIcon(icon, null, tint = MaterialTheme.colorScheme.primary, size = 88.dp)
    }
}

@Composable
private fun SignOutLink(onSignOut: () -> Unit) {
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { GymTextButton("Odjavi se", onSignOut) }
}
