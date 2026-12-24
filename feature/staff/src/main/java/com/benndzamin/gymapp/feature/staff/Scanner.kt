package com.benndzamin.gymapp.feature.staff

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.CheckInResult
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.designsystem.theme.SpaceGrotesk
import com.benndzamin.gymapp.core.domain.GymOption
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.delay

@Composable
internal fun ScannerTab(
    vm: StaffViewModel,
    modifier: Modifier,
    onManualEntry: () -> Unit,
    onExtend: (String) -> Unit,
    onAddMember: (String) -> Unit,
) {
    val me by vm.me.collectAsStateWithLifecycle()
    val gym by vm.currentGym.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val present by vm.present.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    LaunchedEffect(Unit) { if (!hasPermission) launcher.launch(Manifest.permission.CAMERA) }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            ScreenHeader("Skener ulaza", eyebrow = gym?.info?.name) {
                if (gym?.settings?.has(GymOption.INSIDE_NOW) == true) StatusPill("${present?.size ?: 0} unutra", Tone.Ok)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (hasPermission) {
                    CodeCamera(onCode = vm::onScanned, modifier = Modifier.fillMaxSize())
                    Box(
                        Modifier
                            .size(220.dp)
                            .border(3.dp, GymColors.Lime, RoundedCornerShape(28.dp)),
                    )
                    if (scan == ScanUi.Checking) CircularProgressIndicator(color = GymColors.Lime)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text("Skener treba dozvolu za kameru.", color = Color.White, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        GymButton("Dozvoli kameru", onClick = { launcher.launch(Manifest.permission.CAMERA) })
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Usmjeri kameru na kod člana.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            GymOutlinedButton("Pretraži članove", onClick = onManualEntry, icon = GymIcons.Search)
        }

        val s = scan
        if (s is ScanUi.Done) {
            ScanResultOverlay(
                result = s.result,
                onNext = vm::resetScan,
                onExtend = { uid ->
                    vm.resetScan()
                    onExtend(uid)
                },
                onAddMember = { uid ->
                    vm.resetScan()
                    onAddMember(uid)
                },
                canTakePayments = me?.canTakePayments == true,
            )
        }
    }
}

@Composable
internal fun CodeCamera(onCode: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val controller = remember { LifecycleCameraController(context) }

    DisposableEffect(lifecycleOwner) {
        val executor = ContextCompat.getMainExecutor(context)
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128).build(),
        )
        controller.setImageAnalysisAnalyzer(
            executor,
            MlKitAnalyzer(listOf(scanner), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, executor) { result ->
                result.getValue(scanner)?.firstNotNullOfOrNull { it.rawValue }?.let { currentOnCode(it) }
            },
        )
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.unbind()
            scanner.close()
        }
    }

    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                this.controller = controller
            }
        },
        modifier = modifier,
    )
}

/** Cijeli ekran u boji rezultata, da radnik ne mora čitati sitan tekst. */
@Composable
private fun ScanResultOverlay(
    result: CheckInResult,
    onNext: () -> Unit,
    onExtend: (String) -> Unit,
    onAddMember: (String) -> Unit,
    canTakePayments: Boolean,
) {
    val haptics = LocalHapticFeedback.current
    val (bg, fg, title) = when (result.status) {
        CheckInStatus.ALLOWED -> Triple(GymColors.Lime, GymColors.OnLime, "Ulaz dozvoljen")
        CheckInStatus.REPEAT -> Triple(GymColors.WarningContainer, GymColors.OnWarningContainer, "Ponovni ulaz")
        CheckInStatus.PENDING -> Triple(GymColors.WarningContainer, GymColors.OnWarningContainer, "Nema interneta")
        CheckInStatus.DENIED -> Triple(GymColors.ErrorContainer, GymColors.Error, "Ulaz odbijen")
    }

    LaunchedEffect(result) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(if (result.status == CheckInStatus.ALLOWED) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, 250)
            delay(400)
            tone.release()
        }
        // Samo čist "dozvoljen" se sam zatvara; upozorenje i odbijanje čekaju radnika.
        if (result.status == CheckInStatus.ALLOWED) {
            delay(3_000)
            onNext()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(bg)
            .safeDrawingPadding()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GymIcon(
            when (result.status) {
                CheckInStatus.ALLOWED -> GymIcons.Check
                CheckInStatus.DENIED -> GymIcons.Block
                else -> GymIcons.Warning
            },
            null,
            tint = fg,
            size = 72.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(title, color = fg, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 34.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        result.member?.let { m ->
            Avatar(m.name, size = 96.dp, highlight = result.status == CheckInStatus.DENIED)
            Spacer(Modifier.height(12.dp))
            Text(m.name, color = fg, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                listOfNotNull(
                    m.memberNo?.let { "ID #%05d".format(it) },
                    m.planName,
                    m.activeUntil?.let { "vrijedi do ${Fmt.date(it)}" },
                ).joinToString(" · "),
                color = fg,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        if (result.status == CheckInStatus.REPEAT && result.previousAt != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                "Već ušao/la u ${Fmt.time(result.previousAt!!)}",
                color = fg,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text("Ulaz je evidentiran. Provjeri da li je to ista osoba.", color = fg, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        } else if (result.reason != null) {
            Spacer(Modifier.height(16.dp))
            Text(result.reason!!, color = fg, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(32.dp))
        val member = result.member
        val newPerson = result.newPersonUid
        if (canTakePayments && newPerson != null) {
            GymButton("Dodaj člana", onClick = { onAddMember(newPerson) })
            Spacer(Modifier.height(10.dp))
        }
        if (canTakePayments && result.status == CheckInStatus.DENIED && member != null) {
            GymButton("Produži članarinu", onClick = { onExtend(member.uid) })
            Spacer(Modifier.height(10.dp))
        }
        GymCard(
            containerColor = Color.Black.copy(alpha = 0.15f),
            borderColor = Color.Transparent,
            onClick = onNext,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text(
                    if (result.status == CheckInStatus.ALLOWED) "Skeniraj sljedećeg (3 s)" else "Nazad na skener",
                    color = fg,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(1.dp))
            }
        }
    }
}
