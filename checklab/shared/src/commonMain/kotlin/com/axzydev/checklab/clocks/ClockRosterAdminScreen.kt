package com.axzydev.checklab.clocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import org.koin.compose.viewmodel.koinViewModel

/**
 * Padrón del reloj: correr la revisión, confirmar bajas con su motivo (R12) y
 * descartar avisos. Las bajas reales se aplican al usuario del sistema, así que
 * solo aparecen con `users.edit` o `hr.records`.
 */
@Composable
internal fun ColumnScope.ClockRosterTab(
    canRemove: Boolean,
    canLink: Boolean,
    canSync: Boolean,
    vm: ClockRosterViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    val timezone = vm.timezone
    var removalTarget by rememberSaveable { mutableStateOf<String?>(null) }

    ClockMessages(state.error, state.notice)

    if (state.loading && state.roster == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }

    val roster = state.roster
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Padrón del reloj")
        val lastRun = roster?.lastRun
        if (lastRun == null) {
            Text("El padrón todavía no se ha corrido.", color = Brand.Muted)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Última corrida", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                ClockTonePill(
                    when {
                        lastRun.suspicious -> "Sospechosa"
                        lastRun.ok -> "Correcta"
                        else -> "Sin lectura"
                    },
                    when {
                        lastRun.suspicious -> AttendanceTone.Warn
                        lastRun.ok -> AttendanceTone.Good
                        else -> AttendanceTone.Bad
                    },
                )
            }
            InfoRow("Cuándo", clockStamp(lastRun.startedAt, timezone))
            InfoRow("Origen", triggerLabel(lastRun.trigger))
            InfoRow("Nuevas", "${lastRun.added} · bajas por confirmar ${lastRun.removalPending} · canceladas ${lastRun.cancelled}")
            lastRun.perClock.forEach { clock ->
                InfoRow(
                    clock.serial,
                    if (clock.ok) "${plural(clock.count, "persona", "personas")} leídas" else clock.error ?: "sin lectura",
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Sin vincular", "${roster?.unlinked?.size ?: 0}", Modifier.weight(1f), accent = Brand.AmberInk)
            Kpi("Bajas por confirmar", "${roster?.pendingRemovals?.size ?: 0}", Modifier.weight(1f), accent = Brand.Rose)
        }
        Kpi("Reaparecidos", "${roster?.reappeared?.size ?: 0}", Modifier.fillMaxWidth(), accent = Brand.AmberInk)
        if (canSync) PrimaryButton("Correr el padrón ahora", { vm.runRoster() }, busy = state.busy)
    }

    state.lastResult?.let { result ->
        BentoCard(Modifier.fillMaxWidth(), tint = Brand.MintSoft) {
            Eyebrow("Resultado de la corrida", color = Brand.MintInk)
            Text(rosterRunText(result), color = Brand.MintInk, fontSize = 13.sp)
        }
    }

    if (roster == null) return

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Números en el reloj sin persona")
        if (roster.unlinked.isEmpty()) Text("Todos los números del reloj están vinculados.", color = Brand.Muted)
        roster.unlinked.forEach { person ->
            ListRow(person.name, "#${person.employeeNumber} · ${person.clocks.joinToString(", ")}")
        }
        if (roster.unlinked.isNotEmpty()) {
            Text("El vínculo se resuelve en la pestaña Diferencias.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Bajas por confirmar")
        if (roster.pendingRemovals.isEmpty()) Text("No hay bajas pendientes.", color = Brand.Muted)
        roster.pendingRemovals.forEach { pending ->
            BentoCard(Modifier.fillMaxWidth(), tint = Brand.RoseSoft) {
                Text(pending.userName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                InfoRow("Número", pending.employeeNumber)
                InfoRow("Falta desde", clockStamp(pending.missingSince, timezone))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canRemove) LinkButton("Aplicar baja", { removalTarget = pending.employeeNumber })
                    if (canLink) LinkButton("Descartar", { vm.dismissRemoval(pending.employeeNumber) })
                }
            }
        }
    }

    if (roster.reappeared.isNotEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Personas dadas de baja que reaparecieron")
            roster.reappeared.forEach { person ->
                ListRow(person.userName, "#${person.employeeNumber} · desde ${clockStamp(person.reappearedAt, timezone)}")
            }
            Text("Revisa a la persona en Personal antes de reactivarla.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }

    removalTarget?.let { number ->
        val pending = roster.pendingRemovals.firstOrNull { it.employeeNumber == number }
        var categoryIndex by rememberSaveable(number) { mutableStateOf(0) }
        var reason by rememberSaveable(number) { mutableStateOf("") }
        var notifyUser by rememberSaveable(number) { mutableStateOf(false) }
        var error by rememberSaveable(number) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { removalTarget = null },
            title = { Text("Aplicar baja") },
            text = {
                Column {
                    Text("${pending?.userName ?: ""} · #$number", color = Brand.Muted, fontSize = 12.sp)
                    Text("Motivo del catálogo", color = Brand.Muted, fontSize = 12.sp)
                    if (state.categories.isEmpty()) {
                        Text("La API no devolvió motivos de baja.", color = Brand.Rose, fontSize = 12.sp)
                    } else {
                        PillTabs(
                            tabs = state.categories.map { it.name },
                            selected = categoryIndex.coerceIn(0, state.categories.lastIndex),
                            onSelect = { categoryIndex = it },
                        )
                    }
                    Field(reason, { reason = it }, "Explica el motivo (mínimo 3)", imeAction = ImeAction.Done)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Avisar a la persona por correo", Modifier.weight(1f), fontSize = 13.sp)
                        Switch(notifyUser, { notifyUser = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
                    }
                    error?.let { Notice(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val problem = validateRemovalReason(reason)
                    val category = state.categories.getOrNull(categoryIndex.coerceIn(0, state.categories.lastIndex))
                    when {
                        category == null -> error = "Elige un motivo de baja."
                        problem != null -> error = problem
                        else -> vm.applyRemoval(number, RosterRemovalInput(category.id, reason.trim(), notifyUser)) { removalTarget = null }
                    }
                }) { Text("Aplicar baja", color = Brand.Rose, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { removalTarget = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }
}
