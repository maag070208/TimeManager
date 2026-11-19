package com.axzydev.checklab.people

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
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

/*
 * Respuestas con la forma REAL del API (recortadas): `POST /hr/query` del
 * expediente, `GET /hr/:id`, `GET /hr/:id/punches`, `GET /dashboard/hr-records`,
 * `GET /users/:id/history` y `GET /users/:id/permissions`. Incluyen campos que
 * la app no usa a propósito: el decoder debe ignorarlos.
 */

private const val HR_TABLE = """{"data":[
{"id":"u1","username":"ana.lopez","name":"Ana López Ruiz","email":"ana@altamira.test","role":"CLIENT_STAFF",
"active":true,"jobTitle":"Surtidor","employeeNumber":"0121","department":{"id":"d1","name":"Almacén"},
"subarea":{"id":"s1","name":"Andén"},"middleName":"López","paternalSurname":"López","maternalSurname":"Ruiz",
"photoUrl":"/hr/u1/photo/raw?token=abc","gender":{"id":"g1","name":"Femenino","active":true},
"bloodType":{"id":"b1","name":"O+","active":true},"medicalConditions":null,"allergies":null,
"birthDate":"1995-04-12","hireDate":"2024-02-01","rfc":"LORA950412AB1","curp":"LORA950412MDFRRN09","nss":"12345678901",
"streetAddress":"Av. Juárez 201","neighborhood":"Centro","postalCode":"54000","city":"Tlalnepantla",
"addressState":"México","country":"México","personalPhone":"5551234567","workPhone":null,
"emergencyContactName":"Luis López","emergencyContactPhone":"5559876543","emergencyContactRelationship":"Padre",
"discounts":[{"type":"IMSS","note":"Descuento mensual"}],"createdAt":"2026-01-02T10:00:00.000Z"},
{"id":"u2","username":"luis.perez","name":"Luis Pérez","email":null,"role":"HUMAN_RESOURCES","active":false,
"jobTitle":null,"employeeNumber":null,"department":null,"subarea":null,"middleName":null,"paternalSurname":null,
"maternalSurname":null,"photoUrl":null,"gender":null,"bloodType":null,"medicalConditions":null,"allergies":null,
"birthDate":null,"hireDate":null,"rfc":null,"curp":null,"nss":null,"streetAddress":null,"neighborhood":null,
"postalCode":null,"city":null,"addressState":null,"country":null,"personalPhone":null,"workPhone":null,
"emergencyContactName":null,"emergencyContactPhone":null,"emergencyContactRelationship":null,
"discounts":[],"createdAt":"2026-02-02T10:00:00.000Z"}],
"total":2,"page":1,"pageIndex":0,"totalPages":1,"limit":50,"nextCursor":null}"""

private const val USERS_TABLE = """{"data":[{"id":"u1","username":"ana.lopez","name":"Ana López Ruiz",
"email":"ana@altamira.test","role":"CLIENT_STAFF","active":true,"jobTitle":"Surtidor","employeeNumber":"0121",
"department":{"id":"d1","name":"Almacén"},"subarea":null,"createdAt":"2026-01-02T10:00:00.000Z"}],
"total":1,"page":1,"limit":50}"""

private const val STATS = """{"total":120,"active":115,"inactive":5,"roles":{"CLIENT_STAFF":100,"HUMAN_RESOURCES":15,"CLIENT_ADMIN":5}}"""

private const val HR_PROFILE = """{"id":"u1","username":"ana.lopez","name":"Ana López Ruiz","email":"ana@altamira.test",
"role":"CLIENT_STAFF","active":true,"jobTitle":"Surtidor","employeeNumber":"0121",
"department":{"id":"d1","name":"Almacén"},"subarea":{"id":"s1","name":"Andén"},
"middleName":"López","paternalSurname":"López","maternalSurname":"Ruiz","photoUrl":"/hr/u1/photo/raw?token=abc",
"gender":{"id":"g1","name":"Femenino","active":true},"bloodType":{"id":"b1","name":"O+","active":true},
"medicalConditions":"Ninguna","allergies":"Ninguna","birthDate":"1995-04-12","hireDate":"2024-02-01",
"rfc":"LORA950412AB1","curp":"LORA950412MDFRRN09","nss":"12345678901","streetAddress":"Av. Juárez 201",
"neighborhood":"Centro","postalCode":"54000","city":"Tlalnepantla","addressState":"México","country":"México",
"personalPhone":"5551234567","workPhone":null,"emergencyContactName":"Luis López",
"emergencyContactPhone":"5559876543","emergencyContactRelationship":"Padre",
"discounts":[{"type":"IMSS","note":"Descuento mensual"}],"createdAt":"2026-01-02T10:00:00.000Z"}"""

private const val PUNCHES = """{"range":{"from":"2026-11-04","to":"2026-11-17","timezone":"America/Mexico_City"},
"punches":[{"id":"p1","occurredAt":"2026-11-17T14:00:00.000Z","source":"APP","type":"ENTRY","method":null,
"clock":null,"workMode":"PRESENCIAL","location":{"latitude":19.43,"longitude":-99.13,"gpsAccuracyMeters":12},
"clientReportedAt":"2026-11-17T14:00:05.000Z","note":null,"receivedAt":"2026-11-17T14:00:06.000Z",
"adjustments":[{"id":"a1","status":"APPROVED","reason":"Llegué antes","proposedAt":"2026-11-17T14:10:00.000Z",
"decisionNote":"Ok","createdAt":"2026-11-17T14:05:00.000Z","decidedAt":"2026-11-17T15:00:00.000Z"}]},
{"id":"p2","occurredAt":"2026-11-17T13:00:00.000Z","source":"CLOCK","type":null,"method":"FINGERPRINT",
"clock":"Andén 3","workMode":null,"location":null,"clientReportedAt":null,"note":null,
"receivedAt":"2026-11-17T13:00:01.000Z","adjustments":[]}]}"""

private const val OVERVIEW = """{"employee":{"id":"u1","name":"Ana López Ruiz","employeeNumber":"0121",
"jobTitle":"Surtidor","department":"Almacén","active":true},
"summary":{"documents":2,"missingRequiredDocuments":1,"punchesLast30Days":20,"disciplinaryReportsLastYear":0},
"schedule":{"id":"sc1","name":"Vespertino almacén","validFrom":"2026-01-01"},
"documents":[{"id":"doc1","name":"INE.pdf","type":"Identificación","uploadedAt":"2026-11-01T10:00:00.000Z"}],
"punches":[{"id":"p1","occurredAt":"2026-11-17T14:00:00.000Z","method":"FACE","clock":"Andén 3","source":"CLOCK"}]}"""

private const val RECORDS = """{"summary":{"employees":120,"complete":80,"missingRequired":30,"missingDocuments":10,"missingFields":25},
"rows":[{"userId":"u1","name":"Ana López Ruiz","employeeNumber":"0121","jobTitle":"Surtidor",
"departmentId":"d1","departmentName":"Almacén",
"missingRequired":[{"id":"t1","name":"INE"}],"missingDocuments":[{"id":"t2","name":"Comprobante"}],
"missingFields":["curp","nss"],
"requiredDocuments":[{"id":"t1","name":"INE","delivered":false}],
"otherDocuments":[{"id":"t2","name":"Comprobante","delivered":false}],
"filledFields":["rfc","birthDate"]}]}"""

private const val HISTORY = """[
{"id":"audit-1","type":"USER_DEACTIVATED","title":"Baja de la cuenta",
"detail":"Motivo: renuncia","timestamp":"2026-11-05T18:00:00.000Z"},
{"id":"audit-2","type":"USER_REACTIVATED","title":"Reactivación de la cuenta",
"detail":"Se reactivó la cuenta","timestamp":"2026-11-07T18:00:00.000Z"}]"""

private const val PERMISSIONS = """[{"permission":"hr.records","module":"Personal","name":"Expedientes",
"scopes":["NONE","OWN","AREA","ALL"],"sensitive":false,"roleScope":"ALL","effective":"OWN",
"exception":{"scope":"OWN","reason":"Apoyo temporal","expiresAt":"2026-12-31T00:00:00.000Z","grantedById":"admin"}},
{"permission":"users.delete","module":"Usuarios","name":"Borrar cuentas","scopes":["NONE","ALL"],
"sensitive":true,"roleScope":"NONE","effective":"NONE","exception":null}]"""

private const val ROLES = """[{"key":"CLIENT_ADMIN","name":"Administrador del cliente","description":"Administra su empresa",
"module":"Cliente","staff":true,"system":true,"active":true,"sortOrder":1,"userCount":2},
{"key":"ADMIN","name":"Administrador de plataforma","description":null,"module":"Plataforma","staff":false,
"system":true,"active":true,"sortOrder":0,"userCount":0}]"""

private const val DOCUMENTS = """[{"id":"doc1","documentTypeId":"t1","documentType":{"id":"t1","name":"INE"},
"originalName":"INE.pdf","mimeType":"application/pdf","sizeBytes":1024,
"url":"https://s3.test/ine.pdf?signature=abc","uploadedById":"admin","createdAt":"2026-11-01T10:00:00.000Z"}]"""

class PeopleApiTest {
    @Test
    fun laListaConExpedienteLeeHrQueryConSusFiltros() = runTest {
        val api = MockApi { ok(HR_TABLE) }
        val page = PeopleApi(api.client).people("ana", active = true, page = 1, limit = 50, departmentId = "d1", records = true)

        assertEquals("hr/query", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive(1), body["page"])
        assertEquals(JsonPrimitive(50), body["limit"])
        val filters = body["filters"]!!.jsonObject
        assertEquals(JsonPrimitive("ana"), filters["name"])
        assertEquals(JsonPrimitive(true), filters["active"])
        assertEquals(JsonPrimitive("d1"), filters["departmentId"])

        assertEquals(2, page.total)
        val ana = page.data.first()
        assertEquals("Ana López Ruiz", ana.name)
        assertEquals("Almacén", ana.department?.name)
        assertEquals("O+", ana.bloodType?.name)
        assertEquals("IMSS", ana.discounts.first().type)
        assertNull(page.data[1].email)
    }

    @Test
    fun sinExpedienteLaListaSaleDeLasCuentas() = runTest {
        val api = MockApi { ok(USERS_TABLE) }
        val page = PeopleApi(api.client).people("", active = false, records = false)
        assertEquals("users/query", api.last.route)
        val filters = api.last.bodyJson()["filters"]!!.jsonObject
        assertEquals(JsonPrimitive(false), filters["active"])
        assertTrue("departmentId" !in filters, "sin área no se manda la clave")
        assertEquals(1, page.total)
        assertEquals("ana.lopez", page.data.first().username)
    }

    @Test
    fun losTotalesDeLaPlantillaVienenDeHrStats() = runTest {
        val api = MockApi { ok(STATS) }
        val stats = PeopleApi(api.client).stats()
        assertEquals("hr/stats", api.last.route)
        assertEquals(120, stats.total)
        assertEquals(115, stats.active)
        assertEquals(5, stats.inactive)
        assertEquals(100, stats.roles["CLIENT_STAFF"])
    }

    @Test
    fun elExpedienteParseaTodosLosCamposReales() = runTest {
        val api = MockApi { ok(HR_PROFILE) }
        val person = PeopleApi(api.client).profile("u1")
        assertEquals("hr/u1", api.last.route)
        assertEquals("Ana López Ruiz", person.name)
        assertEquals("Femenino", person.gender?.name)
        assertEquals("1995-04-12", person.birthDate)
        assertEquals("LORA950412AB1", person.rfc)
        assertEquals("Padre", person.emergencyContactRelationship)
        assertEquals("Descuento mensual", person.discounts.single().note)
        assertEquals("/hr/u1/photo/raw?token=abc", person.photoUrl)
    }

    @Test
    fun elHistorialDeChecadasMandaElRangoYPARSeaUbicacionYAjustes() = runTest {
        val api = MockApi { ok(PUNCHES) }
        val history = PeopleApi(api.client).punches("u1", "2026-11-04", "2026-11-17")
        assertEquals("hr/u1/punches", api.last.route)
        assertEquals("2026-11-04", api.last.url.parameters["from"])
        assertEquals("2026-11-17", api.last.url.parameters["to"])
        assertEquals("America/Mexico_City", history.range?.timezone)
        assertEquals(2, history.punches.size)
        val remote = history.punches.first()
        assertEquals("APP", remote.source)
        assertEquals(19.43, remote.location?.latitude)
        assertEquals("APPROVED", remote.adjustments.single().status)
        assertEquals("FINGERPRINT", history.punches[1].method)
        assertNull(history.punches[1].location)
    }

    @Test
    fun laActividadDelExpedienteIncluyeChecadasRecientes() = runTest {
        val api = MockApi { ok(OVERVIEW) }
        val overview = PeopleApi(api.client).overview("u1")
        assertEquals("hr/u1/overview", api.last.route)
        assertEquals("Vespertino almacén", overview.schedule?.name)
        assertEquals(1, overview.summary.missingRequiredDocuments)
        assertEquals("CLOCK", overview.punches.single().source)
        assertEquals("INE.pdf", overview.documents.single().name)
    }

    @Test
    fun elAltaDePersonaMandaLosCamposDelFormulario() = runTest {
        val api = MockApi { ok(HR_PROFILE) }
        PeopleApi(api.client).create(
            CreatePerson(
                username = "ana.lopez",
                password = "Clave-Segura-2026",
                name = "Ana",
                middleName = "López",
                paternalSurname = "López",
                maternalSurname = "Ruiz",
                email = "ana@altamira.test",
                jobTitle = "Surtidor",
                employeeNumber = "0121",
                departmentId = "d1",
                subareaId = "s1",
                role = "CLIENT_STAFF",
            ),
        )
        assertEquals("users", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("ana.lopez"), body["username"])
        assertEquals(JsonPrimitive("Ana"), body["name"])
        assertEquals(JsonPrimitive("López"), body["paternalSurname"])
        assertEquals(JsonPrimitive("s1"), body["subareaId"])
        assertEquals(JsonPrimitive("CLIENT_STAFF"), body["role"])
        assertNull(body["roles"], "sin roles adicionales no se manda la clave")
    }

    @Test
    fun elAltaSinCorreoNiApellidosNoMandaNulos() = runTest {
        val api = MockApi { ok("{}") }
        runCatching { PeopleApi(api.client).create(CreatePerson(username = "nuevo", password = "Clave-Segura-2026", name = "Nuevo")) }
        assertEquals(setOf("username", "password", "name"), api.last.bodyJson().keys)
    }

    @Test
    fun laCuentaActualizaRolYContrasenaPorSeparado() = runTest {
        val api = MockApi { ok(HR_PROFILE) }
        val people = PeopleApi(api.client)
        people.updateUser("u1", UpdateUser(role = "HUMAN_RESOURCES", roles = listOf("CLIENT_ADMIN")))
        assertEquals("users/u1", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("HUMAN_RESOURCES"), body["role"])
        assertEquals(JsonArray(listOf(JsonPrimitive("CLIENT_ADMIN"))), body["roles"])

        people.changePassword("u1", "Otra-Clave-2026")
        assertEquals("users/u1/password", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        assertEquals(JsonPrimitive("Otra-Clave-2026"), api.last.bodyJson()["password"])
    }

    @Test
    fun laDisponibilidadVaEnPostYSinExceptIdCuandoEsAlta() = runTest {
        val api = MockApi { ok("""{"available":true}""") }
        val result = PeopleApi(api.client).availability("username", "ana.lopez")
        assertEquals("users/availability", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("username"), body["field"])
        assertEquals(JsonPrimitive("ana.lopez"), body["value"])
        assertEquals(setOf("field", "value"), body.keys)
        assertTrue(result.available)
    }

    @Test
    fun laBajaLlevaMotivoYAvisoYLaReactivacionVaPorSuRuta() = runTest {
        val api = MockApi { ok("""{"id":"u1","active":false}""") }
        val people = PeopleApi(api.client)
        people.deactivate("u1", "Renuncia")
        assertEquals("users/u1/deactivate", api.last.route)
        assertEquals(HttpMethod.Patch, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("Renuncia"), body["reason"])
        assertEquals(JsonPrimitive(true), body["notifyUser"])

        people.reactivate("u1")
        assertEquals("users/u1/reactivate", api.last.route)
        assertEquals(HttpMethod.Patch, api.last.method)
    }

    @Test
    fun elBorradoForzadoLlevaElQueryForce() = runTest {
        val api = MockApi { ok("""{"soft":false,"forced":true,"data":{}}""") }
        PeopleApi(api.client).deleteUser("u1", force = true)
        assertEquals("users/u1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
        assertEquals("true", api.last.url.parameters["force"])
    }

    @Test
    fun elPerfilMandaElFormularioCompletoConNulosParaLimpiar() = runTest {
        val api = MockApi { ok(HR_PROFILE) }
        PeopleApi(api.client).updateProfile(
            "u1",
            ProfileUpdate(
                name = "Ana",
                middleName = null,
                paternalSurname = "López",
                maternalSurname = null,
                email = null,
                employeeNumber = "0121",
                jobTitle = null,
                checkinMode = "HYBRID",
                departmentId = null,
                subareaId = null,
                genderId = null,
                bloodTypeId = null,
                medicalConditions = null,
                allergies = null,
                birthDate = "1995-04-12",
                hireDate = null,
                rfc = null,
                curp = null,
                nss = null,
                streetAddress = null,
                neighborhood = null,
                postalCode = null,
                city = null,
                addressState = null,
                country = "México",
                personalPhone = null,
                workPhone = null,
                emergencyContactName = null,
                emergencyContactPhone = null,
                emergencyContactRelationship = null,
            ),
        )
        assertEquals("hr/u1/profile", api.last.route)
        assertEquals(HttpMethod.Patch, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("Ana"), body["name"])
        assertEquals(JsonNull, body["email"], "un campo vacío se manda como null para limpiarlo")
        assertEquals(JsonNull, body["curp"])
        assertEquals(JsonPrimitive("México"), body["country"])
        assertTrue("birthDate" in body.keys && "hireDate" in body.keys)
    }

    @Test
    fun losDescuentosSeReemplazanConSuTipoYNota() = runTest {
        val api = MockApi { ok(HR_PROFILE) }
        PeopleApi(api.client).setDiscounts("u1", listOf(EmployeeDiscount("IMSS", "Descuento mensual"), EmployeeDiscount("INFONAVIT", null)))
        assertEquals("hr/u1/discounts", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        val sent = api.last.bodyJson()["discounts"]!!.jsonArray.map { it.jsonObject }
        assertEquals(JsonPrimitive("IMSS"), sent[0]["type"])
        assertEquals(JsonPrimitive("Descuento mensual"), sent[0]["note"])
        assertEquals(setOf("type"), sent[1].keys, "la nota vacía no se manda")
    }

    @Test
    fun losDocumentosSeListanYSeBorranPorSuRuta() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "hr/u1/documents" -> ok(DOCUMENTS)
                else -> ok("""{"id":"doc1"}""")
            }
        }
        val people = PeopleApi(api.client)
        val docs = people.documents("u1")
        assertEquals("t1", docs.single().documentTypeId)
        assertEquals("INE", docs.single().documentType?.name)
        assertTrue(docs.single().url.startsWith("https://s3.test/"))
        people.removeDocument("u1", "doc1")
        assertEquals("hr/u1/documents/doc1", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun elTableroDeExpedientesParseaFaltantesYEntregados() = runTest {
        val api = MockApi { ok(RECORDS) }
        val records = PeopleApi(api.client).records()
        assertEquals("dashboard/hr-records", api.last.route)
        assertEquals(120, records.summary.employees)
        val row = records.rows.single()
        assertEquals("INE", row.missingRequired.single().name)
        assertEquals(listOf("curp", "nss"), row.missingFields)
        assertEquals("Comprobante", row.otherDocuments.single().name)
    }

    @Test
    fun losAvisosDeFaltantesVanAUnoYaTodos() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "hr/notify-missing-records" -> ok("""{"notified":2,"emailed":1,"skipped":0}""")
                else -> ok("""{"notified":true,"emailed":true}""")
            }
        }
        val people = PeopleApi(api.client)
        people.notifyMissingRecords("u1")
        assertEquals("hr/u1/notify-missing-records", api.last.route)
        assertEquals(HttpMethod.Post, api.last.method)

        val result = people.notifyMissingRecordsBulk(listOf("u1", "u2"))
        assertEquals("hr/notify-missing-records", api.last.route)
        assertEquals(JsonArray(listOf(JsonPrimitive("u1"), JsonPrimitive("u2"))), api.last.bodyJson()["userIds"])
        assertEquals(2, result.notified)
    }

    @Test
    fun elHistorialDeLaCuentaParseaElTimeline() = runTest {
        val api = MockApi { ok(HISTORY) }
        val entries = PeopleApi(api.client).history("u1")
        assertEquals("users/u1/history", api.last.route)
        assertEquals(2, entries.size)
        assertEquals("USER_DEACTIVATED", entries[0].type)
        assertEquals("Motivo: renuncia", entries[0].detail)
        assertEquals("USER_REACTIVATED", entries[1].type)
    }

    @Test
    fun losPermisosSeListanYSeAjustanPorPersona() = runTest {
        val api = MockApi { ok(PERMISSIONS) }
        val people = PeopleApi(api.client)
        val rows = people.permissions("u1")
        assertEquals("users/u1/permissions", api.last.route)
        assertEquals("OWN", rows.first().exception?.scope)
        assertEquals("ALL", rows.first().roleScope)
        assertTrue(rows[1].sensitive)

        people.setPermission("u1", "hr.records", SetPermissionBody("ALL", "Apoyo", "2026-12-31T00:00:00.000Z"))
        assertEquals("users/u1/permissions/hr.records", api.last.route)
        assertEquals(HttpMethod.Put, api.last.method)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("ALL"), body["scope"])
        assertEquals(JsonPrimitive("Apoyo"), body["reason"])
        assertEquals(JsonPrimitive("2026-12-31T00:00:00.000Z"), body["expiresAt"])

        people.removePermission("u1", "hr.records")
        assertEquals("users/u1/permissions/hr.records", api.last.route)
        assertEquals(HttpMethod.Delete, api.last.method)
    }

    @Test
    fun elCatalogoDeRolesParseaStaffYActivos() = runTest {
        val api = MockApi { ok(ROLES) }
        val roles = PeopleApi(api.client).roles()
        assertEquals("permissions/roles", api.last.route)
        assertTrue(roles.first().staff)
        assertEquals("CLIENT_ADMIN", roles.first().key)
        assertEquals(false, roles[1].staff)
    }

    @Test
    fun laFotoSePidePorLaRutaFirmadaSinLaBarraInicial() = runTest {
        val api = MockApi { ok("bytes-de-foto") }
        val bytes = PeopleApi(api.client).photo("/hr/u1/photo/raw?token=abc")
        assertEquals("hr/u1/photo/raw", api.last.route)
        assertEquals("abc", api.last.url.parameters["token"])
        assertEquals("bytes-de-foto", bytes.decodeToString())
    }

    @Test
    fun elErrorDelApiLlegaComoMensajeMostrable() = runTest {
        val api = MockApi { fail(403, "FORBIDDEN", "No tienes permiso para ver este expediente.") }
        val error = runCatching { PeopleApi(api.client).profile("u1") }.exceptionOrNull()
        assertNotNull(error)
        assertEquals("No tienes permiso para ver este expediente.", error.message)
    }

    @Test
    fun losCatalogosDelExpedienteSonRutasPropias() = runTest {
        val api = MockApi { ok("[]") }
        val people = PeopleApi(api.client)
        people.documentTypes()
        assertEquals("hr/catalogs/document-types", api.last.route)
        people.genders()
        assertEquals("hr/catalogs/genders", api.last.route)
        people.bloodTypes()
        assertEquals("hr/catalogs/blood-types", api.last.route)
    }
}
