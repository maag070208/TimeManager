package com.axzydev.checklab.catalogs

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val LEAVE_TYPES = """[{"id":"l1","key":"VACACIONES","name":"Vacaciones","kind":"VACATION","paid":true,
"active":true,"tenantId":"t1"},{"id":"l2","key":"PERMISO_SIN_GOCE","name":"Permiso sin goce","kind":"UNPAID_LEAVE",
"paid":false,"active":false,"tenantId":"t1"}]"""

private const val DOCUMENT_TYPES = """[{"id":"t1","name":"INE","active":true,"required":true,"sortOrder":1,
"createdAt":"2026-01-01T00:00:00.000Z"},{"id":"t2","name":"Comprobante","active":true,"required":false,"sortOrder":2,
"createdAt":"2026-01-02T00:00:00.000Z"}]"""

private const val GENDERS = """[{"id":"g1","name":"Femenino","active":true},{"id":"g2","name":"Masculino","active":true}]"""
private const val BLOOD = """[{"id":"b1","name":"O+","active":true}]"""
private const val DEPARTMENTS = """[{"id":"d1","name":"Almacén","active":true,
"subareas":[{"id":"s1","departmentId":"d1","name":"Andén","active":true}],"_count":{"users":12}}]"""

class CatalogsTest {
    @Test
    fun losTiposDePermisoSeListanYSeCreanConSuClaveYGoce() = runTest {
        val api = MockApi { ok(LEAVE_TYPES) }
        val catalogs = CatalogsApi(api.client)
        val rows = catalogs.leaveTypes()
        assertEquals("nom/leave/types", api.last.route)
        assertEquals("true", api.last.url.parameters["includeInactive"])
        assertEquals(2, rows.size)
        assertTrue(rows[0].paid)
        assertEquals("VACATION", rows[0].kind)

        catalogs.createLeaveType("permiso especial", "Permiso especial", paid = true)
        assertEquals("nom/leave/types", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("PERMISO_ESPECIAL"), body["key"])
        assertEquals(JsonPrimitive("Permiso especial"), body["name"])
        assertEquals(JsonPrimitive("OTHER"), body["kind"])
        assertEquals(JsonPrimitive(true), body["paid"])

        catalogs.updateLeaveType("l1", name = "Vacaciones", paid = false)
        assertEquals("nom/leave/types/l1", api.last.route)
        assertEquals(HttpMethod.Patch, api.last.method)
        assertEquals(setOf("name", "paid"), api.last.bodyJson().keys)

        catalogs.deleteLeaveType("l2")
        assertEquals("nom/leave/types/l2", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun losTiposDeDocumentoListanCreanYMarcanObligatorio() = runTest {
        val api = MockApi { ok(DOCUMENT_TYPES) }
        val catalogs = CatalogsApi(api.client)
        val rows = catalogs.documentTypes()
        assertEquals("hr/catalogs/document-types", api.last.route)
        assertEquals("INE", rows[0].name)
        assertTrue(rows[0].required)

        catalogs.createDocumentType("  Acta de nacimiento ")
        assertEquals("hr/catalogs/document-types", api.last.route)
        assertEquals(setOf("name"), api.last.bodyJson().keys)

        catalogs.updateDocumentType("t2", required = true)
        assertEquals("hr/catalogs/document-types/t2", api.last.route)
        assertEquals(setOf("required"), api.last.bodyJson().keys)
        assertEquals(JsonPrimitive(true), api.last.bodyJson()["required"])

        catalogs.deleteDocumentType("t2")
        assertEquals("hr/catalogs/document-types/t2", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun losCatalogosGlobalesDeRhUsanSusRutasPropias() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "hr/catalogs/genders" -> ok(GENDERS)
                "hr/catalogs/blood-types" -> ok(BLOOD)
                else -> ok("{}")
            }
        }
        val catalogs = CatalogsApi(api.client)
        assertEquals("Femenino", catalogs.genders().first().name)
        assertEquals("hr/catalogs/genders", api.last.route)
        assertEquals("O+", catalogs.bloodTypes().first().name)
        assertEquals("hr/catalogs/blood-types", api.last.route)

        catalogs.createGender("Otro")
        assertEquals("hr/catalogs/genders", api.last.route)
        assertEquals(setOf("name"), api.last.bodyJson().keys)

        catalogs.updateBloodType("b1", name = "O positivo")
        assertEquals("hr/catalogs/blood-types/b1", api.last.route)
        assertEquals(JsonPrimitive("O positivo"), api.last.bodyJson()["name"])

        catalogs.deleteGender("g2")
        assertEquals("hr/catalogs/genders/g2", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun elCatalogoDeDepartamentosReutilizaLosMismosEndpoints() = runTest {
        val api = MockApi { ok(DEPARTMENTS) }
        val catalogs = CatalogsApi(api.client)
        val rows = catalogs.departments()
        assertEquals("departments", api.last.route)
        assertEquals(12, rows.single().count?.users)

        catalogs.createDepartment("Oficina")
        assertEquals("departments", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        assertEquals(JsonPrimitive("Oficina"), api.last.bodyJson()["name"])

        catalogs.updateDepartment("d1", active = false)
        assertEquals("departments/d1", api.last.route)
        assertEquals(setOf("active"), api.last.bodyJson().keys)

        catalogs.removeDepartment("d1")
        assertEquals("departments/d1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    // ── Reglas de los formularios ────────────────────────────────────────

    @Test
    fun elNombreDelCatalogoPideAlMenosTresCaracteresSalvoDepartamentos() {
        assertNotNull(catalogNameProblem("ab"))
        assertNull(catalogNameProblem("INE"))
        assertNull(catalogNameProblem("TI", min = 2))
        assertNotNull(catalogNameProblem("a".repeat(81)))
    }

    @Test
    fun laClaveDelTipoDePermisoSeNormalizaComoElApi() {
        assertEquals("PERMISO_ESPECIAL", leaveKeyOf("permiso especial"))
        assertEquals("VACACIONES", leaveKeyOf("vacaciones"))
        assertEquals("PERMISO_ANUAL", leaveKeyOf("Permiso anual"))
        assertEquals("PERMISO_ANO", leaveKeyOf("Permiso año"))
        assertNotNull(leaveKeyProblem("AB"))
        assertNull(leaveKeyProblem("PERMISO"))
        assertNotNull(leaveKeyProblem("A".repeat(51)))
    }

    @Test
    fun elSalarioDiarioDelPuestoDebeSerPositivo() {
        assertNotNull(dailySalaryProblem(""))
        assertNotNull(dailySalaryProblem("abc"))
        assertNotNull(dailySalaryProblem("0"))
        assertNotNull(dailySalaryProblem("-5"))
        assertNull(dailySalaryProblem("315.04"))
    }

    @Test
    fun elTipoDePermisoSeEtiquetaEnEspanol() {
        assertEquals("Vacaciones", leaveTypeLabel("VACATION"))
        assertEquals("Permiso con goce", leaveTypeLabel("PAID_LEAVE"))
        assertEquals("Incapacidad", leaveTypeLabel("SICK_LEAVE"))
        assertEquals("Otro", leaveTypeLabel("OTRO_NUEVO"))
    }
}
