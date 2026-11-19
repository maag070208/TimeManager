package com.axzydev.checklab.clocks

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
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
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CLIENT_TODAY = "2026-11-05"

private fun attendanceMock(): MockApi =
    MockApi { request ->
        when (request.route) {
            "schedules/attendance/time-clock" -> {
                val page = (request.bodyJson()["page"] as JsonPrimitive).int
                ok(if (page == 1) ATTENDANCE_PEOPLE else ATTENDANCE_PEOPLE_MORE)
            }
            "time-clock/report/export" -> ok(ATTENDANCE_EXPORT)
            "time-clock/report" -> ok(ATTENDANCE_SESSIONS)
            "departments" -> ok(ATTENDANCE_DEPARTMENTS)
            else -> ok("{}")
        }
    }

private fun attendanceVm(api: MockApi) = AttendanceViewModel(AttendanceApi(api.client), { LocalDate(2026, 11, 5) }) { null }

/** Última petición de la tabla (las de departamentos y export van por otra ruta). */
private fun MockApi.lastPage() = requests.last { it.route == "schedules/attendance/time-clock" }

// ── Request y parseo ────────────────────────────────────────────────────────

class AttendanceRequestTest {
    @Test
    fun laTablaSePideConPeriodoVistaYFiltrosEnElCuerpo() = runTest {
        val api = MockApi { ok(ATTENDANCE_PEOPLE) }
        AttendanceApi(api.client).page(
            2,
            ATTENDANCE_PAGE_SIZE,
            attendanceFilters("WEEK", CLIENT_TODAY, "LATE", "d1", "  karla  ", false),
        )
        assertEquals("schedules/attendance/time-clock", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(2), body["page"])
        assertEquals(JsonPrimitive(50), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("WEEK"), filters["period"])
        assertEquals(JsonPrimitive(CLIENT_TODAY), filters["date"])
        assertEquals(JsonPrimitive(false), filters["includeInactive"])
        assertEquals(JsonPrimitive("LATE"), filters["view"])
        assertEquals(JsonPrimitive("d1"), filters["departmentId"])
        assertEquals(JsonPrimitive("karla"), filters["q"], "la búsqueda va recortada")
        assertFalse("sort" in body.keys, "el orden por defecto es por nombre, no se manda")
    }

    @Test
    fun sinVistaNiFiltrosOpcionalesNoMandaClavesVacias() {
        val filters = attendanceFilters("WEEK", CLIENT_TODAY, null, "", "   ", false)
        assertEquals(setOf("period", "date", "includeInactive"), filters.keys)
        assertEquals(JsonPrimitive(false), filters["includeInactive"])
    }

    @Test
    fun elCsvUsaLosFiltrosDeLaBarraSinLaVistaYOrdenaPorEntrada() = runTest {
        val api = MockApi { ok(ATTENDANCE_EXPORT) }
        AttendanceApi(api.client).export("WEEK", CLIENT_TODAY, "d1", "karla", true)
        assertEquals("time-clock/report/export", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(1), body["page"])
        assertEquals(JsonPrimitive(100), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(setOf("period", "date", "includeInactive", "departmentId", "q"), filters.keys, "el export no lleva la vista")
        assertEquals(JsonPrimitive(true), filters["includeInactive"])
        val sort = body["sort"]!!.jsonObject
        assertEquals(JsonPrimitive("entryAt"), sort["key"])
        assertEquals(JsonPrimitive("desc"), sort["direction"])
    }

    @Test
    fun elDetalleDeUnDiaPideLasSesionesDeEsaPersona() = runTest {
        val api = MockApi { ok(ATTENDANCE_SESSIONS) }
        AttendanceApi(api.client).daySessions("2026-11-03", "puntual")
        assertEquals("time-clock/report", api.last.route)
        val filters = api.last.bodyJson()["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("DAY"), filters["period"])
        assertEquals(JsonPrimitive("2026-11-03"), filters["date"])
        assertEquals(JsonPrimitive("puntual"), filters["employeeId"])
    }

    @Test
    fun losDepartamentosDelFiltroIncluyenLasBajas() = runTest {
        val api = MockApi { ok(ATTENDANCE_DEPARTMENTS) }
        val departments = AttendanceApi(api.client).departments()
        assertEquals("departments", api.last.route)
        assertEquals("true", api.last.url.parameters["includeInactive"])
        assertEquals(listOf("Oficina", "Almacén"), departments.map { it.name })
    }

    @Test
    fun laRespuestaRealSeLeeConSusDiasYResumen() = runTest {
        val api = MockApi { ok(ATTENDANCE_PEOPLE) }
        val page = AttendanceApi(api.client).page(1, 50, attendanceFilters("WEEK", CLIENT_TODAY, "ALL", "", "", false))
        assertEquals(7, page.summary.range.days.size)
        assertEquals(CLIENT_TODAY, page.summary.range.today)
        assertEquals("America/Mexico_City", page.summary.range.timezone)
        assertEquals(2, page.total)
        assertEquals(2, page.summary.people)
        assertEquals(786, page.summary.workedMinutes)
        assertEquals(1, page.summary.onSite)

        val ana = page.data.first()
        assertEquals("Ana Puntual", ana.employeeName)
        assertEquals("Oficina", ana.departmentName)
        assertEquals(
            listOf("ATTENDED", "LATE", "ATTENDED", "PENDING", "REST", "NO_INFO", "PENDING"),
            ana.days.map { it.status },
        )
        val conComida = ana.days.first()
        assertEquals("2026-11-02T19:00:00.000Z", conComida.lunchStartAt)
        assertEquals("2026-11-02T20:00:00.000Z", conComida.lunchEndAt)
        assertEquals(486, conComida.workedMinutes)
        assertTrue(ana.days[1].onSite)
        assertEquals(12, ana.days[1].lateMinutes)
        assertEquals("ENTRY_WITHOUT_EXIT", ana.days[2].incident)

        val sinVinculo = page.data.last()
        assertFalse(sinVinculo.active)
        assertFalse(sinVinculo.linked)
        assertNull(sinVinculo.departmentName)
    }

    @Test
    fun elErrorDelApiLlegaConSuMensajeYSuCodigo() = runTest {
        val api = MockApi { fail(400, "INVALID_REPORT_DATE", "La fecha del reporte no es válida") }
        val error = assertFailsWith<ApiException> {
            AttendanceApi(api.client).page(1, 50, attendanceFilters("WEEK", "2026-99-99", null, "", "", false))
        }
        assertEquals("INVALID_REPORT_DATE", error.code)
        assertEquals("La fecha del reporte no es válida", error.message)
    }
}

// ── Reglas de presentación (puras) ──────────────────────────────────────────

class AttendancePeriodTest {
    @Test
    fun elPeriodoAvanzaYRetrocedeComoLaWeb() {
        assertEquals("2026-11-06", shiftAttendanceDate("2026-11-05", "DAY", 1))
        assertEquals("2026-11-04", shiftAttendanceDate("2026-11-05", "DAY", -1))

        assertEquals("2026-11-12", shiftAttendanceDate("2026-11-05", "WEEK", 1))
        assertEquals("2026-10-29", shiftAttendanceDate("2026-11-05", "WEEK", -1))

        assertEquals("2026-11-16", shiftAttendanceDate("2026-11-05", "FORTNIGHT", 1))
        assertEquals("2026-10-16", shiftAttendanceDate("2026-11-05", "FORTNIGHT", -1))
        assertEquals("2026-11-16", shiftAttendanceDate("2026-11-15", "FORTNIGHT", 1))
        assertEquals("2026-10-16", shiftAttendanceDate("2026-11-01", "FORTNIGHT", -1))
        assertEquals("2026-12-01", shiftAttendanceDate("2026-11-20", "FORTNIGHT", 1))
        assertEquals("2026-11-01", shiftAttendanceDate("2026-11-20", "FORTNIGHT", -1))

        assertEquals("2026-12-01", shiftAttendanceDate("2026-11-05", "MONTH", 1))
        assertEquals("2026-10-01", shiftAttendanceDate("2026-11-05", "MONTH", -1))
    }

    @Test
    fun soloSeAceptaUnaFechaReal() {
        assertNull(validateAttendanceDate("2026-11-05"))
        assertEquals("Elige la fecha de referencia del periodo.", validateAttendanceDate("  "))
        assertEquals("La fecha debe tener el formato AAAA-MM-DD.", validateAttendanceDate("2026-13-01"))
        assertEquals("La fecha debe tener el formato AAAA-MM-DD.", validateAttendanceDate("05/11/2026"))
    }

    @Test
    fun elRangoSeLeeDelPeriodoQueResolvioElServidor() {
        val week = (2..8).map { "2026-11-0$it" }
        assertEquals("Del 02 nov al 08 nov de 2026", rangeLabel("WEEK", week))
        assertEquals("jue 05 nov 2026", rangeLabel("DAY", listOf("2026-11-05")))
        assertEquals("—", rangeLabel("WEEK", emptyList()))
    }

    @Test
    fun elDiaFocoEsHoySalvoEnLaVistaDiaria() {
        val week = (2..8).map { "2026-11-0$it" }
        assertEquals(3, focusIndex("WEEK", week, CLIENT_TODAY))
        assertTrue(focusIsToday("WEEK", week, CLIENT_TODAY))
        assertEquals(-1, focusIndex("WEEK", week, "2026-10-01"), "periodos pasados no tienen día foco")
        assertEquals(0, focusIndex("DAY", listOf("2026-10-01"), CLIENT_TODAY))
        assertFalse(focusIsToday("DAY", listOf("2026-10-01"), CLIENT_TODAY))
    }
}

class AttendanceLabelTest {
    @Test
    fun cadaEstadoYVistaTieneSuEtiqueta() {
        assertEquals("Asistió", statusLabel("ATTENDED"))
        assertEquals("Retardo", statusLabel("LATE"))
        assertEquals("Falta", statusLabel("ABSENCE"))
        assertEquals("Descanso", statusLabel("REST"))
        assertEquals("Pendiente", statusLabel("PENDING"))
        assertEquals("Sin horario", statusLabel("NO_INFO"))
        assertEquals("ALGO_NUEVO", statusLabel("ALGO_NUEVO"))

        assertEquals("Hoy", periodTabLabel("DAY"))
        assertEquals("Semanal", periodTabLabel("WEEK"))
        assertEquals("Quincenal", periodTabLabel("FORTNIGHT"))
        assertEquals("Mensual", periodTabLabel("MONTH"))
        assertEquals("Diaria", periodName("DAY"))

        assertEquals(listOf("Todos", "A tiempo", "Retardo", "Faltas", "Con incidencia", "En sitio", "Sin registros"), ATTENDANCE_VIEWS.map(::viewTabLabel))
    }

    @Test
    fun cadaIncidenciaSeExplicaEnEspanol() {
        assertEquals("Entrada sin salida", incidentLabel("ENTRY_WITHOUT_EXIT"))
        assertEquals("Salida sin entrada", incidentLabel("EXIT_WITHOUT_ENTRY"))
        assertEquals("En sitio", incidentLabel("OPEN_ENTRY"))
        assertEquals("Checada web y reloj el mismo día (se usa el reloj)", incidentLabel("REMOTE_CONFLICT"))
        assertNull(incidentLabel(null))
        assertNull(incidentLabel("NONE"))
    }

    @Test
    fun lasHorasSeMuestranSinCeroALaIzquierdaYParaElCsvConDosDigitos() {
        assertEquals("0:00", workedTime(0))
        assertEquals("0:05", workedTime(5))
        assertEquals("8:06", workedTime(486))
        assertEquals("13:06", workedTime(786))
        assertEquals("08:06", hhmm(486))
        assertEquals("00:00", hhmm(0))
    }

    @Test
    fun unaChecadaDespuesDeMedianocheSeMarcaConMasUno() {
        assertEquals("09:55", clockInDay("2026-11-02T15:55:00.000Z", "2026-11-02", "America/Mexico_City"))
        assertEquals("—", clockInDay(null, "2026-11-02", "America/Mexico_City"))
        // 06:05Z del 4 de noviembre son las 00:05 del día 4 en México: +1 sobre el renglón del día 3.
        assertEquals("00:05 +1", clockInDay("2026-11-04T06:05:00.000Z", "2026-11-03", "America/Mexico_City"))
    }

    @Test
    fun elDistintivoDelDiaFocoSigueElOrdenDeLaWeb() {
        val day = AttendanceDay("2026-11-03", "LATE", lateMinutes = 12, onSite = true)
        assertEquals(AttendanceBadge("Retardo 0:12", AttendanceTone.Warn), focusBadge(day, onSite = true))
        assertEquals(
            AttendanceBadge("Sin salida", AttendanceTone.Warn),
            focusBadge(day.copy(incident = "ENTRY_WITHOUT_EXIT"), onSite = false),
        )
        assertEquals(
            AttendanceBadge("Sin entrada", AttendanceTone.Bad),
            focusBadge(day.copy(incident = "EXIT_WITHOUT_ENTRY", status = "PENDING"), onSite = false),
        )
        assertEquals(AttendanceBadge("En sitio", AttendanceTone.Good), focusBadge(day.copy(status = "PENDING"), onSite = true))
        assertEquals(AttendanceBadge("Turno cerrado", AttendanceTone.Neutral), focusBadge(day.copy(status = "ATTENDED", onSite = false), onSite = false))
        assertEquals(AttendanceBadge("Falta", AttendanceTone.Bad), focusBadge(day.copy(status = "ABSENCE", onSite = false), onSite = false))
        assertEquals(AttendanceBadge("Sin registro", AttendanceTone.Neutral), focusBadge(day.copy(status = "NO_INFO", onSite = false), onSite = false))
    }

    @Test
    fun losContadoresResumenElPeriodoCuandoNoHayDiaFoco() {
        val conIncidencias = AttendanceRow(
            employeeId = "u",
            employeeName = "Ana",
            absences = 2,
            lateDays = 3,
            withoutExit = 1,
            withoutEntry = 1,
            hasRecords = true,
        )
        assertEquals(
            listOf(
                AttendanceBadge("2 faltas", AttendanceTone.Bad),
                AttendanceBadge("3 retardos", AttendanceTone.Warn),
                AttendanceBadge("1 sin salida", AttendanceTone.Warn),
                AttendanceBadge("1 sin entrada", AttendanceTone.Bad),
            ),
            counterBadges(conIncidencias),
        )
        assertEquals(listOf(AttendanceBadge("Sin incidencias", AttendanceTone.Good)), counterBadges(conIncidencias.copy(absences = 0, lateDays = 0, withoutExit = 0, withoutEntry = 0)))
        assertEquals(
            listOf(AttendanceBadge("Sin registros", AttendanceTone.Neutral)),
            counterBadges(conIncidencias.copy(absences = 0, lateDays = 0, withoutExit = 0, withoutEntry = 0, hasRecords = false)),
        )
    }
}

// ── CSV y resumen (puras) ───────────────────────────────────────────────────

class AttendanceCsvTest {
    private val rows = AttendanceExport(
        data = listOf(
            AttendanceSessionRow(
                id = "s1",
                employeeName = "Ana Puntual",
                jobTitle = "Cajera",
                departmentName = "Oficina",
                date = "2026-11-02",
                entryAt = "2026-11-02T15:55:00.000Z",
                exitAt = "2026-11-03T00:05:00.000Z",
                workedMinutes = 486,
            ),
            AttendanceSessionRow(
                id = "s2",
                employeeName = "Beto \"El\" Falta",
                date = "2026-11-03",
                incident = "EXIT_WITHOUT_ENTRY",
            ),
        ),
        summary = AttendanceSummary(people = 2, withRecords = 1, withoutRecords = 1, onSite = 1, workedMinutes = 786, lateDays = 1, absences = 1),
    ).data

    @Test
    fun elCsvTieneLasColumnasDeLaWebYEscapaLasComillas() {
        val expected = "\uFEFF\"Fecha\",\"Empleado\",\"Departamento\",\"Puesto\",\"Entrada\",\"Salida\",\"Horas\",\"Incidencia\"" +
            "\r\n\"2026-11-02\",\"Ana Puntual\",\"Oficina\",\"Cajera\",\"02/11/2026 09:55\",\"02/11/2026 18:05\",\"08:06\",\"\"" +
            "\r\n\"2026-11-03\",\"Beto \"\"El\"\" Falta\",\"Sin departamento\",\"\",\"\",\"\",\"\",\"Salida sin entrada\""
        assertEquals(expected, attendanceCsv(rows, "America/Mexico_City", allDay = false))
    }

    @Test
    fun enLaVistaDiariaElSelloEsSoloLaHora() {
        val csv = attendanceCsv(rows.take(1), "America/Mexico_City", allDay = true)
        assertTrue(csv.contains("\"09:55\",\"18:05\""), csv)
    }

    @Test
    fun elArchivoSeNombraConElPeriodoYLaFecha() {
        assertEquals("asistencias-semanal-2026-11-05.csv", csvFileName("WEEK", "2026-11-05"))
        assertEquals("asistencias-diaria-2026-11-05.csv", csvFileName("DAY", "2026-11-05"))
    }
}

class AttendanceSummaryTextTest {
    private val summary = AttendanceSummary(
        people = 2,
        withRecords = 1,
        withoutRecords = 1,
        onSite = 1,
        workedMinutes = 786,
        lateDays = 1,
        absences = 1,
        range = AttendanceRange(
            timezone = "America/Mexico_City",
            days = (2..8).map { "2026-11-0$it" },
            today = CLIENT_TODAY,
        ),
    )

    @Test
    fun elResumenSeComparteEnTextoLegible() {
        val expected = listOf(
            "Asistencias · Semanal",
            "Del 02 nov al 08 nov de 2026",
            "Zona horaria: America/Mexico_City",
            "Personas: 2 (1 con registros, 1 sin registros)",
            "En sitio ahora: 1",
            "Horas totales: 13:06",
            "Incidencias: 1 retardo, 1 falta",
        ).joinToString("\n")
        assertEquals(expected, attendanceSummaryText(summary, "WEEK", departmentName = null, query = ""))
    }

    @Test
    fun losFiltrosActivosSeVenEnElResumen() {
        val text = attendanceSummaryText(summary, "WEEK", departmentName = "Oficina", query = "ana")
        assertTrue(text.endsWith("Departamento: Oficina · Búsqueda: ana"), text)
    }

    @Test
    fun sinIncidenciasSeDiceEnClaro() {
        val text = attendanceSummaryText(summary.copy(lateDays = 0, absences = 0), "WEEK", null, "")
        assertTrue(text.contains("Incidencias: ninguna"), text)
    }
}

// ── ViewModel ───────────────────────────────────────────────────────────────

private suspend fun <T> ListViewModel<T>.awaitState(done: (ListState<T>) -> Boolean): ListState<T> =
    withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private fun ListState<*>.settled() = items !is Slot.Loading

@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun alCargarPidePersonasYDepartamentosJuntos() = runTest {
        val api = attendanceMock()
        val vm = attendanceVm(api)
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<AttendanceData>).value

        assertEquals(setOf("schedules/attendance/time-clock", "departments"), api.requests.map { it.route }.toSet())
        assertEquals(2, data.rows.size)
        assertEquals(786, data.summary.workedMinutes)
        assertEquals(listOf("Oficina", "Almacén"), data.departments.map { it.name })
        assertFalse(data.hasMore)

        val body = api.requests.first { it.route == "schedules/attendance/time-clock" }.bodyJson()
        assertEquals(JsonPrimitive(1), body["page"])
        assertEquals(JsonPrimitive("WEEK"), body["filters"]!!.jsonObject["period"])
    }

    @Test
    fun cambiarVistaOPeriodoRecargaLaPrimeraPagina() = runTest {
        val api = attendanceMock()
        val vm = attendanceVm(api)
        vm.load()
        vm.awaitState { it.settled() }

        vm.setView("LATE")
        vm.awaitState { it.settled() }
        assertEquals(JsonPrimitive("LATE"), api.lastPage().bodyJson()["filters"]!!.jsonObject["view"])
        assertEquals("LATE", vm.view)

        vm.setPeriod("DAY")
        vm.awaitState { it.settled() }
        val filters = api.lastPage().bodyJson()["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("DAY"), filters["period"])
        assertEquals(JsonPrimitive(CLIENT_TODAY), filters["date"], "cambiar el periodo vuelve al hoy del cliente")
    }

    @Test
    fun elBotónDePeriodoMueveLaFechaDeReferencia() = runTest {
        val vm = attendanceVm(attendanceMock())
        vm.load()
        vm.awaitState { it.settled() }
        vm.shift(1)
        vm.awaitState { it.settled() }
        assertEquals("2026-11-12", vm.date)
        vm.shift(-1)
        vm.awaitState { it.settled() }
        assertEquals(CLIENT_TODAY, vm.date)
        vm.setPeriod("MONTH")
        vm.awaitState { it.settled() }
        assertEquals(CLIENT_TODAY, vm.date)
        vm.shift(1)
        vm.awaitState { it.settled() }
        assertEquals("2026-12-01", vm.date)
    }

    @Test
    fun laBusquedaSeRecortaYLaFechaInvalidaNoSeManda() = runTest {
        val api = attendanceMock()
        val vm = attendanceVm(api)
        vm.load()
        vm.awaitState { it.settled() }

        vm.setQuery("  karla  ")
        vm.awaitState { it.settled() }
        assertEquals(JsonPrimitive("karla"), api.lastPage().bodyJson()["filters"]!!.jsonObject["q"])

        val pageRequests = api.requests.count { it.route == "schedules/attendance/time-clock" }
        vm.setDate("2026-13-01")
        assertEquals("2026-11-05", vm.date)
        assertEquals("La fecha debe tener el formato AAAA-MM-DD.", vm.state.value.error)
        assertEquals(pageRequests, api.requests.count { it.route == "schedules/attendance/time-clock" })

        vm.setDate("2026-11-06")
        vm.awaitState { it.settled() }
        assertEquals(pageRequests + 1, api.requests.count { it.route == "schedules/attendance/time-clock" })
        assertNull(vm.state.value.error)
        assertEquals("2026-11-06", vm.date)
    }

    @Test
    fun cargarMasAcumulaLasFilasDeLaSiguientePagina() = runTest {
        // La primera página trae 2 de 3 personas: el botón «Cargar más» pide la segunda.
        val firstPage = ATTENDANCE_PEOPLE.replace("\"total\":2,", "\"total\":3,")
        val api = MockApi { request ->
            when (request.route) {
                "schedules/attendance/time-clock" -> {
                    val page = (request.bodyJson()["page"] as JsonPrimitive).int
                    ok(if (page == 1) firstPage else ATTENDANCE_PEOPLE_MORE)
                }
                "departments" -> ok(ATTENDANCE_DEPARTMENTS)
                else -> ok("{}")
            }
        }
        val vm = attendanceVm(api)
        vm.load()
        val first = (vm.awaitState { it.settled() }.items as Slot.Ready<AttendanceData>).value
        assertTrue(first.hasMore, "la primera página trae 2 de 3 personas")

        vm.more()
        val second = (vm.awaitState { it.settled() && (it.items as? Slot.Ready<AttendanceData>)?.value?.rows?.size == 3 }.items as Slot.Ready<AttendanceData>).value
        assertEquals(3, second.rows.size)
        assertEquals("Carla Nueva", second.rows.last().employeeName)
        assertEquals(listOf(JsonPrimitive(1), JsonPrimitive(2)), api.requests.filter { it.route == "schedules/attendance/time-clock" }.map { it.bodyJson()["page"] })
        assertFalse(second.hasMore)
    }

    @Test
    fun compartirElCsvPideElExportYArmaElArchivo() = runTest {
        val api = attendanceMock()
        val vm = attendanceVm(api)
        vm.load()
        vm.awaitState { it.settled() }

        vm.shareCsv()
        val payload = withContext(Dispatchers.Default) { withTimeout(5_000) { vm.share.first { it.payload != null } } }.payload!!
        val export = api.requests.last { it.route == "time-clock/report/export" }
        assertEquals("time-clock/report/export", export.route)
        assertEquals(JsonPrimitive("desc"), export.bodyJson()["sort"]!!.jsonObject["direction"])
        assertEquals("Asistencias Semanal", payload.subject)
        assertTrue(payload.text.startsWith("\uFEFF\"Fecha\""), payload.text)
        assertTrue(payload.text.contains("\"Ana Puntual\""), payload.text)

        vm.clearShare()
        assertNull(vm.share.value.payload)
    }

    @Test
    fun compartirElResumenArmaElTextoDelPeriodo() = runTest {
        val vm = attendanceVm(attendanceMock())
        vm.load()
        vm.awaitState { it.settled() }
        vm.shareSummary()
        val payload = withContext(Dispatchers.Default) { withTimeout(5_000) { vm.share.first { it.payload != null } } }.payload!!
        assertEquals("Asistencias Semanal", payload.subject)
        assertTrue(payload.text.startsWith("Asistencias · Semanal"), payload.text)
        assertTrue(payload.text.contains("Horas totales: 13:06"), payload.text)
    }

    @Test
    fun tocarUnDiaPideSusSesionesYSeCierra() = runTest {
        val api = attendanceMock()
        val vm = attendanceVm(api)
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<AttendanceData>).value
        val row = data.rows.first()

        vm.openDay(row, row.days[1])
        val detail = withContext(Dispatchers.Default) { withTimeout(5_000) { vm.detail.first { it?.loading == false } } }!!
        assertEquals("time-clock/report", api.requests.last { it.route == "time-clock/report" }.route)
        assertEquals(2, detail.sessions.size)
        assertEquals("OPEN_ENTRY", detail.sessions[1].incident)
        assertEquals("2026-11-03", detail.day.date)

        vm.closeDay()
        assertNull(vm.detail.value)
    }

    @Test
    fun siLaCargaFallaSeMuestraElMensajeDelApi() = runTest {
        val api = MockApi { request ->
            if (request.route == "schedules/attendance/time-clock") fail(400, "INVALID_REPORT_DATE", "La fecha del reporte no es válida")
            else ok(ATTENDANCE_DEPARTMENTS)
        }
        val vm = attendanceVm(api)
        vm.load()
        val state = vm.awaitState { it.settled() }
        assertEquals(Slot.Failed("La fecha del reporte no es válida"), state.items)
    }
}
