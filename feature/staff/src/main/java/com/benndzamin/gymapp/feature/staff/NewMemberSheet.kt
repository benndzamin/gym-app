package com.benndzamin.gymapp.feature.staff

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.Person
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.membershipPeriod

/** Dodavanje člana: nađi osobu (lični kod ili e-mail), pa upiši prvu uplatu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewMemberSheet(vm: StaffViewModel) {
    val ui by vm.newMember.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = vm::closeNewMember,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GymColors.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            val person = ui.person
            val paidUntil = ui.paidUntil
            when {
                person == null && ui.writing -> WriteMember(vm, ui)
                person == null -> FindPerson(vm, ui)
                paidUntil == null -> FirstPayment(vm, ui, person)
                else -> {
                    Text("Uplata je upisana", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))
                    MessageBanner("${person.name} je sada član do ${Fmt.date(paidUntil)}" + if (ui.login == null) " Teretana se pojavila na telefonu člana." else "", Tone.Ok)
                    ui.login?.let { NewLoginCard(it) }
                    Spacer(Modifier.height(16.dp))
                    GymButton("Gotovo", onClick = vm::closeNewMember)
                }
            }
        }
    }
}

@Composable
private fun FindPerson(vm: StaffViewModel, ui: NewMemberUi) {
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }

    Text("Dodaj člana", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Skeniraj lični kod iz aplikacije člana.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    if (hasPermission) {
        Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
            CodeCamera(onCode = vm::findByCode, modifier = Modifier.fillMaxSize())
        }
    } else {
        GymOutlinedButton("Dozvoli kameru", onClick = { launcher.launch(Manifest.permission.CAMERA) })
    }
    SectionLabel("Ili upiši e-mail člana")
    GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
    Spacer(Modifier.height(8.dp))
    ui.error?.let {
        MessageBanner(it, Tone.Error)
        Spacer(Modifier.height(8.dp))
    }
    GymButton("Pronađi člana", onClick = { vm.findByEmail(email) }, enabled = email.contains("@"), loading = ui.loading)
    SectionLabel("Član nema račun?")
    GymOutlinedButton("Napravi mu račun", onClick = vm::writeNewMember, enabled = !ui.loading, icon = GymIcons.Add)
}

@Composable
private fun WriteMember(vm: StaffViewModel, ui: NewMemberUi) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    Text("Novi član", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Račun radi odmah, bez potvrde e-maila. Provjeri da je e-mail tačan, jer na njega stiže nova lozinka ako je član zaboravi.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    GymTextField(name, { name = it }, "Ime i prezime")
    Spacer(Modifier.height(8.dp))
    GymTextField(email, { email = it }, "E-mail", keyboardType = KeyboardType.Email)
    Spacer(Modifier.height(8.dp))
    GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
    ui.error?.let {
        Spacer(Modifier.height(8.dp))
        MessageBanner(it, Tone.Error)
    }
    Spacer(Modifier.height(12.dp))
    GymButton(
        "Dalje na članarinu",
        onClick = { vm.submitNewMember(name, email, phone) },
        enabled = name.trim().length >= 3 && email.contains("@"),
        loading = ui.loading,
    )
}

@Composable
private fun FirstPayment(vm: StaffViewModel, ui: NewMemberUi, person: Person) {
    val plans by vm.plans.collectAsStateWithLifecycle()
    var planId by rememberSaveable(person.email) { mutableStateOf<String?>(null) }
    var method by rememberSaveable(person.email) { mutableStateOf("cash") }
    val plan = plans.firstOrNull { it.id == planId }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(person.name, size = 56.dp, highlight = true)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(person.name, style = MaterialTheme.typography.titleLarge)
            Text(
                listOf(person.email, person.phone).filter { it.isNotBlank() }.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    MessageBanner("Još nije član. Postaje član kad potvrdiš uplatu.", Tone.Warning)
    SectionLabel("Članarina")
    PlanPicker(plans, planId, { planId = it }, method, { method = it })
    if (plan != null) {
        InfoRow("Važi do", Fmt.date(membershipPeriod(System.currentTimeMillis(), null, plan.days).last))
    }
    ui.error?.let {
        Spacer(Modifier.height(8.dp))
        MessageBanner(it, Tone.Error)
    }
    Spacer(Modifier.height(12.dp))
    GymButton(
        text = if (plan != null) "Potvrdi uplatu ${Fmt.km(plan.price)}" else "Odaberi članarinu",
        onClick = { plan?.let { vm.recordFirstPayment(it.id, method) } },
        enabled = plan != null,
        loading = ui.loading,
    )
}
