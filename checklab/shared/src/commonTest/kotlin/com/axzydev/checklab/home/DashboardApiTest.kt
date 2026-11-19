package com.axzydev.checklab.home

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DashboardApiTest {
    @Test
    fun losCincoWidgetsSeLeenDeSuRuta() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "dashboard/attendance-today" -> ok(ATTENDANCE_TODAY)
                "dashboard/people" -> ok(PEOPLE)
                "dashboard/hr-records" -> ok(HR_RECORDS)
                "dashboard/overtime-week" -> ok(OVERTIME_WEEK)
                "dashboard/setup-gaps" -> ok(SETUP_GAPS)
                else -> fail(404, "NOT_FOUND", "Ruta desconocida")
            }
        }
        val client = DashboardApi(api.client)

        val attendance = client.attendanceToday()
        assertEquals("dashboard/attendance-today", api.last.route)
        assertEquals("2026-11-18", attendance.date)
        assertEquals("America/Mexico_City", attendance.timezone)
        assertEquals("ALL", attendance.scope)
        assertEquals(43, attendance.counts.people)
        assertEquals(11, attendance.counts.onSite)
        assertEquals("NOT_ARRIVED", attendance.rows[1].status)
        assertEquals("2026-11-18T16:00:00.000Z", attendance.rows[1].scheduledStartAt)
        assertEquals(30, attendance.summary().scheduled)
        assertEquals(17, attendance.summary().finished)

        val people = client.people()
        assertEquals("dashboard/people", api.last.route)
        assertEquals(40, people.active)
        assertEquals(2, people.hiresThisMonth)
        assertEquals("2026-11-20", people.birthdays.single().date)
        assertEquals(3, people.anniversaries.single().years)

        val records = client.hrRecords()
        assertEquals("dashboard/hr-records", api.last.route)
        assertEquals(31, records.summary.complete)
        assertEquals(5, records.summary.missingRequired)
        assertEquals(2, records.summary.missingDocuments)
        assertEquals(7, records.summary.missingFields)

        val overtime = client.overtimeWeek()
        assertEquals("dashboard/overtime-week", api.last.route)
        assertEquals(75, overtime.pendingExtraMin)
        assertEquals(45, overtime.approvedExtraMin)
        assertEquals("Almacén", overtime.topPending.first().departmentName)
        assertEquals("2026-11-16", overtime.range?.days?.first())

        val setup = client.setupGaps()
        assertEquals("dashboard/setup-gaps", api.last.route)
        assertEquals(8, setup.personalWithoutSchedule)
        assertEquals(4, setup.personalWithoutClock)
        assertEquals(2, setup.unlinkedClockNumbers)
    }

    @Test
    fun losCamposOpcionalesNoRompenElParseo() = runTest {
        val api = MockApi { ok("""{"active":3}""") }
        val people = DashboardApi(api.client).people()
        assertEquals(3, people.active)
        assertEquals(0, people.hiresThisMonth)
        assertEquals(emptyList(), people.birthdays)
        assertEquals(emptyList(), people.anniversaries)
    }

    @Test
    fun sinCanalDeRelojLosPendientesDeConfiguracionVienenEnCero() = runTest {
        val api = MockApi { ok("""{"unlinkedClockNumbers":0,"personalWithoutClock":0,"personalWithoutSchedule":8}""") }
        val setup = DashboardApi(api.client).setupGaps()
        assertEquals(0, setup.unlinkedClockNumbers)
        assertEquals(8, setup.personalWithoutSchedule)
    }

    @Test
    fun unaRespuestaIlegibleSeVuelveApiException() = runTest {
        val api = MockApi { ok("""{"incompleto":true}""") }
        assertFailsWith<ApiException> { DashboardApi(api.client).attendanceToday() }
    }

    @Test
    fun sinRangoDeSemanaElWidgetDeHorasExtraSigueLeyendose() = runTest {
        val api = MockApi { ok("""{"pendingExtraMin":15,"topPending":[{"userId":"u1","name":"Ana","pendingExtraMin":15}]}""") }
        val overtime = DashboardApi(api.client).overtimeWeek()
        assertEquals(15, overtime.pendingExtraMin)
        assertNull(overtime.range)
        assertEquals(0, overtime.approvedExtraMin)
    }
}
