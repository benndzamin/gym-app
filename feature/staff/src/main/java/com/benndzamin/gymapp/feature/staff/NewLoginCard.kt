package com.benndzamin.gymapp.feature.staff

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.benndzamin.gymapp.core.data.repo.NewLogin
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel

/** Podaci za prvu prijavu novog člana. Lozinka se nigdje ne čuva, pa se vidi samo ovdje. */
@Composable
fun NewLoginCard(login: NewLogin) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        SectionLabel("Podaci za prijavu")
        InfoRow("E-mail", login.email)
        InfoRow("Lozinka", login.password)
        Text(
            "Predaj ih članu sada, jer se lozinka više neće prikazati. Ne mora potvrđivati e-mail, a lozinku može promijeniti u Profilu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        GymOutlinedButton("Pošalji članu", onClick = { context.share(login) }, icon = GymIcons.Mail)
    }
}

private fun Context.share(login: NewLogin) {
    val text = "Tvoj račun za aplikaciju teretane\nE-mail: ${login.email}\nLozinka: ${login.password}\nLozinku promijeni u Profilu nakon prve prijave."
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, "Pošalji članu"))
    } catch (_: ActivityNotFoundException) {
        // Uređaj nema nijednu aplikaciju za slanje. Podaci su i dalje na ekranu.
    }
}
