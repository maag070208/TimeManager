package com.axzydev.checklab.clocks

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.core.pdf.PdfDayRow
import com.axzydev.checklab.core.pdf.PdfMetric
import com.axzydev.checklab.core.pdf.PdfPerson
import com.axzydev.checklab.core.pdf.PdfRect
import com.axzydev.checklab.core.pdf.PdfReport
import com.axzydev.checklab.core.pdf.PdfText
import com.axzydev.checklab.core.pdf.pdfLayout
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

// ── Contenido del PDF (puro) ────────────────────────────────────────────────

class AttendancePdfReportTest {
    private val day = AttendanceDay(
        date = "2026-11-02",
        status = "ATTENDED",
        entryAt = "2026-11-02T15:55:00.000Z",
        exitAt = "2026-11-03T00:05:00.000Z",
        lunchStartAt = "2026-11-02T19:00:00.000Z",
        lunchEndAt = "2026-11-02T20:00:00.000Z",
        workedMinutes = 486,
    )

    private val summary = AttendanceSummary(
        people = 2,
        withRecords = 1,
        withoutRecords = 1,
        onSite = 0,
        workedMinutes = 486,
        lateDays = 1,
        absences = 1,
        range = AttendanceRange(
            timezone = "America/Mexico_City",
            days = (2..8).map { "2026-11-0$it" },
            today = "2026-11-05",
        ),
    )

    private fun row(statusSuffix: Boolean = true) = AttendanceRow(
        employeeId = "u1",
        employeeName = "Ana Puntual",
        employeeNumber = "0121",
        jobTitle = "Cajera",
        departmentName = "Oficina",
        active = true,
        linked = true,
        days = listOf(
            day,
            AttendanceDay(date = "2026-11-03", status = "LATE", lateMinutes = 12, entryAt = "2026-11-03T16:12:00.000Z"),
            AttendanceDay(date = "2026-11-04", status = "PENDING"),
            AttendanceDay(date = "2026-11-05", status = "NO_INFO"),
            AttendanceDay(date = "2026-11-06", status = "ABSENCE"),
        ).let { if (statusSuffix) it else it.take(1) },
        workedMinutes = 486,
    )

    @Test
    fun elReporteLlevaEncabezadoFiltrosYTotales() {
        val report = attendancePdfReport(
            rows = listOf(row()),
            summary = summary,
            period = "WEEK",
            view = "LATE",
            client = "Altamira Logística",
            generatedAt = "2026-11-19 08:14",
        )
        assertEquals("Reporte de Asistencias", report.title)
        assertEquals("Altamira Logística", report.client)
        assertEquals("Del 02 nov al 08 nov de 2026", report.period)
        assertEquals("Retardo", report.view)
        assertEquals("America/Mexico_City", report.timezone)
        assertEquals("2026-11-19 08:14", report.generatedAt)
        assertEquals(
            listOf("Personas", "Con registros", "Sin registros", "En sitio", "Horas", "Incidencias"),
            report.metrics.map { it.label },
        )
        assertEquals(listOf("2", "1", "1", "0", "8:06", "2"), report.metrics.map { it.value })
        assertEquals("CheckLab · Asistencias · Altamira Logística", report.footer)
        assertNull(report.note)
    }

    @Test
    fun cadaPersonaLlevaSusDiasConHorasYEstado() {
        val person = attendancePdfReport(listOf(row()), summary, "WEEK", "ALL", "Altamira", "2026-11-19 08:14").people.single()
        assertEquals("Ana Puntual", person.name)
        assertEquals("#0121 · Oficina · Cajera", person.detail)
        assertEquals(listOf("lun 02 nov", "mar 03 nov", "vie 06 nov"), person.days.map { it.label }, "descansos y días futuros no se imprimen")
        val first = person.days.first()
        assertEquals("09:55", first.entry)
        assertEquals("13:00", first.lunchStart)
        assertEquals("14:00", first.lunchEnd)
        assertEquals("18:05", first.exit)
        assertEquals("8:06", first.hours)
        assertEquals("Turno cerrado", first.state)
        assertEquals("Retardo 0:12", person.days[1].state)
        assertEquals("—", person.days[1].lunchStart)
        assertEquals("—", person.days[1].exit)
        assertEquals("Falta", person.days[2].state)
    }

    @Test
    fun quienNoTieneDiasSeImprimeConSuResumen() {
        val sinRegistros = row(statusSuffix = false).copy(days = emptyList(), workedMinutes = 0)
        val person = attendancePdfReport(listOf(sinRegistros), summary, "DAY", "WITHOUT_RECORDS", "Altamira", "2026-11-19 08:14").people.single()
        assertTrue(person.days.isEmpty())
        assertTrue(person.summary.startsWith("Sin registros en el periodo"))
        assertEquals("Sin registros", attendancePdfReport(listOf(sinRegistros), summary, "DAY", "WITHOUT_RECORDS", "A", "x").view)
    }

    @Test
    fun elArchivoYLaFechaDeGeneracionSeVenEnLaZonaDelCliente() {
        assertEquals("asistencias-semanal-2026-11-05.pdf", attendancePdfFileName("WEEK", "2026-11-05"))
        assertEquals("asistencias-diaria-2026-11-05.pdf", attendancePdfFileName("DAY", "2026-11-05"))
        val instant = Instant.parse("2026-11-19T16:14:00Z")
        assertEquals("2026-11-19 10:14", pdfGeneratedAt("America/Mexico_City", instant))
    }
}

class PdfLayoutTest {
    private fun report(people: Int, days: Int = 5) = PdfReport(
        title = "Reporte de Asistencias",
        client = "Altamira Logística",
        period = "Del 02 nov al 08 nov de 2026",
        view = "Semanal",
        timezone = "America/Mexico_City",
        generatedAt = "2026-11-19 08:14",
        metrics = listOf(PdfMetric("Personas", "$people"), PdfMetric("Horas", "120:30")),
        people = (1..people).map { index ->
            PdfPerson(
                name = "Persona $index",
                detail = "#01$index · Oficina",
                days = (1..days).map { day ->
                    PdfDayRow(
                        label = "lun 0$day nov",
                        entry = "08:00",
                        lunchStart = "13:00",
                        lunchEnd = "14:00",
                        exit = "17:00",
                        hours = "8:00",
                        state = "Turno cerrado",
                    )
                },
                summary = "",
            )
        },
        footer = "CheckLab · Asistencias · Altamira Logística",
    )

    @Test
    fun laPrimeraPaginaLlevaEncabezadoTablaMetricasYPie() {
        val layout = pdfLayout(report(people = 1))
        assertEquals(1, layout.pages.size)
        val texts = layout.pages.single().items.filterIsInstance<PdfText>().map { it.text }
        assertTrue(texts.contains("Reporte de Asistencias"))
        assertTrue(texts.contains("Cliente: Altamira Logística"))
        assertTrue(texts.contains("Periodo: Del 02 nov al 08 nov de 2026"))
        assertTrue(texts.contains("Vista: Semanal"))
        assertTrue(texts.contains("Zona horaria: America/Mexico_City"))
        assertTrue(texts.contains("Generado: 2026-11-19 08:14"))
        assertTrue(texts.contains("PERSONAS"))
        assertTrue(texts.contains("120:30"))
        assertTrue(texts.containsAll(listOf("Persona / día", "Entrada", "Sal. comer", "Regreso", "Salida", "Horas", "Estado")))
        assertTrue(texts.contains("Persona 1"))
        assertTrue(texts.contains("#011 · Oficina"))
        assertTrue(texts.containsAll(listOf("lun 01 nov", "08:00", "13:00", "14:00", "17:00", "8:00", "Turno cerrado")))
        assertTrue(texts.contains("Página 1 de 1"))
        assertEquals("CheckLab · Asistencias · Altamira Logística", texts.first { it.startsWith("CheckLab") })
        assertTrue(layout.pages.single().items.any { it is PdfRect })
    }

    @Test
    fun unReporteLargoSePagineaYNumeraCadaPagina() {
        val layout = pdfLayout(report(people = 60, days = 7))
        assertTrue(layout.pages.size >= 2, "60 personas no caben en una hoja")
        layout.pages.forEachIndexed { index, page ->
            val texts = page.items.filterIsInstance<PdfText>().map { it.text }
            assertTrue(texts.contains("Página ${index + 1} de ${layout.pages.size}"))
            assertTrue(texts.contains("Reporte de Asistencias"), "cada página repite el encabezado")
        }
    }

    @Test
    fun elNombreLargoSeRecortaAntesDeDibujarse() {
        val longReport = report(people = 1).copy(
            people = listOf(
                PdfPerson(
                    name = "Un nombre larguísimo ".repeat(12),
                    detail = "#001",
                    days = listOf(PdfDayRow("lun 01 nov", "08:00", "—", "—", "17:00", "9:00", "Turno cerrado")),
                    summary = "",
                ),
            ),
        )
        val names = pdfLayout(longReport).pages.single().items.filterIsInstance<PdfText>().map { it.text }
        val drawn = names.first { it.startsWith("Un nombre") }
        assertTrue(drawn.endsWith("…"))
    }
}

// ── Intento de vista desde el inicio ────────────────────────────────────────

private fun intentMock(): MockApi = MockApi { request ->
    when (request.route) {
        "departments" -> ok(ATTENDANCE_DEPARTMENTS)
        else -> ok(ATTENDANCE_PEOPLE)
    }
}

private fun intentVm(api: MockApi) = AttendanceViewModel(AttendanceApi(api.client), { LocalDate(2026, 11, 5) }) { null }

private suspend fun <T> ListViewModel<T>.settledState(): ListState<T> =
    withContext(Dispatchers.Default) { withTimeout(5_000) { state.first { it.items !is Slot.Loading } } }

@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceIntentTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        AttendanceIntent.clear()
    }

    @AfterTest
    fun tearDown() {
        AttendanceIntent.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun elIntentoSeLeeUnaSolaVezYSeLimpia() {
        assertNull(AttendanceIntent.peek())
        AttendanceIntent.open(AttendanceView.Late)
        assertEquals(AttendanceView.Late, AttendanceIntent.peek())
        assertEquals(AttendanceView.Late, AttendanceIntent.consume())
        assertNull(AttendanceIntent.peek())
        assertNull(AttendanceIntent.consume(), "un segundo consumo ya no devuelve nada")
    }

    @Test
    fun alCargarSeAplicaLaVistaPedidaYSeLimpiaElIntento() = runTest {
        val api = intentMock()
        AttendanceIntent.open(AttendanceView.Late)
        val vm = intentVm(api)
        vm.load()
        vm.settledState()
        assertEquals("LATE", vm.view)
        assertNull(AttendanceIntent.peek())
        val filters = api.requests.first { it.route == "schedules/attendance/time-clock" }.bodyJson()["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("LATE"), filters["view"])

        vm.load()
        vm.settledState()
        val again = api.requests.last { it.route == "schedules/attendance/time-clock" }.bodyJson()["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("LATE"), again["view"], "el filtro sigue aplicado pero ya no depende del intento")
        assertNull(AttendanceIntent.peek())
    }

    @Test
    fun siElIntentoEsTodosLosDiasNoCambiaNada() = runTest {
        val api = intentMock()
        AttendanceIntent.open(AttendanceView.OnTime)
        val vm = intentVm(api)
        vm.load()
        vm.settledState()
        assertEquals("ON_TIME", vm.view)
        vm.setView("ALL")
        vm.settledState()
        assertEquals("ALL", vm.view)
        assertNull(AttendanceIntent.peek())
    }
}
