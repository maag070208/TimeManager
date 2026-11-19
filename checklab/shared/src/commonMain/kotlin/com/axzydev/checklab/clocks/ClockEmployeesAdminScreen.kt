package com.axzydev.checklab.clocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
 * Conciliación de los números del reloj con las personas del sistema: la tabla
 * server-side (`POST /employees/query`), aceptar sugerencias, vincular con la
 * persona elegida, desvincular y vincular de un jalón las sugerencias seguras.
 */
@Composable
internal fun ColumnScope.ClockEmployeesTab(canLink: Boolean, vm: ClockEmployeesViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val timezone = vm.timezone
    var search by rememberSaveable { mutableStateOf(state.query) }
    var linkTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var userSearch by rememberSaveable { mutableStateOf("") }

    ClockMessages(state.error, state.notice)

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Números del reloj vs. personas del sistema")
        Text(
            "${state.summary.linkedCount} vinculados de ${state.summary.total} números; ${state.summary.withoutLink} sin vincular.",
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Sin vincular", "${state.summary.withoutLink}", Modifier.weight(1f), accent = if (state.summary.withoutLink > 0) Brand.AmberInk else Brand.Muted)
            Kpi("Sugerencias", "${state.summary.registrationSuggestions}", Modifier.weight(1f), accent = Brand.MintInk)
        }
        Field(
            search,
            { search = it },
            "Buscar número o nombre",
            imeAction = ImeAction.Search,
            onDone = { vm.setQuery(search.trim()) },
        )
        if (canLink && state.summary.registrationSuggestions > 0) {
            PrimaryButton("Vincular las sugerencias seguras", { vm.linkSuggested() }, busy = state.busy)
        }
        PillTabs(
            tabs = listOf("Todos") + CLOCK_EMPLOYEE_STATUSES.map(::employeeStatusLabel),
            selected = (CLOCK_EMPLOYEE_STATUSES.indexOf(state.status) + 1).coerceAtLeast(0),
            onSelect = { index -> vm.setStatus(if (index == 0) "" else CLOCK_EMPLOYEE_STATUSES[index - 1]) },
        )
    }

    if (state.loading && state.rows.isEmpty()) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    if (state.rows.isEmpty()) {
        ClockEmptyCard("No hay números del reloj con estos filtros.")
    }

    state.rows.forEach { row ->
        BentoCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(row.name, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Text("#${row.employeeNumber} · ${plural(row.punches, "checada", "checadas")}", color = Brand.Muted, fontSize = 11.5.sp)
                }
                ClockTonePill(
                    clockEmployeeStatusLabel(row),
                    when (clockEmployeeStatus(row)) {
                        "Linked" -> AttendanceTone.Good
                        "Suggested" -> AttendanceTone.Warn
                        else -> AttendanceTone.Neutral
                    },
                )
            }
            if (row.link != null) {
                InfoRow("Persona vinculada", row.link.name)
            } else {
                if (row.suggestion != null) {
                    InfoRow(
                        "Sugerencia",
                        "${row.suggestion.name}${row.suggestion.employeeNumber?.let { " · #$it" } ?: ""} (${if (row.suggestion.confidence == "HIGH") "alta" else "media"})",
                    )
                } else {
                    InfoRow("Última checada", clockStamp(row.lastPunch, timezone))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                if (canLink) {
                    if (row.suggestion != null) LinkButton("Aceptar sugerencia", { vm.acceptSuggestion(row) })
                    LinkButton(if (row.link != null) "Cambiar vínculo" else "Elegir persona", { linkTarget = row.employeeNumber })
                    if (row.link != null) LinkButton("Desvincular", { vm.unlink(row.employeeNumber) })
                } else {
                    Text("Solo lectura: vincular requiere time_clock.link.", color = Brand.Muted, fontSize = 11.5.sp)
                }
            }
        }
    }

    if (state.total > state.rows.size) {
        Text(
            "Mostrando ${state.rows.size} de ${state.total} números; usa la búsqueda o el filtro para acotar.",
            color = Brand.Muted,
            fontSize = 11.5.sp,
        )
    }

    linkTarget?.let { number ->
        val row = state.rows.firstOrNull { it.employeeNumber == number }
        val assigned = vm.valuesForAssignment()
        val users = state.users
            .filter { it.active && matchesQuery("${it.name} ${it.employeeNumber.orEmpty()}", userSearch) }
            .sortedBy { normalized(it.name) }
        AlertDialog(
            onDismissRequest = { linkTarget = null },
            title = { Text("Vincular el número #$number") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(row?.name.orEmpty(), color = Brand.Muted, fontSize = 12.sp)
                    Field(userSearch, { userSearch = it }, "Buscar persona")
                    if (users.isEmpty()) Text("Sin personas activas que coincidan.", color = Brand.Muted, fontSize = 12.sp)
                    users.forEach { user ->
                        val numbers = assigned[user.id].orEmpty()
                        ListRow(
                            title = user.name,
                            detail = buildList {
                                user.employeeNumber?.let { add("#$it") }
                                user.username.takeIf { it.isNotBlank() }?.let { add(it) }
                                if (numbers.isNotEmpty()) add("Ya en: ${numbers.joinToString(", ")}")
                            }.joinToString(" · "),
                            status = if (numbers.isEmpty()) null else "Asignada",
                            statusColor = Brand.AmberInk,
                            statusTint = Brand.AmberSoft,
                            onClick = { vm.link(number, user.id) { linkTarget = null } },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { linkTarget = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }
}
