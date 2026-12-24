package com.benndzamin.gymapp.feature.staff

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.benndzamin.gymapp.core.data.model.Member
import com.benndzamin.gymapp.core.data.model.Plan
import com.benndzamin.gymapp.core.designsystem.Fmt
import com.benndzamin.gymapp.core.designsystem.component.Avatar
import com.benndzamin.gymapp.core.designsystem.component.GymButton
import com.benndzamin.gymapp.core.designsystem.component.GymCard
import com.benndzamin.gymapp.core.designsystem.component.GymIcons
import com.benndzamin.gymapp.core.designsystem.component.GymOutlinedButton
import com.benndzamin.gymapp.core.designsystem.component.InfoRow
import com.benndzamin.gymapp.core.designsystem.component.MessageBanner
import com.benndzamin.gymapp.core.designsystem.component.SectionLabel
import com.benndzamin.gymapp.core.designsystem.component.StatusPill
import com.benndzamin.gymapp.core.designsystem.component.Tone
import com.benndzamin.gymapp.core.designsystem.theme.GymColors

/**
 * Detalji člana i produženje članarine (uplata na recepciji).
 * Admin u isti list dodaje svoje radnje kroz [extra] (npr. reset lozinke).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberSheet(
    vm: StaffViewModel,
    member: Member,
    onDismiss: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val me by vm.me.collectAsStateWithLifecycle()
    val plans by vm.plans.collectAsStateWithLifecycle()
    val payments by vm.selectedPayments.collectAsStateWithLifecycle()
    val extend by vm.extend.collectAsStateWithLifecycle()
    var planId by rememberSaveable(member.uid) { mutableStateOf<String?>(null) }
    var method by rememberSaveable(member.uid) { mutableStateOf("cash") }
    val now = System.currentTimeMillis()
    val plan = plans.firstOrNull { it.id == planId }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = GymColors.Surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(member.name, size = 56.dp, highlight = true)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(member.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(member.memberNo?.let { "#%05d".format(it) }, member.phone.takeIf { it.isNotBlank() }, member.email)
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            GymCard(containerColor = GymColors.SurfaceHigh) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Status", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        when {
                            member.isActive(now) -> StatusPill("Aktivna · još ${member.daysLeft(now)} dana", Tone.Ok)
                            member.activeUntil != null -> StatusPill("Istekla", Tone.Error)
                            else -> StatusPill("Čeka prvu uplatu", Tone.Warning)
                        }
                    }
                    InfoRow("Paket", member.planName ?: "—")
                    InfoRow("Vrijedi do", member.activeUntil?.let { Fmt.date(it) } ?: "—")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (me?.canEnterManually == true) {
                GymOutlinedButton("Upiši ulaz bez koda", onClick = {
                    vm.manualCheckIn(member.uid)
                    onDismiss()
                }, icon = GymIcons.Inside)
            }

            if (me?.canTakePayments == true) {
                SectionLabel("Produži članarinu")
                PlanPicker(plans, planId, { planId = it }, method, { method = it })
                if (plan != null) {
                    val start = maxOf(now, member.activeUntil ?: 0L)
                    InfoRow("Novi datum isteka", Fmt.date(start + plan.days * 24L * 60 * 60 * 1000), valueColor = GymColors.Lime)
                }
                extend.error?.let {
                    Spacer(Modifier.height(8.dp))
                    MessageBanner(it, Tone.Error)
                }
                extend.newEnd?.let {
                    Spacer(Modifier.height(8.dp))
                    MessageBanner("Uplata evidentirana. Članarina vrijedi do ${Fmt.date(it)}", Tone.Ok)
                }
                Spacer(Modifier.height(12.dp))
                GymButton(
                    text = if (plan != null) "Potvrdi uplatu · ${Fmt.km(plan.price)}" else "Odaberi paket",
                    onClick = { plan?.let { vm.extendMembership(member.uid, it.id, method) } },
                    enabled = plan != null && extend.newEnd == null,
                    loading = extend.loading,
                )
            }

            extra()

            if (payments.isNotEmpty()) {
                SectionLabel("Historija uplata")
                payments.take(10).forEach { m ->
                    InfoRow("${Fmt.date(m.createdAt ?: m.from)} · ${m.planName}", Fmt.km(m.price))
                }
            }
        }
    }
}

/** Izbor članarine i načina plaćanja, isti za prvu uplatu i za produženje. */
@Composable
internal fun PlanPicker(
    plans: List<Plan>,
    planId: String?,
    onPlan: (String) -> Unit,
    method: String,
    onMethod: (String) -> Unit,
) {
    if (plans.isEmpty()) {
        MessageBanner("Nema vrsta članarina. Administrator ih dodaje u kartici Članarine.", Tone.Warning)
    }
    plans.forEach { p ->
        val selected = p.id == planId
        Surface(
            onClick = { onPlan(p.id) },
            shape = RoundedCornerShape(18.dp),
            color = if (selected) GymColors.LimeContainer else GymColors.SurfaceHigh,
            border = BorderStroke(1.dp, if (selected) GymColors.Lime else GymColors.OutlineVariant),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        p.description.ifBlank { "${p.days} dana" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Fmt.km(p.price), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("cash" to "Gotovina", "card" to "Kartica").forEach { (key, label) ->
            FilterChip(
                selected = method == key,
                onClick = { onMethod(key) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GymColors.Lime,
                    selectedLabelColor = GymColors.OnLime,
                ),
            )
        }
    }
}
