package com.benndzamin.gymapp.feature.member

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcon
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatTile
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

// ---------------- Članarina ----------------

@Composable
internal fun MembershipTab(vm: MemberViewModel, modifier: Modifier) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val payments by vm.memberships.collectAsStateWithLifecycle()
    val p = profile ?: return LoadingBox(modifier)
    val last = payments?.firstOrNull()
    val now = System.currentTimeMillis()

    LazyColumn(modifier.fillMaxSize(), contentPadding = screenPadding) {
        item { ScreenHeader("Članarina") }
        item {
            GymCard {
                Column {
                    Text("Trenutni paket", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.planName ?: "Nema aktivne članarine", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        when {
                            p.isActive(now) -> StatusPill("Aktivna", Tone.Ok)
                            p.activeUntil != null -> StatusPill("Istekla", Tone.Error)
                            else -> StatusPill("Čeka uplatu", Tone.Warning)
                        }
                    }
                    if (p.activeUntil != null) {
                        Spacer(Modifier.height(16.dp))
                        val total = (last?.days ?: 30).coerceAtLeast(1)
                        val leftDays = p.daysLeft(now)
                        InfoRow("Preostalo", "$leftDays od $total dana")
                        LinearProgressIndicator(
                            progress = { (leftDays.toFloat() / total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            color = GymColors.Lime,
                            trackColor = GymColors.SurfaceHighest,
                        )
                        InfoRow("Vrijedi do", Fmt.date(p.activeUntil!!))
                        last?.let { InfoRow("Cijena", Fmt.km(it.price)) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            MessageBanner("Produženje se plaća na recepciji. Radnik evidentira uplatu i članarina se odmah produži.", Tone.Neutral)
        }
        item { SectionLabel("Historija uplata") }
        val list = payments
        when {
            list == null -> item { LoadingBox(Modifier.height(120.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Card, "Još nema uplata.") }
            else -> items(list, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.planName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${Fmt.date(m.createdAt ?: m.from)} · ${m.createdByName.ifBlank { "recepcija" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(Fmt.km(m.price), style = MaterialTheme.typography.titleSmall)
                }
                HorizontalDivider(color = GymColors.OutlineVariant)
            }
        }
    }
}

// ---------------- Ulasci ----------------

@Composable
internal fun HistoryTab(vm: MemberViewModel, modifier: Modifier) {
    val all by vm.checkIns.collectAsStateWithLifecycle()
    val list = all?.filter { it.status != CheckInStatus.DENIED } ?: return LoadingBox(modifier)
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val week = WeekFields.of(Locale.forLanguageTag("bs-BA"))
    val dates = list.map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
    val thisMonth = dates.count { it.year == today.year && it.month == today.month }
    val thisWeek = dates.count {
        it.get(week.weekOfWeekBasedYear()) == today.get(week.weekOfWeekBasedYear()) && it.year == today.year
    }
    val monthFmt = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("bs-BA"))
    val dayFmt = DateTimeFormatter.ofPattern("EEE", Locale.forLanguageTag("bs-BA"))
    val grouped = list.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().withDayOfMonth(1) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = screenPadding) {
        item { ScreenHeader("Historija ulazaka") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("$thisMonth", "ovaj mjesec", Modifier.weight(1f), highlight = true)
                StatTile("$thisWeek", "ove sedmice", Modifier.weight(1f))
                StatTile("${list.size}", "ukupno", Modifier.weight(1f))
            }
        }
        if (list.isEmpty()) {
            item { EmptyState(GymIcons.History, "Još nema ulazaka. Tvoj prvi sken na ulazu pojavit će se ovdje.") }
        }
        grouped.forEach { (month, entries) ->
            item(key = month.toString()) {
                SectionLabel(month.format(monthFmt).replaceFirstChar { it.uppercase() })
            }
            items(entries, key = { it.id }) { e ->
                val date = Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleLarge)
                        Text(date.format(dayFmt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Glavni ulaz", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(Fmt.time(e.at), style = MaterialTheme.typography.titleSmall)
                }
                HorizontalDivider(color = GymColors.OutlineVariant)
            }
        }
    }
}

// ---------------- Teretana ----------------

@Composable
internal fun GymTab(vm: MemberViewModel, modifier: Modifier) {
    val info by vm.gymInfo.collectAsStateWithLifecycle()
    val gym = info ?: return LoadingBox(modifier)
    val context = LocalContext.current
    val status = gym.openStatus()
    val todayIdx = todayIndex()

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding)) {
        ScreenHeader(gym.name, eyebrow = "Teretana")
        GymCard(containerColor = if (status.open) GymColors.LimeContainer else GymColors.Surface) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GymIcon(GymIcons.Schedule, null, tint = if (status.open) GymColors.Lime else GymColors.OnSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(if (status.open) "Otvoreno sada" else "Zatvoreno", style = MaterialTheme.typography.titleMedium)
                    Text(status.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionLabel("Radno vrijeme")
        GymCard {
            Column {
                gym.hours.forEachIndexed { i, h ->
                    val label = if (i == todayIdx) "${h.day} (danas)" else h.day
                    InfoRow(
                        label,
                        if (h.closed) "Zatvoreno" else "${h.open} – ${h.close}",
                        valueColor = if (i == todayIdx) GymColors.Lime else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (gym.note.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            MessageBanner(gym.note, Tone.Warning)
        }
        SectionLabel("Adresa i kontakt")
        GymCard {
            Column {
                Text(gym.address.ifBlank { "Adresa još nije unesena" }, style = MaterialTheme.typography.titleMedium)
                if (gym.city.isNotBlank() || gym.phone.isNotBlank()) {
                    Text(
                        listOf(gym.city, gym.phone.takeIf { it.isNotBlank() }?.let { "tel. $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GymOutlinedButton(
                        "Mape",
                        onClick = {
                            val q = Uri.encode("${gym.address}, ${gym.city}")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))) }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = gym.address.isNotBlank(),
                        icon = GymIcons.Location,
                    )
                    GymOutlinedButton(
                        "Pozovi",
                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${gym.phone}"))) } },
                        modifier = Modifier.weight(1f),
                        enabled = gym.phone.isNotBlank(),
                        icon = GymIcons.Call,
                    )
                }
            }
        }
    }
}

// ---------------- Profil ----------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProfileTab(
    vm: MemberViewModel,
    modifier: Modifier,
    versionName: String,
    onChangePassword: () -> Unit,
    onSignedOut: () -> Unit,
    onRoleChanged: (Role) -> Unit,
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val p = profile ?: return LoadingBox(modifier)
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(p.name) { mutableStateOf(p.name) }
    var phone by rememberSaveable(p.phone) { mutableStateOf(p.phone) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.name, size = 64.dp, highlight = true)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull(
                        p.createdAt?.let { "Član od ${Fmt.date(it)}" },
                        p.memberNo?.let { "ID #%05d".format(it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SectionLabel("Podaci")
        GymCard {
            Column {
                if (editing) {
                    GymTextField(name, { name = it }, "Ime i prezime")
                    Spacer(Modifier.height(8.dp))
                    GymTextField(phone, { phone = it }, "Telefon")
                    Spacer(Modifier.height(12.dp))
                    GymButton("Sačuvaj", onClick = {
                        vm.updateProfile(name, phone)
                        editing = false
                    })
                } else {
                    InfoRow("E-mail", p.email)
                    InfoRow("Telefon", p.phone.ifBlank { "—" })
                    Spacer(Modifier.height(8.dp))
                    GymOutlinedButton("Uredi podatke", onClick = { editing = true }, icon = GymIcons.Edit)
                }
            }
        }
        SectionLabel("Račun")
        GymOutlinedButton("Promijeni lozinku", onClick = onChangePassword, icon = GymIcons.Lock)
        Spacer(Modifier.height(10.dp))
        GymOutlinedButton("Odjavi se", onClick = { vm.signOut(onSignedOut) }, icon = GymIcons.Logout)
        Spacer(Modifier.height(24.dp))
        // Dugi pritisak na verziju: prvo podešavanje administratora (vidi README).
        Text(
            "Verzija $versionName",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = {}, onLongClick = { vm.bootstrapAdmin(onRoleChanged) })
                .padding(vertical = 12.dp),
        )
    }
}
