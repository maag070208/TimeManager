package com.axzydev.checklab.payroll

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val SETTINGS_JSON = """
{
  "id": "s1",
  "tenantId": "t1",
  "currency": "MXN",
  "defaultDailySalary": 315.04,
  "sbcDaily": 331.2,
  "umaDaily": null,
  "overtimeHourlyDivisor": 8,
  "overtimeDoubleHoursPerWeek": 9,
  "overtimeDoubleMultiplier": 2,
  "overtimeTripleMultiplier": 3,
  "aguinaldoDays": 15,
  "aguinaldoExemptUmas": 30,
  "vacationPremiumPct": 25,
  "primaVacacionalExemptUmas": 15,
  "valesMonthly": 1500,
  "valesExemptMonthly": 1200,
  "fondoAhorroPct": 5,
  "fondoAhorroCapMonthly": null,
  "fondoAhorroExemptMonthly": null,
  "ptuRatePct": 10,
  "isrEnabled": true,
  "isrBrackets": [{"lower": 0.01, "fixed": 0, "rate": 0.0192}],
  "isrSubsidyMonthly": 407.02,
  "imssEnabled": false,
  "imssRates": null,
  "primaAntiguedadDaysPerYear": 12,
  "primaAntiguedadCapDaily": 315.04,
  "severanceMonths": 3,
  "severanceDaysPerYear": 20,
  "updatedAt": "2026-11-18T00:00:00.000Z"
}
"""

private val WEEK_JSON = """
{
  "range": {"start": "2026-11-16T06:00:00.000Z", "end": "2026-11-23T06:00:00.000Z", "timezone": "America/Mexico_City", "days": ["2026-11-16","2026-11-17","2026-11-18","2026-11-19","2026-11-20","2026-11-21","2026-11-22"]},
  "rows": [
    {
      "userId": "u1", "name": "Ana Pérez", "employeeNumber": "100", "clockNumbers": ["C-77"],
      "jobTitle": "Almacén", "departmentId": "d1", "departmentName": "Almacén", "active": true,
      "payrollPosition": {"name": "Auxiliar", "dailySalary": 315.04, "sbcDaily": 331.2},
      "totals": {"workedMin": 2940, "scheduledMin": 2880, "extraMin": 120, "approvedExtraMin": 60, "pendingExtraMin": 60, "rejectedExtraMin": 0, "missingMin": 0, "absences": 1, "incompleteDays": 0},
      "days": []
    },
    {
      "userId": "u2", "name": "Beto Ruiz", "employeeNumber": "101", "clockNumbers": [],
      "jobTitle": "Almacén", "departmentId": "d1", "departmentName": "Almacén", "active": true,
      "payrollPosition": null,
      "totals": {"workedMin": 1800, "scheduledMin": 2880, "extraMin": 0, "approvedExtraMin": 0, "pendingExtraMin": 0, "rejectedExtraMin": 0, "missingMin": 1080, "absences": 2, "incompleteDays": 0},
      "days": []
    },
    {
      "userId": "u3", "name": "Carla Soto", "employeeNumber": "102", "clockNumbers": [],
      "jobTitle": null, "departmentId": null, "departmentName": null, "active": true,
      "payrollPosition": {"name": "Operativo", "dailySalary": 300, "sbcDaily": null},
      "totals": {"workedMin": 2880, "scheduledMin": 2880, "extraMin": 0, "approvedExtraMin": 0, "pendingExtraMin": 0, "rejectedExtraMin": 0, "missingMin": 0, "absences": 0, "incompleteDays": 0},
      "days": []
    }
  ],
  "summary": {"workedMin": 7620, "scheduledMin": 8640, "extraMin": 120, "approvedExtraMin": 60, "pendingExtraMin": 60, "rejectedExtraMin": 0, "missingMin": 1080, "absences": 3, "incompleteDays": 0, "people": 3, "unlinked": 0, "withoutSchedule": 0, "dailySalaryTotal": 930.04, "weeklySalaryCost": 6510.28, "withSalary": 3}
}
"""

private val REVIEW_STATE_JSON = """
{
  "weekStart": "2026-11-16",
  "closed": false,
  "closure": null,
  "reviews": [{"departmentId": "d1", "departmentName": "Almacén", "bulk": false, "reviewedAt": "2026-11-18T15:00:00.000Z", "reviewedBy": {"id": "a1", "name": "Ana Admin"}}]
}
"""

private val CLOSURES_JSON = """
[
  {
    "weekStart": "2026-11-09",
    "closed": false,
    "closedAt": "2026-11-16T18:00:00.000Z",
    "closedBy": {"id": "a1", "name": "Ana Admin"},
    "reopenedAt": "2026-11-17T10:00:00.000Z",
    "reopenedBy": {"id": "a1", "name": "Ana Admin"},
    "snapshot": {
      "summary": {"people": 2, "workedMin": 5400, "extraMin": 120, "approvedExtraMin": 60, "pendingExtraMin": 60, "absences": 1},
      "departments": [{"departmentId": "d1", "name": "Almacén", "people": 2, "normalMin": 5280, "extraMin": 120, "approvedExtraMin": 60, "absences": 1}],
      "people": [
        {"name": "Ana Pérez", "clock": "C-77", "departmentId": "d1", "workedMin": 2940, "extraMin": 120, "approvedExtraMin": 60, "absences": 1}
      ]
    },
    "reviews": [{"departmentId": "d1", "departmentName": "Almacén", "bulk": true, "reviewedAt": "2026-11-16T17:00:00.000Z", "reviewedBy": {"id": "a1", "name": "Ana Admin"}}]
  }
]
"""

private fun weekReport(): WeekReport = com.axzydev.checklab.core.network.ApiJson.decodeFromString(WeekReport.serializer(), WEEK_JSON)

private fun reviewState(): ReviewState = com.axzydev.checklab.core.network.ApiJson.decodeFromString(ReviewState.serializer(), REVIEW_STATE_JSON)

private fun payrollWeek(): PayrollWeek = PayrollWeek(weekReport(), reviewState())

class PayrollTest {
    @Test
    fun laPreNominaSePideConLaFechaDeReferencia() = runTest {
        val api = MockApi { ok(WEEK_JSON) }
        PayrollApi(api.client).week("2026-11-18")
        assertEquals("schedules/weekly-attendance", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals(JsonPrimitive("2026-11-18"), api.last.bodyJson()["date"])
    }

    @Test
    fun elEstadoDeRevisionSePideConElInicioDeSemana() = runTest {
        val api = MockApi { ok(REVIEW_STATE_JSON) }
        val state = PayrollApi(api.client).reviewState("2026-11-16")
        assertEquals("schedules/payroll/review-state", api.last.route)
        assertEquals("2026-11-16", api.last.url.parameters["weekStart"])
        assertEquals(1, state.reviews.size)
        assertEquals("Almacén", state.reviews.first().departmentName)
    }

    @Test
    fun elCierreMandaLasCifrasYLaFotografiaPorPersonaYDepartamento() = runTest {
        val api = MockApi { ok(REVIEW_STATE_JSON) }
        val week = payrollWeek()
        PayrollApi(api.client).close(CloseWeek(week.review.weekStart, week.groups().map { it.id }, week.snapshot()))
        assertEquals("schedules/payroll/close", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("2026-11-16"), body["weekStart"])
        assertEquals(JsonArray(listOf(JsonPrimitive("d1"), JsonNull)), body["departmentIds"]!!.jsonArray)
        val snapshot = body["snapshot"]!!.jsonObject
        assertEquals(3, snapshot["people"]!!.jsonArray.size)
        assertEquals(2, snapshot["departments"]!!.jsonArray.size)
        val first = snapshot["people"]!!.jsonArray.first().jsonObject
        assertEquals(JsonPrimitive("Ana Pérez"), first["name"])
        assertEquals(JsonPrimitive("C-77"), first["clock"])
        assertEquals(JsonPrimitive(2940), first["workedMin"])
        assertEquals(JsonPrimitive(60), first["approvedExtraMin"])
        assertEquals(JsonPrimitive(1), first["absences"])
        assertEquals(3, snapshot["summary"]!!.jsonObject["people"]!!.let { (it as JsonPrimitive).content.toInt() })
    }

    @Test
    fun reabrirMandaLaSemanaCerrada() = runTest {
        val api = MockApi { ok(REVIEW_STATE_JSON) }
        PayrollApi(api.client).reopen("2026-11-16")
        assertEquals("schedules/payroll/reopen", api.last.route)
        assertEquals(JsonPrimitive("2026-11-16"), api.last.bodyJson()["weekStart"])
    }

    @Test
    fun laConfiguracionSeGuardaConLosCamposDelDtoEstricto() = runTest {
        val api = MockApi { ok(SETTINGS_JSON) }
        val settings = com.axzydev.checklab.core.network.ApiJson.decodeFromString(PayrollSettings.serializer(), SETTINGS_JSON)
        PayrollApi(api.client).updateSettings(settings)
        assertEquals("payroll/settings", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("MXN"), body["currency"])
        assertEquals(JsonPrimitive(315.04), body["defaultDailySalary"])
        assertEquals(JsonPrimitive(9), body["overtimeDoubleHoursPerWeek"])
        assertEquals(JsonPrimitive(true), body["isrEnabled"])
        assertEquals(1, body["isrBrackets"]!!.jsonArray.size)
        assertEquals(JsonPrimitive(0.0192), body["isrBrackets"]!!.jsonArray.first().jsonObject["rate"])
        assertTrue("tenantId" !in body, "el cuerpo solo lleva el DTO, no el tenant")
        assertTrue("updatedAt" !in body)
    }

    @Test
    fun elCalculoMandaElPeriodoYLasHorasCapturadas() = runTest {
        val api = MockApi { ok("""{"currency":"MXN","periodDays":1,"net":1000}""") }
        val result = PayrollApi(api.client).calculate(
            PayrollCalculate(
                periodStart = "2026-11-18",
                periodEnd = "2026-11-18",
                daysWorked = 6,
                overtimeDoubleHours = 9.0,
                includeAguinaldo = true,
                daysWorkedYear = 365,
            ),
        )
        assertEquals("payroll/calculate", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("2026-11-18"), body["periodStart"])
        assertEquals(JsonPrimitive(6), body["daysWorked"])
        assertEquals(JsonPrimitive(9.0), body["overtimeDoubleHours"])
        assertEquals(JsonPrimitive(true), body["includeAguinaldo"])
        assertEquals(1000.0, result.net)
    }

    @Test
    fun asignarPersonalMandaSoloLosIdsDelPuesto() = runTest {
        val api = MockApi { ok("""{"id":"p1"}""") }
        PayrollApi(api.client).assignPosition("p1", listOf("u1", "u2"))
        assertEquals("payroll/positions/p1/assign", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        assertEquals(JsonArray(listOf(JsonPrimitive("u1"), JsonPrimitive("u2"))), api.last.bodyJson()["userIds"])
    }

    @Test
    fun editarPuestoMandaNullExplicitoParaLimpiarElSbc() = runTest {
        val api = MockApi { ok("""{"id":"p1"}""") }
        PayrollApi(api.client).updatePosition("p1", PositionEdit("Auxiliar", null, 315.04, null))
        assertEquals("payroll/positions/p1", api.last.route)
        assertEquals(HttpMethod.Patch, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonNull, body["jobTitle"])
        assertEquals(JsonNull, body["sbcDaily"])
        assertEquals(JsonPrimitive(315.04), body["dailySalary"])
    }

    @Test
    fun parseaLaConfiguracionRealConSusTablas() {
        val settings = com.axzydev.checklab.core.network.ApiJson.decodeFromString(PayrollSettings.serializer(), SETTINGS_JSON)
        assertEquals("MXN", settings.currency)
        assertEquals(315.04, settings.defaultDailySalary)
        assertEquals(331.2, settings.sbcDaily)
        assertNull(settings.umaDaily)
        assertEquals(1, settings.isrBrackets?.size)
        assertEquals(0.0192, settings.isrBrackets?.first()?.rate)
        assertNull(settings.imssRates)
        assertEquals(false, settings.imssEnabled)
    }

    @Test
    fun parseaElHistorialDeCierresConSuFotografia() {
        val closures = com.axzydev.checklab.core.network.ApiJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Closure.serializer()), CLOSURES_JSON)
        assertEquals(1, closures.size)
        val closure = closures.first()
        assertEquals("2026-11-09", closure.weekStart)
        assertEquals(false, closure.closed)
        assertEquals("Ana Admin", closure.reopenedBy?.name)
        val snapshot = assertNotNull(closure.snapshot)
        assertEquals(1, snapshot.getValue("departments").jsonArray.size)
        assertEquals("C-77", snapshot.getValue("people").jsonArray.first().jsonObject.getValue("clock").let { (it as JsonPrimitive).content })
        assertEquals(1, closure.reviews.size)
        assertTrue(closure.reviews.first().bulk)
    }

    @Test
    fun elCsvDeLaSemanaLlevaUnaFilaPorPersonaYElTotal() {
        val csv = payrollCsv(weekReport())
        val lines = csv.removePrefix("\uFEFF").split("\r\n")
        assertEquals(5, lines.size)
        assertTrue(lines[0].startsWith("\"Departamento\",\"Persona\""))
        assertTrue(lines.any { it.startsWith("\"Almacén\",\"Ana Pérez\",\"C-77\",\"Auxiliar\"") })
        assertTrue(lines.any { it.startsWith("\"Sin departamento\",\"Carla Soto\"") })
        assertTrue(lines.last().startsWith("\"Total\""))
        assertTrue(lines.last().contains("\"127.00\""), "7620 min son 127.00 h")
    }

    @Test
    fun elResumenEnTextoListaLosTotalesYLosDepartamentos() {
        val text = payrollSummaryText(weekReport(), reviewState())
        assertTrue(text.contains("Pre-nómina · 2026-11-16 al 2026-11-22"))
        assertTrue(text.contains("Estado: En revisión (1 departamento)"))
        assertTrue(text.contains("Personas: 3"))
        assertTrue(text.contains("Faltas: 3"))
        assertTrue(text.contains("- Almacén: 2 personas"))
    }

    @Test
    fun losTotalesPorDepartamentoSeparanNormalesDeExtra() {
        val departments = weekReport().departmentTotals()
        assertEquals(2, departments.size)
        val almacen = departments.first { it.name == "Almacén" }
        assertEquals(2, almacen.people)
        assertEquals(2940 - 120 + 1800, almacen.normalMin)
        assertEquals(120, almacen.extraMin)
        assertEquals(60, almacen.approvedExtraMin)
        assertEquals(3, almacen.absences)
        assertEquals((315.04 * 7).toString(), almacen.weeklyCost.toString())
        assertEquals("Sin departamento", departments.first { it.id == null }.name)
    }

    @Test
    fun elCsvDelCierreUsaLaFotografiaYElTotal() {
        val closure = com.axzydev.checklab.core.network.ApiJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Closure.serializer()), CLOSURES_JSON).first()
        val csv = closureCsv(closure)
        val lines = csv.removePrefix("\uFEFF").split("\r\n")
        assertTrue(lines.any { it.startsWith("\"Almacén\",\"Ana Pérez\",\"C-77\",\"49.00\"") })
        assertTrue(lines.last().startsWith("\"Total\""))
        assertTrue(lines.last().contains("\"90.00\""), "5400 min son 90.00 h")
    }
}
