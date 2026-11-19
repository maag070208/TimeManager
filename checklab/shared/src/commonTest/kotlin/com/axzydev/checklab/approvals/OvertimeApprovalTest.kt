package com.axzydev.checklab.approvals

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val OVERTIME_PAGE_JSON = """
{
  "data": [
    {
      "userId": "u1", "employeeName": "Ana Pérez", "employeeNumber": "100",
      "departmentId": "d1", "departmentName": "Almacén", "active": true,
      "date": "2026-11-18", "extraMin": 120, "workedMin": 2940, "scheduledMin": 2880,
      "scheduleName": "Matutino", "restDay": false, "withoutSchedule": false,
      "shift": "09:00-18:00", "exitAt": "2026-11-19T01:00:00.000Z",
      "status": "PENDING", "approvedExtraMin": 0, "note": null,
      "decidedById": null, "decidedByName": null, "decidedAt": null
    },
    {
      "userId": "u2", "employeeName": "Beto Ruiz", "employeeNumber": "101",
      "departmentId": "d1", "departmentName": "Almacén", "active": true,
      "date": "2026-11-18", "extraMin": 45, "workedMin": 1500, "scheduledMin": 1440,
      "scheduleName": null, "restDay": true, "withoutSchedule": false,
      "shift": null, "exitAt": null,
      "status": "APPROVED", "approvedExtraMin": 45, "note": "Autorizado",
      "decidedById": "a1", "decidedByName": "Ana Admin", "decidedAt": "2026-11-19T12:00:00.000Z"
    }
  ],
  "total": 2, "page": 1, "totalPages": 1, "limit": 50,
  "summary": {
    "totalDays": 2, "pendingDays": 1, "approvedDays": 1, "rejectedDays": 0,
    "pendingMinutes": 120, "approvedMinutes": 45, "rejectedMinutes": 0,
    "peopleWithPending": 1,
    "byDepartment": [{"departmentId": "d1", "departmentName": "Almacén", "minutes": 165}],
    "range": {"start": "2026-11-16T06:00:00.000Z", "end": "2026-11-23T06:00:00.000Z", "timezone": "America/Mexico_City", "period": "WEEK"}
  }
}
"""

private const val WEEKLY_ROW_JSON = """
  {
    "id": "w1", "userId": "u1", "weekStart": "2026-11-16T00:00:00.000Z", "year": 2026,
    "ordinaryMin": 2880, "otDoubleMin": 540, "otTripleMin": 60, "otIllegalMin": 0,
    "restDayWorkedMin": 0, "holidayWorkedMin": 0, "sundayWorked": false, "minor": false,
    "violations": ["TRIPLE_EXCEDE_TOPE"], "engineVersion": "weekly-1", "status": "DRAFT",
    "user": {"name": "Ana Pérez", "employeeNumber": "100"}
  }
"""

private val WEEKLY_JSON = "[$WEEKLY_ROW_JSON]"

class OvertimeApprovalTest {
    @Test
    fun laConsultaMandaPeriodoPaginaYFiltros() = runTest {
        val api = MockApi { ok(OVERTIME_PAGE_JSON) }
        val page = ApprovalsApi(api.client).overtime(
            date = "2026-11-18",
            status = "PENDING",
            page = 2,
            period = "MONTH",
            query = "Ana",
            departmentId = "d1",
            limit = 25,
        )
        assertEquals("overtime/query", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(2), body["page"])
        assertEquals(JsonPrimitive(25), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("MONTH"), filters["period"])
        assertEquals(JsonPrimitive("2026-11-18"), filters["date"])
        assertEquals(JsonPrimitive("PENDING"), filters["status"])
        assertEquals(JsonPrimitive("Ana"), filters["q"])
        assertEquals(JsonPrimitive("d1"), filters["departmentId"])
        assertEquals(2, page.total)
        assertEquals("America/Mexico_City", page.summary.range.timezone)
    }

    @Test
    fun sinBusquedaNiDepartamentoElFiltroNoLlevaEsasClaves() = runTest {
        val api = MockApi { ok(OVERTIME_PAGE_JSON) }
        ApprovalsApi(api.client).overtime("2026-11-18", "APPROVED")
        val filters = api.last.bodyJson()["filters"]!!.jsonObject
        assertFalse("q" in filters)
        assertFalse("departmentId" in filters)
        assertEquals(JsonPrimitive("WEEK"), filters["period"], "el periodo por defecto es la semana")
    }

    @Test
    fun aprobarMandaLosDiasElegidosYElPeriodo() = runTest {
        val api = MockApi { ok("""{"updated":2,"skipped":0}""") }
        val result = ApprovalsApi(api.client).decideOvertime(
            "2026-11-18",
            listOf(OvertimeItem("u1", "2026-11-18"), OvertimeItem("u2", "2026-11-18")),
            approve = true,
            note = null,
            period = "DAY",
        )
        assertEquals("overtime/approvals", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("APPROVED"), body["status"])
        assertEquals(JsonPrimitive("DAY"), body["filters"]!!.jsonObject["period"])
        assertEquals(2, body["items"]!!.jsonArray.size)
        assertEquals(2, result.updated)
        assertTrue("note" !in body, "aprobar sin nota no manda la clave")
    }

    @Test
    fun rechazarMandaElMotivoYElEstadoRechazado() = runTest {
        val api = MockApi { ok("""{"updated":1,"skipped":0}""") }
        ApprovalsApi(api.client).decideOvertime(
            "2026-11-18",
            listOf(OvertimeItem("u1", "2026-11-18")),
            approve = false,
            note = "  No autorizado por el gerente  ",
        )
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("REJECTED"), body["status"])
        assertEquals(JsonPrimitive("No autorizado por el gerente"), body["note"])
        assertEquals(1, body["items"]!!.jsonArray.size)
    }

    @Test
    fun elRechazoExigeUnMotivoReal() {
        assertFalse(rejectionReady(""))
        assertFalse(rejectionReady("   "))
        assertTrue(rejectionReady("No autorizado"))
    }

    @Test
    fun parseaLaPaginaRealDeTiempoExtra() {
        val page = com.axzydev.checklab.core.network.ApiJson.decodeFromString(OvertimePage.serializer(), OVERTIME_PAGE_JSON)
        assertEquals(2, page.data.size)
        assertEquals(1, page.totalPages)
        assertEquals("09:00-18:00", page.data.first().shift)
        assertEquals("2026-11-19T01:00:00.000Z", page.data.first().exitAt)
        assertEquals("APPROVED", page.data[1].status)
        assertEquals(45, page.data[1].approvedExtraMin)
        assertEquals("Ana Admin", page.data[1].decidedByName)
        assertEquals("2026-11-19T12:00:00.000Z", page.data[1].decidedAt)
        assertEquals(2, page.summary.totalDays)
        assertEquals(165, page.summary.byDepartment.first().minutes)
        assertEquals("WEEK", page.summary.range.period)
    }

    @Test
    fun laConstanciaSemanalSePideConLaFechaDelPeriodo() = runTest {
        val api = MockApi { ok(WEEKLY_JSON) }
        val rows = ApprovalsApi(api.client).weeklyOvertime("2026-11-18")
        assertEquals("nom/overtime/weekly", api.last.route)
        assertEquals(HttpMethod.Get, api.last.method)
        assertEquals("2026-11-18", api.last.url.parameters["date"])
        assertEquals(1, rows.size)
        assertEquals("Ana Pérez", rows.first().user?.name)
        assertEquals(540, rows.first().otDoubleMin)
        assertEquals(60, rows.first().otTripleMin)
        assertEquals(listOf("TRIPLE_EXCEDE_TOPE"), rows.first().violations)
        assertEquals("DRAFT", rows.first().status)
    }

    @Test
    fun confirmarLaConstanciaVaAlaLedgerYSinCuerpo() = runTest {
        val api = MockApi { ok(WEEKLY_ROW_JSON) }
        ApprovalsApi(api.client).confirmWeeklyOvertime("w1")
        assertEquals("nom/overtime/weekly/w1/confirm", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        assertTrue(api.last.bodyJson().isEmpty())
    }

    @Test
    fun elPeriodoMueveSuPropiaFechaDeReferencia() {
        assertEquals("2026-11-19", shiftPeriod("2026-11-18", "DAY", 1))
        assertEquals("2026-11-17", shiftPeriod("2026-11-18", "DAY", -1))
        assertEquals("2026-11-25", shiftPeriod("2026-11-18", "WEEK", 1))
        assertEquals("2026-11-11", shiftPeriod("2026-11-18", "WEEK", -1))
        assertEquals("2026-12-02", shiftPeriod("2026-11-18", "FORTNIGHT", 1))
        assertEquals("2026-12-18", shiftPeriod("2026-11-18", "MONTH", 1))
        assertEquals("2026-10-18", shiftPeriod("2026-11-18", "MONTH", -1))
    }

    @Test
    fun losDepartamentosSePidenParaElFiltro() = runTest {
        val api = MockApi { ok("""[{"id":"d1","name":"Almacén"}]""") }
        val departments = ApprovalsApi(api.client).departments()
        assertEquals("departments", api.last.route)
        assertEquals("Almacén", departments.first().name)
    }
}
