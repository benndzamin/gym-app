package com.benndzamin.gymapp.feature.member

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.qr.Totp
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.QrCode
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.EntryCode
import kotlinx.coroutines.delay

@Composable
internal fun QrTab(vm: MemberViewModel, modifier: Modifier, onOpenGym: () -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val gym by vm.gym.collectAsStateWithLifecycle()
    val qr by vm.qrState.collectAsStateWithLifecycle()

    SecureBrightScreen()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L - now % 1_000L)
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(screenPadding),
    ) {
        Text(gym?.info?.name.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Zdravo, ${profile?.name.orEmpty().substringBefore(' ')}", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val p = profile
            when {
                p == null -> Unit
                p.isActive(now) -> StatusPill("Članarina aktivna · još ${p.daysLeft(now)} dana", Tone.Ok)
                p.activeUntil != null -> StatusPill("Članarina istekla", Tone.Error)
                else -> StatusPill("Čeka uplatu na recepciji", Tone.Warning)
            }
        }
        gym?.let { g ->
            val status = g.info.openStatus()
            Spacer(Modifier.height(8.dp))
            GymTextButton(status.text + " · radno vrijeme i adresa", onOpenGym)
        }
        Spacer(Modifier.height(12.dp))

        GymCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when (val s = qr) {
                    QrState.Loading -> Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GymColors.Lime)
                    }
                    is QrState.Error -> {
                        MessageBanner("QR kod nije spreman: ${s.message}", Tone.Error)
                        Spacer(Modifier.height(12.dp))
                        GymOutlinedButton("Pokušaj ponovo", onClick = { vm.loadSecret(forceNew = false) }, icon = GymIcons.Refresh)
                    }
                    is QrState.Ready -> {
                        val payload = remember(s, Totp.stepFor(now)) { EntryCode.qr(s.uid, Totp.code(s.secret, Totp.stepFor(now))) }
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        ) {
                            QrCode(payload, Modifier.padding(16.dp).fillMaxSize())
                        }
                        Spacer(Modifier.height(16.dp))
                        val left = Totp.secondsLeft(now)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                progress = { left / Totp.STEP_SECONDS.toFloat() },
                                modifier = Modifier.size(22.dp),
                                color = GymColors.Lime,
                                trackColor = GymColors.SurfaceHighest,
                                strokeWidth = 3.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Kod se mijenja za $left s", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                val p = profile
                if (p != null) {
                    Text(
                        listOfNotNull(p.memberNo?.let { "ID člana #%05d".format(it) }, p.planName).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GymColors.Surface)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GymIcon(GymIcons.Scanner, null, tint = GymColors.Lime)
            Spacer(Modifier.width(12.dp))
            Text(
                "Prinesi ekran skeneru na ulazu. Kod se stalno mijenja, pa screenshot ne vrijedi.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        GymTextButton("Kod ne prolazi? Napravi novi ključ", onClick = { vm.loadSecret(forceNew = true) })
        Text(
            "Novi ključ poništava kod na drugim telefonima.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
        )
    }
}

/** Dok je QR otvoren: zabrani snimke ekrana i pojačaj svjetlinu radi lakšeg skeniranja. */
@Composable
private fun SecureBrightScreen() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val previous = window.attributes.screenBrightness
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            window.attributes = window.attributes.apply { screenBrightness = previous }
        }
    }
}
