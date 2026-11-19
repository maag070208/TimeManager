package com.axzydev.checklab.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.clocks.AttendanceIntent
import com.axzydev.checklab.clocks.AttendanceView
import com.axzydev.checklab.core.time.formatMinutes
import com.axzydev.checklab.core.time.timeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.Radius
import com.axzydev.checklab.navigation.Avatar
import org.koin.compose.viewmodel.koinViewModel

/** Bloques del inicio del cliente; el marco (barra y drawer) lo pone `AppShell`. */
@Composable
fun ColumnScope.HomeContent(
    me: Me,
    onOpenSection: (String) -> Unit = {},
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val blocks = homeBlocks(me)
    LaunchedEffect(me.id) { viewModel.load(me) }

    if (!blocks.any) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Bienvenido")
            Text("Tu cuenta aún no tiene pantallas asignadas. Pide acceso a tu administrador.", color = Brand.Muted)
        }
    } else {
        if (blocks.attendance) SlotView(state.attendance) { AttendanceHero(it, me, onOpenSection) }
        QuickAccessCard(me, onOpenSection)
        PendingCard(me, blocks, state, onOpenSection)
        if (blocks.people) SlotView(state.people) { PeopleCard(it) }
        if (blocks.records) SlotView(state.records) { RecordsCard(it, onOpenSection) }
        if (blocks.overtime) SlotView(state.overtime) { OvertimeCard(it, onOpenSection) }
        if (blocks.setup) SlotView(state.setup) { SetupCard(it, me, onOpenSection) }
        LinkButton("Actualizar", { viewModel.load(me) }, Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun <T> SlotView(slot: Slot<T>, content: @Composable (T) -> Unit) {
    when (slot) {
        Slot.Hidden -> Unit
        Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
        is Slot.Failed -> Notice(slot.message)
        is Slot.Ready -> content(slot.value)
    }
}

/**
 * Hoy en tres lecturas que no se mezclan: cuántos de los programados llegaron
 * (a tiempo + con retardo), cómo llegaron y quién sigue adentro (quien ya
 * terminó su turno llegó, pero ya no está en sitio). Los tres recuadros abren
 * Asistencias, como en la web.
 */
@Composable
private fun AttendanceHero(data: AttendanceToday, me: Me, onOpen: (String) -> Unit) {
    val c = data.summary()
    val target = attendanceSection(me)
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Hoy")
                Text(longDateEs(data.date), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Pill("${c.onSite} en sitio ahora", Brand.MintInk, Brand.MintSoft)
        }
        if (c.scheduled == 0) {
            Text("Sin checadas hoy", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${c.arrived}", style = MaterialTheme.typography.headlineLarge)
                Text(" de ${c.scheduled} llegaron", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
            }
            LinearProgressIndicator(
                progress = { c.progress },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = Brand.Mint,
                trackColor = Brand.Line,
                drawStopIndicator = {},
            )
            if (c.finished > 0) {
                Text(
                    "${c.finished} ya terminaron su turno · ${c.onSite} siguen en sitio",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand.Muted,
                )
            }
        }
        // Los recuadros abren Asistencias ya filtrada por su vista (intento de un solo uso).
        val openView: (AttendanceView) -> (() -> Unit) = { requested ->
            {
                if (target == "attendance") AttendanceIntent.open(requested)
                onOpen(target)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttendanceStat("A tiempo", "${c.onTime}", Brand.MintInk, Brand.MintSoft, openView(AttendanceView.OnTime))
            AttendanceStat("Con retardo", "${c.late}", Brand.AmberInk, Brand.AmberSoft, openView(AttendanceView.Late))
            AttendanceStat("Sin llegar", "${c.missing}", Brand.Rose, Brand.RoseSoft, openView(AttendanceView.Absent))
        }
        val pending = data.rows.filter { it.status == "NOT_ARRIVED" }.sortedBy { it.scheduledStartAt.orEmpty() } +
            data.rows.filter { it.status == "LATE" }.sortedByDescending { it.lateMin }
        if (pending.isNotEmpty()) {
            Eyebrow(if (c.missing > 0) "Quién falta" else "Retardos de hoy", color = Brand.Muted)
            pending.take(4).forEach { PendingPersonRow(it, data.timezone, target, onOpen) }
            if (pending.size > 4) Text("y ${pending.size - 4} más", color = Brand.Muted, fontSize = 12.sp)
        }
        LinkButton(if (me.can("time_clock.view")) "Ver asistencias" else "Ver mi jornada", { onOpen(target) })
    }
}

@Composable
private fun RowScope.AttendanceStat(
    label: String,
    value: String,
    accent: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(Radius.Control))
            .background(tint)
            .clickable(role = Role.Button, onClickLabel = "Abrir asistencias", onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Brand.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, color = accent)
    }
}

@Composable
private fun PendingPersonRow(row: AttendanceRow, timezone: String, target: String, onOpen: (String) -> Unit) {
    val time = row.scheduledStartAt?.let { timeInZone(it, timezone) }
    val detail = listOfNotNull(
        row.departmentName,
        if (row.status == "LATE") {
            row.lateMin.takeIf { it > 0 }?.let { "${formatMinutes(it)} de retardo" } ?: "Checó tarde"
        } else {
            time?.let { "Entra $it" }
        },
    ).joinToString(" · ").ifBlank { null }
    ListRow(
        title = row.name,
        detail = detail,
        status = if (row.status == "LATE") "Retardo" else "Sin llegar",
        statusColor = if (row.status == "LATE") Brand.AmberInk else Brand.Rose,
        statusTint = if (row.status == "LATE") Brand.AmberSoft else Brand.RoseSoft,
        leading = { Avatar(row.name, 30) },
        onClick = { onOpen(target) },
    )
}

@Composable
private fun QuickAccessCard(me: Me, onOpen: (String) -> Unit) {
    val actions = quickActions(me)
    if (actions.isEmpty()) return
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Accesos rápidos")
        actions.forEach { action -> ListRow(title = action.label, onClick = { onOpen(action.section) }) }
    }
}

/** Lo pendiente de hoy, cada renglón abre la sección que lo resuelve. */
@Composable
private fun PendingCard(me: Me, blocks: HomeBlocks, state: HomeState, onOpen: (String) -> Unit) {
    val relevant: List<Slot<*>> = buildList {
        if (blocks.attendance) add(state.attendance)
        if (blocks.overtime) add(state.overtime)
        if (blocks.records) add(state.records)
        if (blocks.setup) add(state.setup)
    }
    if (relevant.isEmpty()) return
    if (relevant.any { it is Slot.Loading || it is Slot.Hidden }) {
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    val items = pendingItems(me, state)
    if (items.isEmpty()) {
        if (relevant.all { it is Slot.Ready }) {
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Pendientes")
                Notice("Todo al día: nada pendiente por hoy.", error = false)
            }
        }
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Pendientes")
        items.forEach { item ->
            ListRow(
                title = item.title,
                detail = item.detail,
                status = item.status,
                statusColor = toneColor(item.tone),
                statusTint = toneTint(item.tone),
                onClick = item.section?.let { section -> { onOpen(section) } },
            )
        }
    }
}

@Composable
private fun PeopleCard(data: PeopleWidget) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Personal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Activos", "${data.active}", Modifier.weight(1f))
            Kpi("Altas del mes", "${data.hiresThisMonth}", Modifier.weight(1f), accent = Brand.MintInk)
            Kpi("Bajas del mes", "${data.departuresThisMonth}", Modifier.weight(1f))
        }
        val dates = data.birthdays.map { Triple(it.date, it.name, "Cumpleaños") } +
            data.anniversaries.map { Triple(it.date, it.name, if (it.years == 1) "1 año" else "${it.years} años") }
        if (dates.isEmpty()) {
            Text("Sin fechas próximas.", color = Brand.Muted, fontSize = 13.sp)
        } else {
            Eyebrow("Fechas próximas", color = Brand.Muted)
            dates.sortedBy { it.first }.take(5).forEach { (date, name, extra) ->
                ListRow(title = name, detail = "${shortDateEs(date)} · $extra")
            }
        }
    }
}

@Composable
private fun RecordsCard(data: HrRecordsWidget, onOpen: (String) -> Unit) {
    val s = data.summary
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Eyebrow("Expedientes") }
            LinkButton("Ver", { onOpen("employeeRecords") })
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${s.complete}", style = MaterialTheme.typography.headlineLarge)
            Text(" / ${s.employees} completos", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
        }
        LinearProgressIndicator(
            progress = { if (s.employees == 0) 0f else s.complete.toFloat() / s.employees },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = Brand.Mint,
            trackColor = Brand.Line,
            drawStopIndicator = {},
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Falta documento", "${s.missingRequired}", Modifier.weight(1f), accent = Brand.Rose, tint = Brand.RoseSoft)
            Kpi("Faltan datos", "${s.missingFields}", Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
        }
        if (s.missingDocuments > 0) {
            Pill("${countPeople(s.missingDocuments)} con documentos opcionales pendientes", Brand.AmberInk, Brand.AmberSoft)
        }
    }
}

@Composable
private fun OvertimeCard(data: OvertimeWeek, onOpen: (String) -> Unit) {
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Eyebrow("Tiempo extra de la semana") }
            LinkButton("Ver", { onOpen("overtime") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Por aprobar", formatMinutes(data.pendingExtraMin), Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
            Kpi("Aprobado", formatMinutes(data.approvedExtraMin), Modifier.weight(1f), accent = Brand.MintInk, tint = Brand.MintSoft)
        }
        if (data.topPending.isEmpty()) {
            Text("Nadie tiene horas extra pendientes.", color = Brand.Muted, fontSize = 13.sp)
        } else {
            Eyebrow("Más horas por aprobar", color = Brand.Muted)
            data.topPending.take(4).forEach { row ->
                ListRow(
                    title = row.name,
                    detail = row.departmentName,
                    status = formatMinutes(row.pendingExtraMin),
                    statusColor = Brand.AmberInk,
                    statusTint = Brand.AmberSoft,
                    leading = { Avatar(row.name, 30) },
                )
            }
        }
    }
}

@Composable
private fun SetupCard(data: SetupGapsWidget, me: Me, onOpen: (String) -> Unit) {
    val schedules = "schedulesAssign".takeIf { me.can("schedules.view") }
    val clocks = "clockDashboard".takeIf { me.can("time_clocks.manage") || me.can("time_clock.write") }
    val rows = buildList {
        if (data.personalWithoutSchedule > 0) add(Triple("Personas sin horario asignado", data.personalWithoutSchedule, schedules))
        if (data.personalWithoutClock > 0) add(Triple("Personas sin reloj vinculado", data.personalWithoutClock, clocks))
        if (data.unlinkedClockNumbers > 0) add(Triple("Números de reloj sin vincular", data.unlinkedClockNumbers, clocks))
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Pendientes de configuración")
        Text("Para que la asistencia empiece a calcularse.", color = Brand.Muted, fontSize = 13.sp)
        if (rows.isEmpty()) {
            Notice("Configuración completa.", error = false)
        } else {
            rows.forEach { (label, value, section) ->
                ListRow(
                    title = label,
                    status = "$value",
                    statusColor = Brand.AmberInk,
                    statusTint = Brand.AmberSoft,
                    onClick = section?.let { target -> { onOpen(target) } },
                )
            }
        }
    }
}

private fun toneColor(tone: PendingTone): Color = when (tone) {
    PendingTone.INFO -> Brand.Navy
    PendingTone.SUCCESS -> Brand.MintInk
    PendingTone.WARNING -> Brand.AmberInk
    PendingTone.DANGER -> Brand.Rose
}

private fun toneTint(tone: PendingTone): Color = when (tone) {
    PendingTone.INFO -> Brand.Paper
    PendingTone.SUCCESS -> Brand.MintSoft
    PendingTone.WARNING -> Brand.AmberSoft
    PendingTone.DANGER -> Brand.RoseSoft
}
