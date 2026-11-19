package com.axzydev.checklab.home

import com.axzydev.checklab.auth.Department
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.auth.TenantInfo
import com.axzydev.checklab.navigation.MY_WORKDAY
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val ADMIN_PERMISSIONS = listOf(
    "attendance.view", "time_clock.view", "hr.records", "users.view", "schedules.view",
    "overtime.view", "time_clock.link", "time_clocks.manage", "time_clock.write", "payroll.view",
)

private fun meWith(vararg keys: String): Me = Me(
    id = "u-admin",
    username = "ana.admin",
    name = "Ana Pérez",
    role = "CLIENT_ADMIN",
    department = Department("d1", "Administración"),
    tenant = TenantInfo(id = "t1", slug = "acme", name = "Acme", timezone = "America/Mexico_City"),
    permissions = keys.associateWith { PermissionScope.ALL },
)

private fun admin(): Me = meWith(*ADMIN_PERMISSIONS.toTypedArray())

private fun respuesta(route: String): String = when (route) {
    "dashboard/attendance-today" -> ATTENDANCE_TODAY
    "dashboard/people" -> PEOPLE
    "dashboard/hr-records" -> HR_RECORDS
    "dashboard/overtime-week" -> OVERTIME_WEEK
    "dashboard/setup-gaps" -> SETUP_GAPS
    else -> "{}"
}

private suspend fun HomeViewModel.awaitSettled(): HomeState = withContext(Dispatchers.Default) {
    withTimeout(5_000) {
        state.first { s -> listOf(s.attendance, s.people, s.records, s.overtime, s.setup).none { it is Slot.Loading } }
    }
}

private suspend fun awaitTrue(condition: () -> Boolean) = withContext(Dispatchers.Default) {
    withTimeout(5_000) { while (!condition()) delay(10) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun cadaBloqueSePideSoloConSuPermiso() = runTest {
        val api = MockApi { ok(respuesta(it.route)) }
        val vm = HomeViewModel(DashboardApi(api.client))
        vm.load(meWith("attendance.view", "time_clock.view", "overtime.view"))
        val state = vm.awaitSettled()
        awaitTrue { api.requests.size == 2 }

        assertEquals(setOf("dashboard/attendance-today", "dashboard/overtime-week"), api.requests.map { it.route }.toSet())
        assertIs<Slot.Ready<AttendanceToday>>(state.attendance)
        assertIs<Slot.Ready<OvertimeWeek>>(state.overtime)
        assertEquals(Slot.Hidden, state.people)
        assertEquals(Slot.Hidden, state.records)
        assertEquals(Slot.Hidden, state.setup)
    }

    @Test
    fun losPendientesDeConfiguracionSoloSePidenConSuPermiso() = runTest {
        val api = MockApi { ok(respuesta(it.route)) }
        val vm = HomeViewModel(DashboardApi(api.client))
        vm.load(meWith("time_clock.link"))
        val state = vm.awaitSettled()
        awaitTrue { api.requests.size == 1 }

        assertEquals("dashboard/setup-gaps", api.last.route)
        assertIs<Slot.Ready<SetupGapsWidget>>(state.setup)
        assertEquals(Slot.Hidden, state.attendance)
    }

    @Test
    fun unBloqueCaidoNoTumbaALosDemas() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "dashboard/attendance-today" -> fail(500, "INTERNAL", "No se pudo cargar la asistencia")
                "dashboard/people" -> ok(PEOPLE)
                "dashboard/hr-records" -> ok(HR_RECORDS)
                else -> fail(404, "NOT_FOUND", "Ruta desconocida")
            }
        }
        val vm = HomeViewModel(DashboardApi(api.client))
        vm.load(meWith("attendance.view", "hr.records"))
        val state = vm.awaitSettled()
        awaitTrue { api.requests.size == 3 }

        assertEquals(Slot.Failed("No se pudo cargar la asistencia"), state.attendance)
        assertIs<Slot.Ready<PeopleWidget>>(state.people)
        assertIs<Slot.Ready<HrRecordsWidget>>(state.records)
    }

    @Test
    fun elInicioSinBloquesNoPideNada() = runTest {
        val api = MockApi { ok(respuesta(it.route)) }
        val vm = HomeViewModel(DashboardApi(api.client))
        vm.load(meWith())
        vm.awaitSettled()
        awaitTrue { api.requests.isEmpty() }
        assertEquals(HomeState(), vm.state.value)
    }

    @Test
    fun losPendientesLlevanALaSeccionQueToca() {
        val state = HomeState(
            attendance = Slot.Ready(
                AttendanceToday(
                    date = "2026-11-18",
                    timezone = "America/Mexico_City",
                    scope = "ALL",
                    counts = AttendanceCounts(PRESENT = 26, LATE = 1, NOT_ARRIVED = 2, onSite = 11),
                    rows = listOf(
                        AttendanceRow(userId = "u1", name = "Andrés", status = "LATE", onSite = true, lateMin = 12),
                        AttendanceRow(userId = "u2", name = "Guadalupe", status = "NOT_ARRIVED"),
                    ),
                ),
            ),
            overtime = Slot.Ready(
                OvertimeWeek(
                    pendingExtraMin = 75,
                    topPending = listOf(
                        OvertimePending(userId = "u1", name = "Andrés", pendingExtraMin = 45),
                        OvertimePending(userId = "u2", name = "Guadalupe", pendingExtraMin = 30),
                    ),
                ),
            ),
            records = Slot.Ready(
                HrRecordsWidget(HrRecordsSummary(employees = 40, complete = 31, missingRequired = 5, missingDocuments = 2, missingFields = 7)),
            ),
            setup = Slot.Ready(SetupGapsWidget(unlinkedClockNumbers = 2, personalWithoutClock = 4, personalWithoutSchedule = 8)),
        )

        val items = pendingItems(admin(), state)

        assertEquals(
            listOf(
                "2 personas sin llegar",
                "1 persona con retardo",
                "1.3 h de tiempo extra por aprobar",
                "9 personas con expediente incompleto",
                "8 personas sin horario asignado",
                "4 personas sin reloj vinculado",
                "2 números de reloj sin vincular",
            ),
            items.map { it.title },
        )
        assertEquals(
            listOf("attendance", "attendance", "overtime", "employeeRecords", "schedulesAssign", "clockDashboard", "clockDashboard"),
            items.map { it.section },
        )
        assertEquals("El mayor retardo es de 12 min.", items[1].detail)
        assertEquals(
            "5 personas sin documentos obligatorios · 2 personas sin documentos opcionales · 7 personas con datos personales incompletos",
            items[3].detail,
        )
        assertEquals(PendingTone.DANGER, items[0].tone)
        assertEquals(PendingTone.WARNING, items[1].tone)
    }

    @Test
    fun sinPermisoParaLaSeccionElPendienteNoTieneDestino() {
        val state = HomeState(
            attendance = Slot.Ready(
                AttendanceToday("2026-11-18", "America/Mexico_City", "OWN", AttendanceCounts(NOT_ARRIVED = 1)),
            ),
            overtime = Slot.Ready(OvertimeWeek(pendingExtraMin = 30)),
            records = Slot.Ready(HrRecordsWidget(HrRecordsSummary(employees = 10, complete = 9, missingRequired = 1))),
            setup = Slot.Ready(SetupGapsWidget(unlinkedClockNumbers = 1, personalWithoutClock = 2, personalWithoutSchedule = 3)),
        )

        val items = pendingItems(meWith("attendance.view", "overtime.view", "hr.records", "time_clock.link"), state)

        assertEquals(MY_WORKDAY, items[0].section)
        assertEquals("overtime", items[1].section)
        assertEquals("employeeRecords", items[2].section)
        assertTrue(items.drop(3).all { it.section == null })
    }

    @Test
    fun sinPendientesLaListaQuedaVacia() {
        val state = HomeState(
            attendance = Slot.Ready(AttendanceToday("2026-11-18", "America/Mexico_City", "ALL", AttendanceCounts(PRESENT = 30, onSite = 30))),
            overtime = Slot.Ready(OvertimeWeek()),
            records = Slot.Ready(HrRecordsWidget(HrRecordsSummary(employees = 10, complete = 10))),
            setup = Slot.Ready(SetupGapsWidget()),
        )
        assertTrue(pendingItems(admin(), state).isEmpty())
    }

    @Test
    fun accesosRapidosSoloConSuPermiso() {
        assertEquals(emptyList(), quickActions(meWith()))
        assertEquals(listOf(QuickAction("Personal", "employees")), quickActions(meWith("hr.records")))
        assertEquals(
            listOf("Asistencia", "Personal", "Horarios", "Tiempo extra", "Pre Nómina"),
            quickActions(admin()).map { it.label },
        )
        assertEquals(
            listOf("attendance", "employees", "schedules", "overtime", "payroll"),
            quickActions(admin()).map { it.section },
        )
    }

    @Test
    fun laAsistenciaAbreAsistenciasYSinPermisoCaeAMiJornada() {
        assertEquals("attendance", attendanceSection(admin()))
        assertEquals(MY_WORKDAY, attendanceSection(meWith("attendance.view")))
    }

    @Test
    fun losBloquesSalenDeLosPermisos() {
        val hr = homeBlocks(meWith("hr.records"))
        assertFalse(hr.attendance)
        assertTrue(hr.people)
        assertTrue(hr.records)
        assertFalse(hr.overtime)
        assertFalse(hr.setup)
        assertTrue(hr.any)
        assertFalse(homeBlocks(meWith()).any)
    }

    @Test
    fun lasFechasYLosConteosSeVenEnEspanol() {
        assertEquals("miércoles 18 de noviembre", longDateEs("2026-11-18"))
        assertEquals("20 nov", shortDateEs("2026-11-20"))
        assertEquals("1 persona", countPeople(1))
        assertEquals("3 personas", countPeople(3))
        assertEquals("sin fecha", longDateEs("sin fecha"))
        assertEquals("sin fecha", shortDateEs("sin fecha"))
    }
}
