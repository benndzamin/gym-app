package com.benndzamin.gymapp.feature.platform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.PackagePreset
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymTextButton
import com.benndzamin.gymapp.core.designsystem.component.GymTextField
import com.benndzamin.gymapp.core.designsystem.component.LoadingBox
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.ScreenHeader
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.SwitchRow
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors
import com.benndzamin.gymapp.core.domain.EntryCodeType
import com.benndzamin.gymapp.core.domain.GymOption
import com.benndzamin.gymapp.core.domain.GymPackage
import com.benndzamin.gymapp.core.domain.GymSettings

@Composable
internal fun PackagesTab(vm: PlatformViewModel, modifier: Modifier) {
    val packages by vm.packages.collectAsStateWithLifecycle()
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<GymPackage?>(null) }
    val list = packages ?: return LoadingBox(modifier)

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(platformPadding)) {
        ScreenHeader("Paketi")
        list.values.forEach { preset ->
            GymCard(onClick = { open = preset.pkg }, modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.pkg.label, style = MaterialTheme.typography.titleLarge)
                        Text(preset.settings.summary(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Teretana s ovim paketom: ${gyms?.count { it.pkg == preset.pkg } ?: 0}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(preset.price?.let { Fmt.km(it) } ?: "Bez cijene", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        MessageBanner(
            "Izmjena paketa važi za sve teretane koje ga imaju. Za jednu teretanu mijenjaj opcije na njoj.",
            Tone.Neutral,
        )
    }

    open?.let { pkg -> PackageEditor(vm, list.getValue(pkg), onClose = { open = null }) }
}

internal fun GymSettings.summary(): String = listOf(
    when (val max = maxWorkers) {
        null -> "radnici bez ograničenja"
        0 -> "samo vlasnik"
        else -> "radnika: $max"
    },
    maxMembers?.let { "članova: $it" } ?: "članovi bez ograničenja",
    if (ads) "s reklamama" else "bez reklama",
).joinToString(", ").replaceFirstChar { it.uppercase() }

@Composable
private fun PackageEditor(vm: PlatformViewModel, preset: PackagePreset, onClose: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var price by rememberSaveable { mutableStateOf(preset.price?.toString()?.removeSuffix(".0").orEmpty()) }
    val priceValue = price.replace(',', '.').toDoubleOrNull()
    PlatformSheet(vm, "Paket ${preset.pkg.label}", onClose) {
        GymTextField(
            price,
            { price = it },
            "Cijena mjesečno (KM)",
            error = if (price.isNotBlank() && (priceValue == null || priceValue < 0)) "Upiši broj, npr. 30" else null,
            keyboardType = KeyboardType.Decimal,
        )
        SettingsEditor(
            initial = preset.settings,
            saving = busy,
            showEntryCode = false,
            canSave = price.isBlank() || (priceValue != null && priceValue >= 0),
            onSave = { vm.savePackage(preset.copy(price = priceValue, settings = it), onClose) },
            onCancel = onClose,
        )
    }
}

/** Uređivanje opcija, isto za paket i za jednu teretanu. */
@Composable
internal fun SettingsEditor(
    initial: GymSettings,
    saving: Boolean,
    showEntryCode: Boolean,
    onSave: (GymSettings) -> Unit,
    onCancel: () -> Unit,
    canSave: Boolean = true,
) {
    var settings by remember { mutableStateOf(initial) }
    var workers by remember { mutableStateOf(initial.maxWorkers?.toString().orEmpty()) }
    var members by remember { mutableStateOf(initial.maxMembers?.toString().orEmpty()) }

    SectionLabel("Ograničenja")
    GymTextField(
        workers,
        { workers = it.filter(Char::isDigit).take(4) },
        "Računi radnika",
        supporting = "Prazno znači bez ograničenja, a 0 da radi samo vlasnik",
        keyboardType = KeyboardType.Number,
    )
    Spacer(Modifier.height(8.dp))
    GymTextField(
        members,
        { members = it.filter(Char::isDigit).take(6) },
        "Najviše članova",
        supporting = "Prazno znači bez ograničenja",
        keyboardType = KeyboardType.Number,
    )
    if (showEntryCode) {
        SectionLabel("Kod za ulaz")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryCodeType.entries.forEach { type ->
                FilterChip(
                    selected = settings.entryCode == type,
                    onClick = { settings = settings.copy(entryCode = type) },
                    label = { Text(type.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GymColors.Lime, selectedLabelColor = GymColors.OnLime),
                )
            }
        }
    }
    SectionLabel("Opcije")
    SwitchRow("Reklame", settings.ads, { settings = settings.copy(ads = it) }, supporting = "Vide ih osoblje i članovi")
    GymOption.entries.forEach { option ->
        SwitchRow(option.label, settings.has(option), { settings = settings.with(option, it) })
    }
    Spacer(Modifier.height(12.dp))
    GymButton(
        "Sačuvaj",
        onClick = { onSave(settings.copy(maxWorkers = workers.toIntOrNull(), maxMembers = members.toIntOrNull())) },
        enabled = canSave,
        loading = saving,
    )
    GymTextButton("Odustani", onCancel)
}
