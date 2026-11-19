package com.axzydev.checklab.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.time.dateTimeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.Radius
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Duration.Companion.milliseconds

private val AUDIT_MODULES = listOf(
    "Auth", "User", "Tenant", "Plan", "Payroll", "Schedule", "LeaveType", "DocumentType", "Department",
    "Permission", "Role", "TimeClock", "Access", "Nom", "NomSettings", "Hr", "Config", "Telework",
)

private val AUDIT_ACTIONS = listOf(
    "LOGIN",
    "ACCESS_DENIED",
    "USER_CREATED",
    "USER_UPDATED",
    "USER_DEACTIVATED",
    "USER_PASSWORD_CHANGED",
    "SCHEDULE_ASSIGNED",
    "REMOTE_PUNCH_RECORDED",
    "NOM_SETTINGS_UPDATED",
    "PUNCH_ADJUSTMENT_REQUESTED",
    "PUNCH_ADJUSTMENT_APPROVED",
    "PUNCH_ADJUSTMENT_REJECTED",
    "PUNCH_DISCREPANCY_REPORTED",
    "TELEWORK_CONSENT_ACCEPTED",
    "NOM_TELEWORK_POLICY_UPDATED",
    "OVERTIME_REQUESTED",
    "OVERTIME_APPROVAL_DECISION",
    "PAYROLL_WEEK_CLOSED",
    "STPS_EXPORT_DOWNLOADED",
    "LEAVE_TYPE_CREATED",
    "LEAVE_TYPE_UPDATED",
    "LEAVE_TYPE_DEACTIVATED",
    "TENANT_UPDATED",
    "TENANT_IMPERSONATED",
    "PLAN_UPDATED",
)

internal val AUDIT_LABELS = mapOf(
    "REMOTE_PUNCH_RECORDED" to "Checada desde la app",
    "NOM_SETTINGS_UPDATED" to "Configuración actualizada",
    "NOM_RETENTION_ARCHIVED" to "Archivo por retención",
    "NOM_TELEWORK_POLICY_UPDATED" to "Política de teletrabajo actualizada",
    "TELEWORK_CONSENT_ACCEPTED" to "Consentimiento de teletrabajo",
    "USER_CREATED" to "Alta de persona",
    "USER_UPDATED" to "Edición de persona",
    "USER_DEACTIVATED" to "Baja de persona",
    "USER_REACTIVATED" to "Reactivación de persona",
    "USER_PASSWORD_CHANGED" to "Cambio de contraseña",
    "WORK_RECORD_ACKNOWLEDGED" to "Constancia de jornada firmada",
    "SCHEDULE_ASSIGNED" to "Horario asignado",
    "SCHEDULE_UNASSIGNED" to "Horario retirado",
    "OVERTIME_APPROVAL_DECISION" to "Decisión de tiempo extra",
    "PAYROLL_WEEK_CLOSED" to "Semana de nómina cerrada",
    "PAYROLL_WEEK_REOPENED" to "Semana de nómina reabierta",
    "PAYROLL_DEPARTMENT_REVIEWED" to "Departamento revisado en pre-nómina",
    "TIME_CLOCK_LINKED" to "Persona vinculada al reloj",
    "WORKDAY_DISTRIBUTION_AGREEMENT_CREATED" to "Convenio de jornada registrado",
    "WORKDAY_DISTRIBUTION_AGREEMENT_ACCEPTED" to "Convenio de jornada firmado",
    "PUNCH_ADJUSTMENT_REQUESTED" to "Corrección de checada solicitada",
    "PUNCH_ADJUSTMENT_APPROVED" to "Corrección de checada aprobada",
    "PUNCH_ADJUSTMENT_REJECTED" to "Corrección de checada rechazada",
    "PUNCH_DISCREPANCY_REPORTED" to "Discrepancia reportada",
    "WORKDAY_LIMIT_ALERT" to "Alerta de límite de jornada",
    "STPS_EXPORT_DOWNLOADED" to "Export del registro de jornada",
    "TELEWORK_CHECKLIST_VALIDATED" to "Checklist de teletrabajo validado",
)

internal fun auditLabel(a: String) = AUDIT_LABELS[a] ?: a.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

internal fun auditActionOptions(): List<Pair<String, String>> = AUDIT_ACTIONS.map { it to auditLabel(it) }

/** `YYYY-MM-DD` → inicio y fin (inclusive) del día en la zona del cliente, como los manda la web. */
internal fun auditRangeIso(start: String, end: String, timezone: String): Pair<String?, String?> {
    val zone = runCatching { TimeZone.of(timezone) }.getOrDefault(TimeZone.UTC)
    val startInstant = runCatching { LocalDate.parse(start).atStartOfDayIn(zone) }.getOrNull()
    val endInstant = runCatching {
        LocalDate.parse(end).plus(DatePeriod(days = 1)).atStartOfDayIn(zone).minus(1.milliseconds)
    }.getOrNull()
    return startInstant?.toString() to endInstant?.toString()
}

/** JSON de un estado anterior/nuevo con sangría de dos espacios; `null` si no hay nada que mostrar. */
internal fun prettyJson(element: JsonElement?): String? = element?.let { renderJson(it, 0) }

private fun renderJson(element: JsonElement, depth: Int): String = when (element) {
    is JsonObject -> if (element.isEmpty()) {
        "{}"
    } else {
        element.entries.joinToString(",\n") { (key, value) ->
            "${indent(depth + 1)}${JsonPrimitive(key)}: ${renderJson(value, depth + 1)}"
        }.let { "{\n$it\n${indent(depth)}}" }
    }
    is JsonArray -> if (element.isEmpty()) {
        "[]"
    } else {
        element.joinToString(",\n") { "${indent(depth + 1)}${renderJson(it, depth + 1)}" }.let { "[\n$it\n${indent(depth)}}" }
    }
    else -> element.toString()
}

private fun indent(depth: Int): String = "  ".repeat(depth)

@Composable
fun ColumnScope.AuditContent(me: Me, vm: AuditViewModel = koinViewModel()) {
    val tz = me.tenant?.timezone ?: "America/Mexico_City"
    val state by vm.state.collectAsState()
    val filters by vm.filters.collectAsState()
    val matches by vm.matches.collectAsState()
    val detail by vm.detail.collectAsState()
    var personQuery by rememberSaveable { mutableStateOf("") }
    var textQuery by rememberSaveable { mutableStateOf("") }
    var startDate by rememberSaveable { mutableStateOf("") }
    var endDate by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        vm.load()
        vm.loadPeople()
    }
    LaunchedEffect(personQuery) { vm.searchPeople(personQuery) }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Filtros")
        if (filters.userName != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Pill(filters.userName!!, Brand.MintInk, Brand.MintSoft)
                LinkButton("Quitar", { vm.pickPerson(null) })
            }
        } else {
            Field(personQuery, { personQuery = it }, "Persona (nombre o número de empleado)")
            matches.forEach { person ->
                ListRow(person.name, person.employeeNumber?.let { "#$it" }, onClick = {
                    personQuery = ""
                    vm.pickPerson(person)
                })
            }
        }
        val moduleIndex = filters.module?.let { AUDIT_MODULES.indexOf(it) + 1 }?.coerceAtLeast(0) ?: 0
        PillTabs(listOf("Todos") + AUDIT_MODULES, moduleIndex, { vm.setModule(if (it == 0) null else AUDIT_MODULES[it - 1]) })
        val actions = auditActionOptions()
        val actionIndex = filters.action?.let { actions.indexOfFirst { option -> option.first == it } + 1 }?.coerceAtLeast(0) ?: 0
        PillTabs(listOf("Todas") + actions.map { it.second }, actionIndex, { vm.setAction(if (it == 0) null else actions[it - 1].first) })
        Field(textQuery, { textQuery = it }, "Buscar en persona, módulo o acción", onDone = { vm.setQuery(textQuery) })
        DateField("Desde", startDate, {
            startDate = it
            vm.setStart(auditRangeIso(it, "", tz).first)
        })
        DateField("Hasta", endDate, {
            endDate = it
            vm.setEnd(auditRangeIso("", it, tz).second)
        })
        if (filters.active) {
            LinkButton("Limpiar filtros", {
                personQuery = ""
                textQuery = ""
                startDate = ""
                endDate = ""
                vm.clearFilters()
            })
        }
    }

    detail?.let { entry ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Detalle del movimiento")
            InfoRow("Fecha y hora", dateTimeInZone(entry.createdAt, tz) ?: entry.createdAt)
            InfoRow("Acción", auditLabel(entry.action))
            InfoRow("Código", entry.action)
            InfoRow("Módulo", entry.module ?: "—")
            InfoRow("Persona", entry.userName ?: "Sistema")
            InfoRow("Entidad", listOfNotNull(entry.entityType, entry.entityId).joinToString(" · ").ifEmpty { "—" })
            InfoRow("IP", entry.ipAddress ?: "—")
            InfoRow("Agente", entry.userAgent ?: "—")
            prettyJson(entry.previousState)?.let { JsonBlock("Antes", it) }
            prettyJson(entry.newState)?.let { JsonBlock("Después", it) }
            prettyJson(entry.metadata)?.let { JsonBlock("Metadatos", it) }
            Text("El registro es inmutable: la app no puede editarlo ni borrarlo.", color = Brand.Muted, fontSize = 12.sp)
            LinkButton("Cerrar detalle", { vm.closeDetail() })
        }
    }

    ListFrame(state) { page ->
        BentoCard(Modifier.fillMaxWidth()) {
            Text("${page.total} movimiento(s)", color = Brand.Muted, fontSize = 12.sp)
            page.data.forEach { entry ->
                ListRow(
                    auditLabel(entry.action),
                    listOfNotNull(entry.userName, dateTimeInZone(entry.createdAt, tz)).joinToString(" · "),
                    status = entry.module,
                    statusColor = Brand.Ink,
                    statusTint = Brand.Paper,
                    onClick = { vm.open(entry) },
                )
            }
            if (page.data.isEmpty()) Text("Sin movimientos con estos filtros.", color = Brand.Muted, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (vm.page > 1) LinkButton("‹ Más recientes", { vm.go(-1) })
            Text(
                "Página ${vm.page} de ${maxOf(1, (page.total + AUDIT_PAGE_SIZE - 1) / AUDIT_PAGE_SIZE)}",
                Modifier.weight(1f),
                color = Brand.Muted,
                fontSize = 13.sp,
            )
            if (vm.page * AUDIT_PAGE_SIZE < page.total) LinkButton("Anteriores ›", { vm.go(1) })
        }
    }
}

@Composable
private fun JsonBlock(title: String, json: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(title.uppercase(), style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = Brand.Muted)
        Text(
            json,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.Control))
                .background(Brand.Paper)
                .padding(10.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = Brand.Ink,
        )
    }
}
