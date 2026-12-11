package com.benndzamin.gymapp.feature.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.CheckInStatus
import com.benndzamin.gymapp.core.data.model.GymInfo
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.data.model.Role
import com.benndzamin.gymapp.core.data.repo.CheckInRepository
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.EmptyState
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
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
import java.util.Locale

// ---------------- Radnici ----------------

@Composable
internal fun WorkersTab(vm: AdminViewModel, modifier: Modifier) {
    val staff by vm.staff.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }

    LazyColumn(modifier.fillMaxSize(), contentPadding = adminPadding) {
        item {
            ScreenHeader("Radnici")
            MessageBanner(
                "Radnik može skenirati ulaz, tražiti članove i produžavati članarine. Cijene i radnike mijenja samo administrator.",
                Tone.Neutral,
            )
            SectionLabel("Dodaj radnika")
            Text(
                "Radnik se prvo registruje u aplikaciji. Zatim ovdje upiši njegov e-mail.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            GymTextField(email, { email = it }, "E-mail radnika", keyboardType = KeyboardType.Email)
            Spacer(Modifier.height(8.dp))
            GymButton("Postavi kao radnika", onClick = {
                vm.addStaff(email)
                email = ""
            }, enabled = email.contains("@"), loading = busy)
            SectionLabel("Tim")
        }
        val list = staff
        when {
            list == null -> item { LoadingBox(Modifier.height(160.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Badge, "Još nema radnika.") }
            else -> items(list, key = { it.uid }) { w ->
                GymCard(contentPadding = PaddingValues(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(w.name, highlight = w.role == Role.ADMIN)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(w.name, style = MaterialTheme.typography.titleSmall)
                            Text(w.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (w.role == Role.ADMIN) {
                            StatusPill("Admin", Tone.Ok)
                        } else {
                            TextButton(onClick = { vm.setRole(w, Role.MEMBER) }) { Text("Ukloni", color = GymColors.Error) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Vrste članarina ----------------

@Composable
internal fun PlansTab(vm: AdminViewModel, modifier: Modifier) {
    val plans by vm.plans.collectAsStateWithLifecycle()
    val members by vm.memberList.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Plan?>(null) }
    val now = System.currentTimeMillis()

    LazyColumn(modifier.fillMaxSize(), contentPadding = adminPadding) {
        item {
            ScreenHeader("Vrste članarina")
            GymButton("Dodaj vrstu članarine", onClick = { editing = Plan("", "", 0.0, 30) })
            Spacer(Modifier.height(12.dp))
        }
        val list = plans
        when {
            list == null -> item { LoadingBox(Modifier.height(160.dp)) }
            list.isEmpty() -> item { EmptyState(GymIcons.Sell, "Dodaj prvu članarinu, npr. Mjesečna (30 dana) i Godišnja (365 dana).") }
            else -> items(list, key = { it.id }) { p ->
                val count = members.orEmpty().count { it.isActive(now) && it.planName == p.name }
                GymCard(onClick = { editing = p }, modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${p.days} dana" + (p.description.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text("$count aktivnih članova", style = MaterialTheme.typography.bodySmall, color = GymColors.Lime)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.km(p.price), style = MaterialTheme.typography.titleLarge)
                            if (!p.active) StatusPill("Neaktivna", Tone.Neutral)
                        }
                    }
                }
            }
        }
    }

    editing?.let { plan ->
        PlanDialog(plan, onDismiss = { editing = null }, onSave = {
            vm.savePlan(it)
            editing = null
        })
    }
}

@Composable
private fun PlanDialog(plan: Plan, onDismiss: () -> Unit, onSave: (Plan) -> Unit) {
    var name by remember { mutableStateOf(plan.name) }
    var price by remember { mutableStateOf(if (plan.price == 0.0) "" else plan.price.toString().removeSuffix(".0")) }
    var days by remember { mutableStateOf(plan.days.toString()) }
    var description by remember { mutableStateOf(plan.description) }
    var active by remember { mutableStateOf(plan.active) }
    val priceValue = price.replace(',', '.').toDoubleOrNull()
    val daysValue = days.toIntOrNull()
    val valid = name.isNotBlank() && priceValue != null && priceValue >= 0 && daysValue != null && daysValue > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (plan.id.isBlank()) "Nova članarina" else "Uredi članarinu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GymTextField(name, { name = it }, "Naziv")
                GymTextField(price, { price = it }, "Cijena (KM)", keyboardType = KeyboardType.Decimal)
                GymTextField(days, { days = it }, "Trajanje (dana)", keyboardType = KeyboardType.Number)
                GymTextField(description, { description = it }, "Opis (npr. neograničen ulaz)")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktivna (nudi se pri uplati)", modifier = Modifier.weight(1f))
                    Switch(
                        checked = active,
                        onCheckedChange = { active = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = GymColors.Lime, checkedThumbColor = GymColors.OnLime),
                    )
                }
                Text(
                    "Nova cijena važi za nove uplate. Postojeće članarine ostaju do isteka.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(plan.copy(name = name, price = priceValue ?: 0.0, days = daysValue ?: 30, description = description, active = active))
            }, enabled = valid) { Text("Sačuvaj") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Otkaži") } },
    )
}

// ---------------- Statistika ----------------

@Composable
internal fun StatsTab(vm: AdminViewModel, modifier: Modifier) {
    val all by vm.last30Days.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf(false) }
    val list = all?.filter { it.status != CheckInStatus.DENIED } ?: return LoadingBox(modifier)
    val zone = ZoneId.systemDefault()
    val days = if (month) 30 else 7
    val from = CheckInRepository.startOfDay((days - 1).toLong())
    val inRange = list.filter { it.at >= from }
    val byDay = inRange.groupingBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.eachCount()
    val start = LocalDate.now().minusDays((days - 1).toLong())
    val bars = (0 until days).map { i -> start.plusDays(i.toLong()).let { it to (byDay[it] ?: 0) } }
    val max = (bars.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val byHour = inRange.groupingBy { Instant.ofEpochMilli(it.at).atZone(zone).hour }.eachCount()
        .entries.sortedByDescending { it.value }.take(5)
    val dayFmt = DateTimeFormatter.ofPattern(if (month) "d" else "EEE", Locale.forLanguageTag("bs-BA"))

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(adminPadding)) {
        ScreenHeader("Statistika ulazaka")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Ova sedmica", true to "Ovaj mjesec").forEach { (value, label) ->
                FilterChip(
                    selected = month == value,
                    onClick = { month = value },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GymColors.Lime, selectedLabelColor = GymColors.OnLime),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        StatTile("${inRange.size}", "ukupno ulazaka (zadnjih $days dana)", highlight = true)
        SectionLabel("Po danima")
        GymCard {
            Row(
                Modifier.fillMaxWidth().height(160.dp),
                horizontalArrangement = Arrangement.spacedBy(if (month) 2.dp else 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                bars.forEach { (date, count) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!month) Text("$count", style = MaterialTheme.typography.labelSmall)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight((count.toFloat() / max * 0.8f).coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(if (date == LocalDate.now()) GymColors.Lime else GymColors.LimeContainer),
                        )
                        if (!month || date.dayOfMonth % 5 == 0) {
                            Text(date.format(dayFmt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        SectionLabel("Najprometniji sati")
        GymCard {
            Column {
                if (byHour.isEmpty()) Text("Još nema podataka.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val top = byHour.firstOrNull()?.value ?: 1
                byHour.forEach { (hour, count) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("%02d–%02d h".format(hour, hour + 1), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(80.dp))
                        Box(
                            Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(GymColors.SurfaceHighest),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(count.toFloat() / top)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(GymColors.Lime),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("$count", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

// ---------------- Podaci o teretani ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GymInfoEditor(vm: AdminViewModel, onClose: () -> Unit) {
    val current by vm.gymInfo.collectAsStateWithLifecycle()
    val info = current ?: GymInfo()
    var name by remember(info) { mutableStateOf(info.name) }
    var address by remember(info) { mutableStateOf(info.address) }
    var city by remember(info) { mutableStateOf(info.city) }
    var phone by remember(info) { mutableStateOf(info.phone) }
    var note by remember(info) { mutableStateOf(info.note) }
    val hours = remember(info) { mutableStateListOf(*info.hours.toTypedArray()) }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GymColors.Surface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("Podaci o teretani", style = MaterialTheme.typography.headlineSmall)
            Text("Članovi ovo vide u kartici Teretana.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            GymTextField(name, { name = it }, "Naziv teretane")
            SectionLabel("Radno vrijeme")
            hours.forEachIndexed { i, h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(h.day, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                    OutlinedTextField(
                        value = h.open,
                        onValueChange = { hours[i] = h.copy(open = it) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        enabled = !h.closed,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text(" – ")
                    OutlinedTextField(
                        value = h.close,
                        onValueChange = { hours[i] = h.copy(close = it) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        enabled = !h.closed,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Switch(
                        checked = !h.closed,
                        onCheckedChange = { hours[i] = h.copy(closed = !it) },
                        modifier = Modifier.padding(start = 6.dp),
                        colors = SwitchDefaults.colors(checkedTrackColor = GymColors.Lime, checkedThumbColor = GymColors.OnLime),
                    )
                }
            }
            Text("Format vremena: 06:00. Prekidač isključen = zatvoreno.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            GymTextField(note, { note = it }, "Napomena (praznici, izmjene)", singleLine = false)
            SectionLabel("Adresa i kontakt")
            GymTextField(address, { address = it }, "Adresa")
            Spacer(Modifier.height(8.dp))
            GymTextField(city, { city = it }, "Grad")
            Spacer(Modifier.height(8.dp))
            GymTextField(phone, { phone = it }, "Telefon", keyboardType = KeyboardType.Phone)
            Spacer(Modifier.height(16.dp))
            GymButton("Sačuvaj", onClick = {
                vm.saveGymInfo(GymInfo(name = name, address = address, city = city, phone = phone, note = note, hours = hours.toList()))
                onClose()
            })
        }
    }
}
