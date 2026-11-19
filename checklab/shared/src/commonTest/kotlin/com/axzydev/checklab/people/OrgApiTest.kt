package com.axzydev.checklab.people

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/*
 * Respuestas reales (recortadas) de `/departments`, `/subareas`,
 * `/hr/disciplinary-reports` y el directorio `/users/employees`.
 */

private const val DEPARTMENTS = """[{"id":"d1","name":"Almacén","active":true,"createdAt":"2026-01-01T00:00:00.000Z",
"updatedAt":"2026-01-01T00:00:00.000Z",
"subareas":[{"id":"s1","departmentId":"d1","name":"Andén","active":true,"createdAt":"2026-01-02T00:00:00.000Z"},
{"id":"s2","departmentId":"d1","name":"Muelle","active":false,"createdAt":"2026-01-03T00:00:00.000Z"}],
"_count":{"users":12}},
{"id":"d2","name":"Oficina","active":false,"subareas":[],"_count":{"users":0}}]"""

private const val ACTAS = """{"data":[{"id":"ab12cd34ef56","reason":"TARDINESS","incidentDate":"2026-11-10T12:00:00.000Z",
"description":"Llegó 40 minutos tarde sin aviso.","sanction":"Amonestación escrita","createdAt":"2026-11-10T18:00:00.000Z",
"user":{"id":"u1","name":"Ana López Ruiz","employeeNumber":"0121","jobTitle":"Surtidor",
"department":{"id":"d1","name":"Almacén"},"subarea":{"id":"s1","name":"Andén"}},
"createdBy":{"id":"admin","name":"Admin RH"}}],"total":1}"""

private const val PEOPLE = """[{"id":"u1","name":"Ana López Ruiz","employeeNumber":"0121","jobTitle":"Surtidor",
"department":{"id":"d1","name":"Almacén"},"active":true}]"""

class OrgApiTest {
    @Test
    fun losDepartamentosIncluyenInactivosYParseaSubareasYConteo() = runTest {
        val api = MockApi { ok(DEPARTMENTS) }
        val rows = DepartmentsApi(api.client).departments()
        assertEquals("departments", api.last.route)
        assertEquals(HttpMethod.Get, api.last.method)
        assertEquals("true", api.last.url.parameters["includeInactive"])
        assertEquals(2, rows.size)
        assertEquals("Almacén", rows[0].name)
        assertEquals(12, rows[0].count?.users)
        assertEquals(2, rows[0].subareas.size)
        assertEquals("Andén", rows[0].subareas[0].name)
        assertTrue(rows[0].subareas[0].active)
        assertTrue(!rows[0].subareas[1].active)
        assertEquals(false, rows[1].active)
    }

    @Test
    fun elAltaYElRenombreDeDepartamentoMandanSoloLoQueCambia() = runTest {
        val api = MockApi { ok("""{"id":"d1","name":"Almacén","active":true}""") }
        val deps = DepartmentsApi(api.client)
        deps.createDepartment("  Almacén  ")
        assertEquals("departments", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals(setOf("name"), api.last.bodyJson().keys)
        assertEquals(JsonPrimitive("Almacén"), api.last.bodyJson()["name"])

        deps.updateDepartment("d1", name = "Almacén central")
        assertEquals("departments/d1", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        assertEquals(JsonPrimitive("Almacén central"), api.last.bodyJson()["name"])

        deps.updateDepartment("d1", active = true)
        assertEquals(setOf("active"), api.last.bodyJson().keys)
        assertEquals(JsonPrimitive(true), api.last.bodyJson()["active"])

        deps.removeDepartment("d1")
        assertEquals("departments/d1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun lasSubareasSeListanPorDepartamentoYCreadoConSuPadre() = runTest {
        val api = MockApi { ok("[]") }
        val deps = DepartmentsApi(api.client)
        deps.subareas(includeInactive = true, departmentId = "d1")
        assertEquals("subareas", api.last.route)
        assertEquals("d1", api.last.url.parameters["departmentId"])
        assertEquals("true", api.last.url.parameters["includeInactive"])

        deps.createSubarea("d1", "Andén")
        assertEquals("subareas", api.last.route)
        assertEquals(setOf("departmentId", "name"), api.last.bodyJson().keys)
        assertEquals(JsonPrimitive("d1"), api.last.bodyJson()["departmentId"])

        deps.updateSubarea("s1", name = "Muelle")
        assertEquals("subareas/s1", api.last.route)
        assertEquals(JsonPrimitive("Muelle"), api.last.bodyJson()["name"])

        deps.updateSubarea("s2", active = true)
        assertEquals(setOf("active"), api.last.bodyJson().keys)

        deps.removeSubarea("s1")
        assertEquals("subareas/s1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun laConsultaDeActasMandaBusquedaMotivoYRangoDeMes() = runTest {
        val api = MockApi { ok(ACTAS) }
        val page = ActasApi(api.client).query(
            q = "  ana ",
            reason = "TARDINESS",
            fromDate = "2026-11-01",
            toDate = "2026-11-30",
            page = 1,
            limit = 100,
        )
        assertEquals("hr/disciplinary-reports/query", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(1), body["page"])
        assertEquals(JsonPrimitive(100), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("ana"), filters["q"])
        assertEquals(JsonPrimitive("TARDINESS"), filters["reason"])
        assertEquals(
            JsonArray(listOf(JsonPrimitive("2026-11-01T00:00:00.000Z"), JsonPrimitive("2026-11-30T00:00:00.000Z"))),
            filters["incidentDate"],
        )
        assertEquals(1, page.total)
        val acta = page.data.single()
        assertEquals("Andén", acta.user.subarea?.name)
        assertEquals("Admin RH", acta.createdBy?.name)
        assertEquals("Amonestación escrita", acta.sanction)
    }

    @Test
    fun sinFiltrosLaConsultaDeActasNoMandaClavesVacias() = runTest {
        val api = MockApi { ok("""{"data":[],"total":0}""") }
        ActasApi(api.client).query()
        assertEquals(setOf("page", "limit", "filters"), api.last.bodyJson().keys)
        assertTrue(api.last.bodyJson()["filters"]!!.jsonObject.isEmpty())
    }

    @Test
    fun elActaSeConsultaPorIdSeCreaYSeElimina() = runTest {
        val api = MockApi { request ->
            when (request.method) {
                HttpMethod.Delete -> ok("""{"id":"a1"}""")
                else -> ok(
                    """{"id":"a1","reason":"ABSENCE","incidentDate":"2026-11-10T12:00:00.000Z","description":"Faltó",
                    "sanction":null,"createdAt":"2026-11-10T18:00:00.000Z",
                    "user":{"id":"u1","name":"Ana López Ruiz","employeeNumber":"0121","jobTitle":null,
                    "department":null,"subarea":null},"createdBy":{"id":"admin","name":"Admin RH"}}""",
                )
            }
        }
        val actas = ActasApi(api.client)
        val report = actas.get("a1")
        assertEquals("hr/disciplinary-reports/a1", api.last.route)
        assertEquals("Faltó", report.description)

        actas.create(CreateActaBody("u1", "ABSENCE", "2026-11-10", "  Faltó  ", null))
        assertEquals("hr/disciplinary-reports", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(setOf("userId", "reason", "incidentDate", "description"), body.keys, "sin sanción no se manda la clave")
        assertEquals(JsonPrimitive("Faltó"), body["description"])

        actas.remove("a1")
        assertEquals("hr/disciplinary-reports/a1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun elDirectorioParaElActaBuscaPorTexto() = runTest {
        val api = MockApi { ok(PEOPLE) }
        val people = ActasApi(api.client).people("ana")
        assertEquals("users/employees", api.last.route)
        assertEquals("ana", api.last.url.parameters["q"])
        assertEquals("Ana López Ruiz", people.single().name)
        assertEquals("Almacén", people.single().department?.name)
    }

    // ── Reglas de la pantalla (sin red) ──────────────────────────────────

    @Test
    fun elFolioYLaFechaDelActaSeMuestranComoEnLaWeb() {
        assertEquals("ACTA-AB12CD34", actaFolio("ab12cd34ef56"))
        assertEquals("10/11/2026", actaDate("2026-11-10T12:00:00.000Z"))
        assertEquals("—", actaDate(null))
    }

    @Test
    fun elTextoParaCompartirLlevaFolioPersonaMotivoYHechos() {
        val report = ActaReport(
            id = "ab12cd34ef56",
            reason = "TARDINESS",
            incidentDate = "2026-11-10T12:00:00.000Z",
            description = "Llegó 40 minutos tarde.",
            sanction = "Amonestación escrita",
            user = ActaReportUser(
                id = "u1",
                name = "Ana López Ruiz",
                employeeNumber = "0121",
                department = Named("d1", "Almacén"),
                subarea = Named("s1", "Andén"),
            ),
            createdBy = Named("admin", "Admin RH"),
        )
        val text = actaShareText(report)
        assertTrue(text.contains("ACTA-AB12CD34"))
        assertTrue(text.contains("Ana López Ruiz (#0121)"))
        assertTrue(text.contains("Almacén — Andén"))
        assertTrue(text.contains("Retardo"))
        assertTrue(text.contains("Llegó 40 minutos tarde."))
        assertTrue(text.contains("Sanción: Amonestación escrita"))
    }

    @Test
    fun elFormularioDelActaPidePersonaHechosYFecha() {
        assertNotNull(actaFormProblem("", "Faltó", "2026-11-10"))
        assertNotNull(actaFormProblem("u1", "  ", "2026-11-10"))
        assertNotNull(actaFormProblem("u1", "Faltó", ""))
        assertNull(actaFormProblem("u1", "Faltó", "2026-11-10"))
    }

    @Test
    fun losNombresDeOrganizacionTienenLimitesDelApi() {
        assertNotNull(departmentNameProblem("a"))
        assertNull(departmentNameProblem("TI"))
        assertNotNull(departmentNameProblem("a".repeat(81)))
        assertNotNull(subareaNameProblem("  "))
        assertNull(subareaNameProblem("Andén"))
    }
}
