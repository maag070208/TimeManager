package com.axzydev.checklab.home

import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.time.formatMinutes
import com.axzydev.checklab.navigation.MY_WORKDAY
import kotlinx.datetime.LocalDate

/** Bloques del inicio con los mismos permisos que el inicio web (`web/src/entities/permission/model/screens.ts`). */
data class HomeBlocks(
    val attendance: Boolean,
    val people: Boolean,
    val records: Boolean,
    val overtime: Boolean,
    val setup: Boolean,
) {
    val any: Boolean get() = attendance || people || records || overtime || setup
}

fun homeBlocks(me: Me): HomeBlocks = HomeBlocks(
    attendance = me.can("attendance.view"),
    people = me.can("hr.records"),
    records = me.can("hr.records"),
    overtime = me.can("overtime.view"),
    setup = me.can("time_clock.link"),
)

/** Sección que abre la asistencia: sin `time_clock.view` no hay Asistencias y se cae a Mi jornada. */
fun attendanceSection(me: Me): String = if (me.can("time_clock.view")) "attendance" else MY_WORKDAY

data class QuickAction(val label: String, val section: String)

/** Accesos rápidos del inicio; cada uno solo si el rol ve esa sección del menú. */
fun quickActions(me: Me): List<QuickAction> = listOfNotNull(
    QuickAction("Asistencia", attendanceSection(me)).takeIf { me.can("time_clock.view") },
    QuickAction("Personal", "employees").takeIf { me.can("hr.records") || me.can("users.view") },
    QuickAction("Horarios", "schedules").takeIf { me.can("schedules.view") },
    QuickAction("Tiempo extra", "overtime").takeIf { me.can("overtime.view") },
    QuickAction("Pre Nómina", "payroll").takeIf { me.can("payroll.view") },
)

enum class PendingTone { INFO, SUCCESS, WARNING, DANGER }

data class PendingItem(
    val title: String,
    val detail: String? = null,
    val status: String? = null,
    val tone: PendingTone = PendingTone.WARNING,
    /** Sección del menú que atiende el pendiente; `null` si el rol no la ve. */
    val section: String? = null,
)

/** Lo que RH necesita atender hoy, de la sección más urgente a la menos: sale solo de los bloques listos. */
fun pendingItems(me: Me, state: HomeState): List<PendingItem> = buildList {
    (state.attendance as? Slot.Ready<AttendanceToday>)?.value?.let { a ->
        if (a.counts.NOT_ARRIVED > 0) {
            add(
                PendingItem(
                    title = "${countPeople(a.counts.NOT_ARRIVED)} sin llegar",
                    detail = "Ya pasó su hora de entrada y no han checado.",
                    status = "Asistencia",
                    tone = PendingTone.DANGER,
                    section = attendanceSection(me),
                ),
            )
        }
        if (a.counts.LATE > 0) {
            val worst = a.rows.filter { it.status == "LATE" }.maxOfOrNull { it.lateMin } ?: 0
            add(
                PendingItem(
                    title = "${countPeople(a.counts.LATE)} con retardo",
                    detail = worst.takeIf { it > 0 }?.let { "El mayor retardo es de ${formatMinutes(it)}." },
                    status = "Asistencia",
                    tone = PendingTone.WARNING,
                    section = attendanceSection(me),
                ),
            )
        }
    }
    (state.overtime as? Slot.Ready<OvertimeWeek>)?.value?.let { o ->
        if (o.pendingExtraMin > 0) {
            add(
                PendingItem(
                    title = "${formatMinutes(o.pendingExtraMin)} de tiempo extra por aprobar",
                    detail = o.topPending.takeIf { it.isNotEmpty() }?.let { "${countPeople(it.size)} con horas pendientes." },
                    status = "Tiempo extra",
                    tone = PendingTone.WARNING,
                    section = "overtime".takeIf { me.can("overtime.view") },
                ),
            )
        }
    }
    (state.records as? Slot.Ready<HrRecordsWidget>)?.value?.let { r ->
        val s = r.summary
        val incomplete = s.employees - s.complete
        if (incomplete > 0) {
            val detail = listOfNotNull(
                s.missingRequired.takeIf { it > 0 }?.let { "${countPeople(it)} sin documentos obligatorios" },
                s.missingDocuments.takeIf { it > 0 }?.let { "${countPeople(it)} sin documentos opcionales" },
                s.missingFields.takeIf { it > 0 }?.let { "${countPeople(it)} con datos personales incompletos" },
            ).joinToString(" · ").ifBlank { null }
            add(
                PendingItem(
                    title = "${countPeople(incomplete)} con expediente incompleto",
                    detail = detail,
                    status = "Expedientes",
                    tone = if (s.missingRequired > 0) PendingTone.DANGER else PendingTone.WARNING,
                    section = "employeeRecords".takeIf { me.can("hr.records") },
                ),
            )
        }
    }
    (state.setup as? Slot.Ready<SetupGapsWidget>)?.value?.let { g ->
        val schedules = "schedulesAssign".takeIf { me.can("schedules.view") }
        val clocks = "clockDashboard".takeIf { me.can("time_clocks.manage") || me.can("time_clock.write") }
        if (g.personalWithoutSchedule > 0) {
            add(
                PendingItem(
                    title = "${countPeople(g.personalWithoutSchedule)} sin horario asignado",
                    detail = "Sin horario no se calcula su asistencia.",
                    status = "Horarios",
                    tone = PendingTone.WARNING,
                    section = schedules,
                ),
            )
        }
        if (g.personalWithoutClock > 0) {
            add(
                PendingItem(
                    title = "${countPeople(g.personalWithoutClock)} sin reloj vinculado",
                    detail = "No hay forma de saber si checaron.",
                    status = "Relojes",
                    tone = PendingTone.WARNING,
                    section = clocks,
                ),
            )
        }
        if (g.unlinkedClockNumbers > 0) {
            add(
                PendingItem(
                    title = if (g.unlinkedClockNumbers == 1) "1 número de reloj sin vincular" else "${g.unlinkedClockNumbers} números de reloj sin vincular",
                    detail = "Checadas que no se cruzan con una persona.",
                    status = "Relojes",
                    tone = PendingTone.WARNING,
                    section = clocks,
                ),
            )
        }
    }
}

/** `1 persona` / `3 personas`, con la concordancia que espera la UI. */
fun countPeople(count: Int): String = if (count == 1) "1 persona" else "$count personas"

private val WEEKDAYS_ES = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val MONTHS_ES = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

/** `2026-11-18` → `miércoles 18 de noviembre`, la fecha del inicio web. */
fun longDateEs(iso: String): String = runCatching {
    val day = LocalDate.parse(iso)
    "${WEEKDAYS_ES[day.dayOfWeek.ordinal]} ${day.day} de ${MONTHS_ES[day.month.ordinal]}"
}.getOrDefault(iso)

/** `2026-11-20` → `20 nov`, para cumpleaños y aniversarios próximos. */
fun shortDateEs(iso: String): String = runCatching {
    val day = LocalDate.parse(iso)
    "${day.day} ${MONTHS_ES[day.month.ordinal].take(3)}"
}.getOrDefault(iso)
