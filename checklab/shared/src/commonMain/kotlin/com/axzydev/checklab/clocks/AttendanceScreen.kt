package com.axzydev.checklab.clocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.core.share.rememberFileSharer
import com.axzydev.checklab.core.share.rememberSharer
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.Radius
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.navigation.Avatar
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel

/**
 * Asistencias del administrador del cliente, con paridad con la web
 * (`web/src/features/access/report`): periodo, vistas rápidas, filtros, una
 * fila por persona con sus días, detalle del día y exportación en CSV/texto.
 */
@Composable
fun ColumnScope.AttendanceContent(vm: AttendanceViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val departments by vm.departments.collectAsState()
    val detail by vm.detail.collectAsState()
    val share by vm.share.collectAsState()
    val sharer = rememberSharer()
    val fileSharer = rememberFileSharer()
    var search by rememberSaveable { mutableStateOf(vm.query) }

    LaunchedEffect(Unit) { vm.load() }
    // La búsqueda espera a que la persona deje de escribir, como la web (350 ms).
    LaunchedEffect(search) {
        if (search.trim() == vm.query) return@LaunchedEffect
        delay(350)
        vm.setQuery(search)
    }
    LaunchedEffect(share.seq) {
        share.payload?.let { payload ->
            if (sharer.share(payload)) vm.clearShare() else vm.shareFailed(NO_SHARE_APP)
            return@LaunchedEffect
        }
        share.file?.let { file ->
            if (fileSharer.share(file)) vm.clearShare() else vm.shareFailed(NO_SHARE_FILE)
        }
    }

    PillTabs(
        ATTENDANCE_PERIODS.map(::periodTabLabel),
        ATTENDANCE_PERIODS.indexOf(vm.period).coerceAtLeast(0),
        { vm.setPeriod(ATTENDANCE_PERIODS[it]) },
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LinkButton("‹ Anterior", { vm.shift(-1) })
        Text(
            "${periodTabLabel(vm.period)} · ${vm.date}",
            Modifier.weight(1f),
            color = Brand.Muted,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
        )
        LinkButton("Siguiente ›", { vm.shift(1) })
    }
    DateField("Fecha de referencia", vm.date, vm::setDate)
    PillTabs(
        ATTENDANCE_VIEWS.map(::viewTabLabel),
        ATTENDANCE_VIEWS.indexOf(vm.view).coerceAtLeast(0),
        { vm.setView(ATTENDANCE_VIEWS[it]) },
    )

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Filtros")
        Field(
            search,
            { search = it },
            "Buscar empleado (nombre o número)",
            imeAction = ImeAction.Search,
            onDone = { vm.setQuery(search) },
        )
        if (departments.isNotEmpty()) {
            Eyebrow("Departamento")
            val options = listOf("Todos") + departments.map { it.name }
            val selected = departments.indexOfFirst { it.id == vm.departmentId } + 1
            PillTabs(options, selected.coerceIn(0, options.lastIndex), { index ->
                vm.setDepartment(if (index == 0) "" else departments[index - 1].id)
            })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Incluir bajas", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("Personas dadas de baja que tienen registros en el periodo", color = Brand.Muted, fontSize = 11.5.sp)
            }
            Switch(
                checked = vm.includeInactive,
                onCheckedChange = vm::setIncludeInactive,
                colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk),
            )
        }
    }

    share.error?.let { Notice(it) }

    ListFrame(state) { data ->
        val summary = data.summary
        val timezone = summary.range.timezone
        val focus = focusIndex(vm.period, summary.range.days, summary.range.today)
        val focusToday = focusIsToday(vm.period, summary.range.days, summary.range.today)
        val multiDay = vm.period != "DAY"

        AttendanceSummaryCard(
            summary = summary,
            period = vm.period,
            view = vm.view,
            onView = vm::setView,
            shareBusy = share.busy,
            onCsv = vm::shareCsv,
            onSummary = vm::shareSummary,
            onPdf = vm::sharePdf,
            hasMore = data.hasMore,
            onMore = vm::more,
        )

        if (data.rows.isEmpty()) {
            BentoCard(Modifier.fillMaxWidth()) {
                Text("No hay personas con estos filtros. Prueba con otro departamento o quita la vista rápida.", color = Brand.Muted)
            }
        }
        if (multiDay && focus >= 0 && data.rows.isNotEmpty()) {
            PunchLabels(focusToday)
        }
        data.rows.forEach { row ->
            AttendancePersonCard(
                row = row,
                multiDay = multiDay,
                week = vm.period == "WEEK",
                focus = focus,
                today = summary.range.today,
                timezone = timezone,
                onDay = { day -> vm.openDay(row, day) },
            )
        }
        if (multiDay && data.rows.isNotEmpty()) AttendanceLegend()
    }

    detail?.let { sheet ->
        val timezone = (state.items as? Slot.Ready<AttendanceData>)?.value?.summary?.range?.timezone
            ?: "America/Mexico_City"
        AttendanceDaySheet(sheet, timezone, vm::closeDay)
    }
}

@Composable
private fun AttendanceSummaryCard(
    summary: AttendanceSummary,
    period: String,
    view: String,
    onView: (String) -> Unit,
    shareBusy: Boolean,
    onCsv: () -> Unit,
    onSummary: () -> Unit,
    onPdf: () -> Unit,
    hasMore: Boolean,
    onMore: () -> Unit,
) {
    val incidents = summary.lateDays + summary.absences + summary.withoutExit + summary.withoutEntry
    val incidentParts = buildList {
        if (summary.lateDays > 0) add(plural(summary.lateDays, "retardo", "retardos"))
        if (summary.absences > 0) add(plural(summary.absences, "falta", "faltas"))
        if (summary.withoutExit > 0) add(plural(summary.withoutExit, "sin salida", "sin salida"))
        if (summary.withoutEntry > 0) add(plural(summary.withoutEntry, "sin entrada", "sin entrada"))
    }
    val activeView = { target: String -> if (view == target) "ALL" else target }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Resumen del periodo")
        Text(rangeLabel(period, summary.range.days), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "Zona horaria: ${summary.range.timezone} · ${summary.people} personas",
            color = Brand.Muted,
            fontSize = 11.5.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttendanceTile("En sitio", "${summary.onSite}", Brand.MintInk, view == "ON_SITE", Modifier.weight(1f)) {
                onView(activeView("ON_SITE"))
            }
            AttendanceTile("Con registros", "${summary.withRecords}", Brand.Ink, view == "ALL", Modifier.weight(1f)) {
                onView("ALL")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttendanceTile(
                "Sin registros",
                "${summary.withoutRecords}",
                if (summary.withoutRecords > 0) Brand.AmberInk else Brand.Muted,
                view == "WITHOUT_RECORDS",
                Modifier.weight(1f),
            ) { onView(activeView("WITHOUT_RECORDS")) }
            AttendanceTile("Horas totales", workedTime(summary.workedMinutes), Brand.Ink, false, Modifier.weight(1f))
        }
        AttendanceTile(
            "Incidencias",
            "$incidents",
            if (incidents > 0) Brand.Rose else Brand.Muted,
            view == "INCIDENTS",
            Modifier.fillMaxWidth(),
        ) { onView(activeView("INCIDENTS")) }
        Text(
            if (incidentParts.isEmpty()) "Sin incidencias en el periodo." else incidentParts.joinToString(" · "),
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        if (summary.people > 0) {
            Text(
                "Toca una persona para filtrar; toca un día para ver el detalle de la jornada.",
                color = Brand.Muted,
                fontSize = 11.5.sp,
            )
        }
        ButtonPair("Compartir CSV", onCsv, "Compartir resumen", onSummary, busy = shareBusy)
        SecondaryButton("Exportar PDF del periodo", onPdf)
        if (hasMore) LinkButton("Cargar más personas", onMore)
    }
}

@Composable
private fun AttendanceTile(
    label: String,
    value: String,
    accent: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val clickable = if (onClick == null) {
        modifier
    } else {
        modifier
            .clip(RoundedCornerShape(Radius.Control))
            .clickable(role = Role.Button, onClick = onClick)
    }
    Kpi(label, value, clickable, accent = accent, tint = if (active) Brand.MintSoft else Brand.Paper)
}

@Composable
private fun PunchLabels(today: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp)) {
        listOf(
            if (today) "Entrada hoy" else "Entrada",
            "Salida a comer",
            "Regreso",
            if (today) "Salida hoy" else "Salida",
        ).forEach { label ->
            Text(
                label,
                Modifier.weight(1f),
                color = Brand.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun AttendancePersonCard(
    row: AttendanceRow,
    multiDay: Boolean,
    week: Boolean,
    focus: Int,
    today: String,
    timezone: String,
    onDay: (AttendanceDay) -> Unit,
) {
    val focusDay = row.days.getOrNull(focus)
    val badges = if (focusDay != null) listOf(focusBadge(focusDay, row.onSite)) else counterBadges(row)

    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(row.employeeName, 30)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    row.employeeName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    attendanceSubtitle(row),
                    color = Brand.Muted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            badges.take(2).forEach { badge ->
                Box(Modifier.padding(start = 6.dp)) { TonePill(badge) }
            }
        }
        if (multiDay) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.days.forEach { day ->
                    AttendanceDayCell(day, week, day.date == today) { onDay(day) }
                }
            }
        }
        if (focusDay != null) {
            Row(Modifier.fillMaxWidth()) {
                PunchValue(clockInDay(focusDay.entryAt, focusDay.date, timezone), Modifier.weight(1f))
                PunchValue(clockInDay(focusDay.lunchStartAt, focusDay.date, timezone), Modifier.weight(1f))
                PunchValue(clockInDay(focusDay.lunchEndAt, focusDay.date, timezone), Modifier.weight(1f))
                PunchValue(clockInDay(focusDay.exitAt, focusDay.date, timezone), Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Trabajado ${workedTime(row.workedMinutes)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Brand.Ink,
            )
            if (row.onSite) Text(" · En sitio", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Brand.MintInk)
        }
    }
}

@Composable
private fun PunchValue(value: String, modifier: Modifier) {
    Text(
        value,
        modifier,
        textAlign = TextAlign.Center,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = if (value == "—") Brand.Muted else Brand.Ink,
    )
}

@Composable
private fun AttendanceDayCell(day: AttendanceDay, week: Boolean, isToday: Boolean, onClick: () -> Unit) {
    val (tint, content) = dayColors(day.status)
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .size(width = if (week) 38.dp else 28.dp, height = if (week) 46.dp else 38.dp)
            .clip(shape)
            .background(tint)
            .then(if (isToday) Modifier.border(BorderStroke(2.dp, Brand.Navy), shape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = "${shortDay(day.date)}: ${statusLabel(day.status)}", onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (week) {
            Text(weekdayLetter(day.date).uppercase(), color = content, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(dayNumber(day.date), color = content, fontSize = 9.sp)
        } else {
            Text(dayNumber(day.date), color = content, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AttendanceLegend() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "ATTENDED" to "Asistió",
            "LATE" to "Retardo",
            "ABSENCE" to "Falta",
            "PENDING" to "Pendiente / descanso",
        ).forEach { (status, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(dayColors(status).first))
                Text(label, color = Brand.Muted, fontSize = 10.5.sp, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

private fun dayColors(status: String): Pair<Color, Color> = when (status) {
    "ATTENDED" -> Brand.MintSoft to Brand.MintInk
    "LATE" -> Brand.AmberSoft to Brand.AmberInk
    "ABSENCE" -> Brand.RoseSoft to Brand.Rose
    "PENDING" -> Brand.Surface to Brand.Muted
    else -> Brand.Paper to Brand.Muted
}

private fun attendanceSubtitle(row: AttendanceRow): String = buildList {
    row.employeeNumber?.let { add("#$it") }
    add(row.departmentName ?: "Sin departamento")
    row.jobTitle?.let { add(it) }
    if (!row.active) add("Baja")
    if (!row.linked) add("Sin vincular")
}.joinToString(" · ")

@Composable
private fun TonePill(badge: AttendanceBadge) {
    val (color, tint) = when (badge.tone) {
        AttendanceTone.Good -> Brand.MintInk to Brand.MintSoft
        AttendanceTone.Warn -> Brand.AmberInk to Brand.AmberSoft
        AttendanceTone.Bad -> Brand.Rose to Brand.RoseSoft
        AttendanceTone.Neutral -> Brand.Muted to Brand.Paper
    }
    Pill(badge.text, color, tint)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttendanceDaySheet(detail: AttendanceDetail, timezone: String, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.Paper) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(detail.employeeName, style = MaterialTheme.typography.titleMedium)
            Text(
                "${longDate(detail.day.date)} · ${statusLabel(detail.day.status)}",
                color = Brand.Muted,
                fontSize = 12.5.sp,
            )
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Jornada")
                InfoRow("Entrada", clockInDay(detail.day.entryAt, detail.day.date, timezone))
                InfoRow("Salida a comer", clockInDay(detail.day.lunchStartAt, detail.day.date, timezone))
                InfoRow("Regreso de comer", clockInDay(detail.day.lunchEndAt, detail.day.date, timezone))
                InfoRow("Salida", clockInDay(detail.day.exitAt, detail.day.date, timezone))
                InfoRow("Tiempo trabajado", workedTime(detail.day.workedMinutes))
                InfoRow("Retardo", if (detail.day.lateMinutes > 0) workedTime(detail.day.lateMinutes) else "Sin retardo")
                incidentLabel(detail.day.incident)?.let { InfoRow("Incidencia", it) }
                if (detail.day.onSite) {
                    Text("Sigue en sitio: el tiempo trabajado incluye lo transcurrido hasta ahora.", color = Brand.MintInk, fontSize = 12.sp)
                }
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Sesiones")
                when {
                    detail.loading -> {
                        Skeleton(Modifier.fillMaxWidth(0.7f), 14)
                        Skeleton(Modifier.fillMaxWidth(0.5f), 14)
                    }
                    detail.error != null -> Notice(detail.error)
                    detail.sessions.isEmpty() -> Text("Sin sesiones registradas ese día.", color = Brand.Muted)
                    else -> detail.sessions.forEach { session ->
                        InfoRow(
                            "${clockInDay(session.entryAt, detail.day.date, timezone)} – ${clockInDay(session.exitAt, detail.day.date, timezone)}",
                            listOfNotNull(
                                workedTime(session.workedMinutes),
                                incidentLabel(session.incident),
                            ).joinToString(" · "),
                        )
                    }
                }
            }
            LinkButton("Cerrar", onClose)
        }
    }
}

private const val NO_SHARE_APP =
    "Este equipo no tiene una app para compartir. Intenta de nuevo o comparte el resumen desde otro dispositivo."
private const val NO_SHARE_FILE =
    "No se pudo abrir el menú para compartir el PDF. Intenta de nuevo; el CSV sigue disponible."
