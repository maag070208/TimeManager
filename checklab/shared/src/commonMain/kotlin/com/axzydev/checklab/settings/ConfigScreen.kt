package com.axzydev.checklab.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.time.formatMinutes
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import com.axzydev.checklab.home.Slot
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt

private val WEEK_DAYS = listOf("Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado")
private val CONFIG_TABS = listOf("Operación", "Asistencia", "Límites", "Checada web")

/** Topes que acepta `NomSettingsUpdateDto`; el servicio recorta además contra la ley del año. */
internal const val MIN_WORKDAY_LIMIT_MINUTES = 60
internal const val MAX_WORKDAY_LIMIT_MINUTES = 720
internal const val MIN_WEEKLY_LIMIT_MINUTES = 600
internal const val MIN_RETENTION_MONTHS = 1
internal const val MAX_RETENTION_MONTHS = 120

internal fun weekStartDayProblem(day: Int): String? =
    if (day !in 0..6) "Elige un día de la semana." else null

/** Horas escritas por la persona (`7.5` o `7,5`) a minutos; `null` si no es un número. */
internal fun hoursToMinutes(text: String): Int? {
    val clean = text.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    val hours = clean.toDoubleOrNull() ?: return null
    return (hours * 60).roundToInt()
}

/** Horas con un decimal como máximo, para precargar el campo sin inventar precisión. */
internal fun hoursText(minutes: Int): String {
    val hours = minutes / 60
    val tenths = (minutes % 60) * 10 / 60
    return if (tenths == 0) "$hours" else "$hours.$tenths"
}

internal fun workdayLimitProblem(minutes: Int?): String? = when {
    minutes == null -> "Escribe la jornada máxima diaria en horas."
    minutes < MIN_WORKDAY_LIMIT_MINUTES -> "La jornada diaria no puede ser menor a ${MIN_WORKDAY_LIMIT_MINUTES / 60} h."
    minutes > MAX_WORKDAY_LIMIT_MINUTES ->
        "La jornada diaria no puede pasar de ${MAX_WORKDAY_LIMIT_MINUTES / 60} h (art. 68 LFT)."
    else -> null
}

internal fun weeklyLimitProblem(minutes: Int?, legal: Int): String? = when {
    minutes == null -> "Escribe la jornada máxima semanal en horas."
    minutes < MIN_WEEKLY_LIMIT_MINUTES -> "La jornada semanal no puede ser menor a ${MIN_WEEKLY_LIMIT_MINUTES / 60} h."
    minutes > legal -> "La jornada semanal no puede pasar de ${formatMinutes(legal)} (tope legal de este año)."
    else -> null
}

internal fun retentionProblem(months: Int?): String? = when {
    months == null -> null
    months < MIN_RETENTION_MONTHS -> "La retención mínima es de $MIN_RETENTION_MONTHS mes."
    months > MAX_RETENTION_MONTHS -> "La retención máxima es de $MAX_RETENTION_MONTHS meses."
    else -> null
}

/** Tolerancias por defecto de horarios nuevos: mismo rango que el DTO del API. */
internal fun attendanceProblem(entry: Int?, exit: Int?, meal: Int?, minOvertime: Int?): String? {
    val ranges = listOf(
        "tolerancia de entrada" to (entry to 240),
        "tolerancia de salida" to (exit to 240),
        "comida" to (meal to 240),
        "mínimo de tiempo extra" to (minOvertime to 1440),
    )
    ranges.forEach { (label, range) ->
        val (value, max) = range
        if (value == null || value < 0 || value > max) return "Revisa la $label (0 a $max minutos)."
    }
    return null
}

internal fun operationUpdate(day: Int): JsonObject = buildJsonObject { put("weekStartDay", day) }

internal fun attendanceUpdate(entry: Int, exit: Int, meal: Int, minOvertime: Int): JsonObject = buildJsonObject {
    put("defaultEntryToleranceMin", entry)
    put("defaultExitToleranceMin", exit)
    put("defaultMealBreakMin", meal)
    put("defaultMinOvertimeMin", minOvertime)
}

/** `retentionMonths` en `null` deja el cliente sin archivado programado. */
internal fun limitsUpdate(workdayMinutes: Int, weeklyMinutes: Int, retentionMonths: Int?): JsonObject = buildJsonObject {
    put("workdayLimitMinutes", workdayMinutes)
    put("weeklyLimitMinutes", weeklyMinutes)
    if (retentionMonths == null) put("retentionMonths", JsonNull) else put("retentionMonths", retentionMonths)
}

/** La checada web que cuenta para la jornada va de la mano con estar habilitada (como la web). */
internal fun remotePunchUpdate(remote: Boolean, blockWithoutAgreement: Boolean, unionForCollective: Boolean, geolocation: Boolean, lunch: Boolean): JsonObject =
    buildJsonObject {
        put("remotePunchEnabled", remote)
        put("remoteCountsForWorkday", remote)
        put("blockRemoteWithoutAgreement", blockWithoutAgreement)
        put("requireUnionForCollective", unionForCollective)
        put("remoteGeolocationEnabled", geolocation)
        put("lunchPunchEnabled", lunch)
    }

internal fun configSourceLabel(source: String): String = when (source) {
    "tenant" -> "Definido por tu empresa"
    "sys_config" -> "Valor de la plataforma"
    "legal_default" -> "Mínimo legal"
    "disabled" -> "Sin archivado"
    else -> source
}

@Composable
fun ColumnScope.ConfigContent(me: Me, vm: ConfigViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val retention by vm.retention.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    val canEdit = me.can("time_clock.write")
    LaunchedEffect(Unit) { vm.load() }
    PillTabs(CONFIG_TABS, tab, { tab = it })
    ListFrame(state) { cfg ->
        when (tab) {
            0 -> OperationTab(cfg, me, canEdit, state.busy) { vm.save(it) }
            1 -> AttendanceTab(cfg, canEdit, state.busy) { vm.save(it) }
            2 -> LimitsTab(cfg, retention, canEdit, state.busy, vm::loadRetention, { vm.save(it) }, vm::archive)
            else -> RemotePunchTab(cfg, me, canEdit, state.busy) { vm.save(it) }
        }
    }
}

@Composable
private fun ColumnScope.OperationTab(cfg: NomConfig, me: Me, canEdit: Boolean, busy: Boolean, onSave: (JsonObject) -> Unit) {
    var day by remember(cfg) { mutableStateOf(cfg.weekStartDay) }
    var problem by remember(cfg) { mutableStateOf<String?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Semana y zona horaria")
        Text(
            "El primer día define cómo se agrupan los días en horarios, pre-nómina, tiempo extra y reportes.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        PillTabs(WEEK_DAYS, day.coerceIn(0, 6), { day = it })
        InfoRow("Zona horaria", me.tenant?.timezone ?: "—")
        InfoRow("La semana empieza", WEEK_DAYS.getOrElse(cfg.weekStartDay) { "—" })
        Text(
            "La zona horaria la define el cliente. Cambiar el primer día no mueve registros ya guardados.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
    }
    if (!canEdit) {
        Notice("Puedes consultar la configuración; cambiarla requiere el permiso de configuración.", error = false)
        return
    }
    problem?.let { Notice(it) }
    PrimaryButton("Guardar operación", {
        val next = weekStartDayProblem(day)
        problem = next
        if (next == null) onSave(operationUpdate(day))
    }, busy = busy)
}

@Composable
private fun ColumnScope.AttendanceTab(cfg: NomConfig, canEdit: Boolean, busy: Boolean, onSave: (JsonObject) -> Unit) {
    val defaults = cfg.attendanceDefaults
    var entry by remember(cfg) { mutableStateOf("${defaults.entryToleranceMin}") }
    var exit by remember(cfg) { mutableStateOf("${defaults.exitToleranceMin}") }
    var meal by remember(cfg) { mutableStateOf("${defaults.mealBreakMin}") }
    var minOvertime by remember(cfg) { mutableStateOf("${defaults.minOvertimeMin}") }
    var problem by remember(cfg) { mutableStateOf<String?>(null) }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Política de asistencia (horarios nuevos)")
        Text(
            "Valores por defecto al crear un horario: tolerancia de entrada y salida, comida y mínimo de tiempo extra para que cuente.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        Field(entry, { entry = it.filter(Char::isDigit) }, "Tolerancia de entrada (min)", keyboardType = KeyboardType.Number)
        Field(exit, { exit = it.filter(Char::isDigit) }, "Tolerancia de salida (min)", keyboardType = KeyboardType.Number)
        Field(meal, { meal = it.filter(Char::isDigit) }, "Comida (min)", keyboardType = KeyboardType.Number)
        Field(minOvertime, { minOvertime = it.filter(Char::isDigit) }, "Mínimo de tiempo extra (min)", keyboardType = KeyboardType.Number)
        Text("Solo se usan al crear horarios nuevos; no cambian los horarios que ya existen.", color = Brand.Muted, fontSize = 12.sp)
    }
    if (!canEdit) {
        Notice("Puedes consultar la configuración; cambiarla requiere el permiso de configuración.", error = false)
        return
    }
    problem?.let { Notice(it) }
    PrimaryButton("Guardar asistencia", {
        val parsed = listOf(entry, exit, meal, minOvertime).map { it.toIntOrNull() ?: 0 }
        val next = attendanceProblem(parsed[0], parsed[1], parsed[2], parsed[3])
        problem = next
        if (next == null) onSave(attendanceUpdate(parsed[0], parsed[1], parsed[2], parsed[3]))
    }, busy = busy)
}

@Composable
private fun ColumnScope.LimitsTab(
    cfg: NomConfig,
    retention: Slot<RetentionInfo>,
    canEdit: Boolean,
    busy: Boolean,
    onLoadRetention: () -> Unit,
    onSave: (JsonObject) -> Unit,
    onArchive: () -> Unit,
) {
    var workday by remember(cfg) { mutableStateOf(hoursText(cfg.workdayLimitMinutes)) }
    var weekly by remember(cfg) { mutableStateOf(hoursText(cfg.weeklyLimitMinutes)) }
    var retentionMonths by remember(cfg) { mutableStateOf(cfg.retentionMonths?.toString() ?: "") }
    var problem by remember(cfg) { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onLoadRetention() }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Límites y retención")
        Text(
            "Solo puedes fijar topes iguales o más estrictos que la ley. Los registros más viejos que la retención se archivan; no se borran.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        Field(workday, { workday = it.filter { c -> c.isDigit() || c == '.' || c == ',' } }, "Jornada máxima diaria (horas)", keyboardType = KeyboardType.Decimal)
        Field(weekly, { weekly = it.filter { c -> c.isDigit() || c == '.' || c == ',' } }, "Jornada máxima semanal (horas)", keyboardType = KeyboardType.Decimal)
        Field(retentionMonths, { retentionMonths = it.filter(Char::isDigit) }, "Retención de registros (meses, vacío = sin archivado)", keyboardType = KeyboardType.Number)
        InfoRow("Ley ${cfg.legal.year}", "${formatMinutes(cfg.legal.workdayLimitMinutes)} al día · ${formatMinutes(cfg.legal.weeklyLimitMinutes)} por semana")
        InfoRow("Tope diario", configSourceLabel(cfg.source.workdayLimit))
        InfoRow("Tope semanal", configSourceLabel(cfg.source.weeklyLimit))
        InfoRow("Retención", configSourceLabel(cfg.source.retention))
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Archivo legal")
        Text("Mueve los registros vencidos a archivo sin borrarlos; la acción queda auditada.", color = Brand.Muted, fontSize = 12.sp)
        when (val current = retention) {
            Slot.Hidden, Slot.Loading -> Skeleton(Modifier.fillMaxWidth(0.6f), 16)
            is Slot.Failed -> Notice(current.message)
            is Slot.Ready -> {
                val info = current.value
                InfoRow("Retención configurada", info.retentionMonths?.let { "$it meses" } ?: "Sin archivado programado")
                info.cutoff?.let { InfoRow("Corte", it.take(10)) }
                InfoRow(
                    "Por archivar",
                    "${info.pending.punches} checadas · ${info.pending.accessEvents} eventos · ${info.pending.remotePunches} remotos",
                )
            }
        }
        if (canEdit) {
            if (confirming) {
                ButtonPair("Sí, archivar", { confirming = false; onArchive() }, "Cancelar", { confirming = false }, busy = busy)
            } else {
                SecondaryButton("Archivar registros vencidos", { confirming = true })
            }
        }
    }
    if (!canEdit) {
        Notice("Puedes consultar los límites; cambiarlos requiere el permiso de configuración.", error = false)
        return
    }
    problem?.let { Notice(it) }
    PrimaryButton("Guardar límites", {
        val workdayMinutes = hoursToMinutes(workday)
        val weeklyMinutes = hoursToMinutes(weekly)
        val months = retentionMonths.trim().let { if (it.isEmpty()) null else it.toIntOrNull() }
        val next = workdayLimitProblem(workdayMinutes)
            ?: weeklyLimitProblem(weeklyMinutes, cfg.legal.weeklyLimitMinutes)
            ?: retentionProblem(months)
        problem = next
        if (next == null) onSave(limitsUpdate(workdayMinutes!!, weeklyMinutes!!, months))
    }, busy = busy)
}

@Composable
private fun ColumnScope.RemotePunchTab(cfg: NomConfig, me: Me, canEdit: Boolean, busy: Boolean, onSave: (JsonObject) -> Unit) {
    var remote by remember(cfg) { mutableStateOf(cfg.remotePunchEnabled) }
    var block by remember(cfg) { mutableStateOf(cfg.blockRemoteWithoutAgreement) }
    var union by remember(cfg) { mutableStateOf(cfg.requireUnionForCollective) }
    var geolocation by remember(cfg) { mutableStateOf(cfg.remoteGeolocationEnabled) }
    var lunch by remember(cfg) { mutableStateOf(cfg.lunchPunchEnabled) }
    val hasClock = me.tenant?.punchChannels?.contains("CLOCK") ?: false

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Checada web y decisiones legales")
        Text(
            if (hasClock) {
                "Controla solo la checada desde navegador o app; los relojes físicos siguen funcionando igual."
            } else {
                "Controla la checada desde navegador o app: es el único canal remoto de este cliente."
            },
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        Toggle("Permitir checar desde la web o la app", "Para teletrabajo y personal en ruta.", remote, canEdit) {
            remote = it
        }
        InfoRow("Cuenta para la jornada", if (remote) "Sí, siempre cuenta" else "No aplica: checada web deshabilitada")
        Toggle("Ubicación en la checada", "Apagada, no se pide ni se guarda la ubicación; las ya guardadas no se borran.", geolocation, canEdit) { geolocation = it }
        Toggle("Comida en la checada", "Apagada, solo se marca entrada y salida.", lunch, canEdit) { lunch = it }
        Toggle(
            "Exigir el acuerdo de método para checar",
            "Sin el acuerdo aceptado no se puede checar desde la app ni la web.",
            block,
            canEdit,
        ) { block = it }
        Toggle("Convenio colectivo con sindicato", "Los convenios colectivos los firma el sindicato.", union, canEdit) { union = it }
    }
    if (!canEdit) {
        Notice("Puedes consultar la configuración; cambiarla requiere el permiso de configuración.", error = false)
        return
    }
    PrimaryButton("Guardar checada web", { onSave(remotePunchUpdate(remote, block, union, geolocation, lunch)) }, busy = busy)
}

@Composable
private fun Toggle(label: String, detail: String, value: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(detail, color = Brand.Muted, fontSize = 12.sp)
        }
        Switch(value, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
    }
}
