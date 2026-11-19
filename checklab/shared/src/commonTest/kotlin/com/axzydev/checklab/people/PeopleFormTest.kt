package com.axzydev.checklab.people

import com.axzydev.checklab.core.network.ApiJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reglas del formulario de cuenta, importación, historial y expediente (sin red). */
class PeopleFormTest {
    // ── Validaciones del alta/cuenta (las mismas que `user-form` en la web) ──

    @Test
    fun elUsuarioPideDeTresA30Caracteres() {
        assertNotNull(usernameProblem(""))
        assertNotNull(usernameProblem("ab"))
        assertNull(usernameProblem("abc"))
        assertNull(usernameProblem("a".repeat(30)))
        assertNotNull(usernameProblem("a".repeat(31)))
    }

    @Test
    fun laContrasenaPideDoceCaracteresYEsOpcionalAlEditar() {
        assertNotNull(passwordProblem("", required = true))
        assertNull(passwordProblem("", required = false), "en la cuenta vacía significa conservar")
        assertNotNull(passwordProblem("Corta-123", required = true))
        assertNull(passwordProblem("Clave-Segura-2026", required = true))
        assertNotNull(passwordProblem("a".repeat(73), required = true))
    }

    @Test
    fun elCorreoSeValidaSoloSiSeEscribe() {
        assertNull(emailProblem(""))
        assertNull(emailProblem("ana@empresa.mx"))
        assertNotNull(emailProblem("ana@empresa"))
        assertNotNull(emailProblem("ana empresa.mx"))
        assertNotNull(emailProblem("ana@@empresa.mx"))
        assertNotNull(emailProblem("a".repeat(250) + "@empresa.mx"))
    }

    @Test
    fun elNombreYLosLimitesLaboralesSonLosDelApi() {
        assertNotNull(nameProblem("   "))
        assertNull(nameProblem("Ana"))
        assertNotNull(nameProblem("a".repeat(101)))
        assertNotNull(employeeNumberProblem("", required = true))
        assertNull(employeeNumberProblem("", required = false))
        assertNotNull(employeeNumberProblem("1".repeat(31), required = false))
        assertNotNull(jobTitleProblem("a".repeat(101)))
        assertNull(jobTitleProblem("a".repeat(100)))
    }

    @Test
    fun losCatalogosFiscalesYDeContactoCoincidenConLaWeb() {
        assertTrue(isValidRfc("GODE561231GR8"))
        assertTrue(isValidRfc("gode561231gr8"), "tolera minúsculas")
        assertFalse(isValidRfc("RFC"))
        assertTrue(isValidCurp("GODE561231HDFRRN09"))
        assertFalse(isValidCurp("GODE561231HDFRRN"))
        assertTrue(isValidNss("12345678901"))
        assertFalse(isValidNss("1234567890"))
        assertTrue(isValidPhone("+52 664 123 4567"))
        assertFalse(isValidPhone("664123456"))
        assertTrue(isValidPostal("22000"))
        assertFalse(isValidPostal("2200"))
        assertNull(rfcProblem(""))
        assertNotNull(rfcProblem("MAL"))
        assertNull(phoneProblem("6641234567"))
        assertNotNull(postalProblem("123"))
    }

    @Test
    fun elUsuarioSugeridoQuitaAcentosYEspacios() {
        assertEquals("jose.perez", suggestUsername("José Luis", "Pérez"))
        assertEquals("ana.lopez", suggestUsername("  Ana ", "  López "))
        assertEquals("", suggestUsername("", "Pérez"))
        assertEquals("", suggestUsername("Ana", ""))
    }

    // ── Importación con el formato de la plantilla web ──────────────────────

    @Test
    fun laImportacionAceptaLaPlantillaConEncabezadoEnComasOTabs() {
        val csv = """
            Nombre del empleado, Nombre de usuario, Contraseña
            Ana López, ana.lopez, Clave-Segura-2026
            Luis Pérez, luis.perez, Otra-Clave-2026
        """.trimIndent()
        val rows = parseImportText(csv)
        assertEquals(2, rows.size)
        assertEquals(2, rows[0].row, "la fila 1 es el encabezado, como en Excel")
        assertEquals("Ana López", rows[0].name)
        assertEquals("ana.lopez", rows[0].username)
        assertEquals(3, rows[1].row)

        val tsv = "Ana López\tana.lopez\tClave-Segura-2026"
        val single = parseImportText(tsv).single()
        assertEquals(2, single.row)
        assertEquals("Clave-Segura-2026", single.password)
    }

    @Test
    fun cadaFilaIncompletaSeReportaYNoSeImporta() {
        val rows = parseImportText("Ana\nLuis Pérez, luis.perez, corta")
        assertNotNull(importLineProblem(rows[0]), "sin usuario ni contraseña no pasa")
        assertNotNull(importLineProblem(rows[1]), "la contraseña de menos de 12 no pasa")
        assertNull(importLineProblem(ImportLine(2, "Ana", "ana.lopez", "Clave-Segura-2026")))
        assertNotNull(importLineProblem(ImportLine(2, "Ana", "ab", "Clave-Segura-2026")))
        assertTrue(parseImportText("").isEmpty())
    }

    // ── Historial de la cuenta ──────────────────────────────────────────────

    private val history = listOf(
        UserHistoryEntry("1", "USER_DEACTIVATED", "Baja de la cuenta", "Motivo: renuncia", "2026-11-05T18:00:00.000Z"),
        UserHistoryEntry("2", "USER_REACTIVATED", "Reactivación de la cuenta", "Se reactivó", "2026-11-07T18:00:00.000Z"),
        UserHistoryEntry("3", "ALGO_NUEVO", "Evento nuevo", "Detalle", "2026-11-05T19:00:00.000Z"),
    )

    @Test
    fun lasFamiliasSeparanCuentaDeOtrosSinPerderTiposNuevos() {
        assertEquals(HISTORY_FAMILY_ACCOUNT, historyFamily("USER_DEACTIVATED"))
        assertEquals(HISTORY_FAMILY_ACCOUNT, historyFamily("USER_REACTIVATED"))
        assertEquals(HISTORY_FAMILY_OTHER, historyFamily("ALGO_NUEVO"))
    }

    @Test
    fun elHistorialSeOrdenaDelMasRecienteYCuentaDiasEnLaZonaDelCliente() {
        val stats = historyStats(history, "America/Mexico_City")
        assertEquals(listOf("2026-11-07T18:00:00.000Z", "2026-11-05T19:00:00.000Z", "2026-11-05T18:00:00.000Z"), stats.sorted.map { it.timestamp })
        assertEquals(2, stats.account)
        assertEquals(1, stats.other)
        assertEquals(2, stats.days, "5 y 7 de noviembre")
        assertEquals("2", stats.newest?.id)
        assertEquals("1", stats.oldest?.id)
        assertEquals(0, historyStats(emptyList(), "America/Mexico_City").days)
    }

    @Test
    fun lasFechasDelHistorialSeMuevenSinSalirseDeLaZona() {
        assertEquals("2026-11-17", dateKeyInZone("2026-11-17T14:00:00.000Z", "America/Mexico_City"))
        assertEquals("2026-11-16", dateKeyInZone("2026-11-17T04:00:00.000Z", "America/Mexico_City"))
        assertEquals("2026-11-20", shiftDateKey("2026-11-17", 3))
        assertEquals("2026-11-14", shiftDateKey("2026-11-17", -3))
    }

    // ── Tablero de expedientes ──────────────────────────────────────────────

    @Test
    fun elEstadoDelExpedientePriorizaElObligatorio() {
        val requerido = RecordRow("u1", "Ana", missingRequired = listOf(Named("t1", "INE")), missingFields = listOf("curp"))
        val incompleto = RecordRow("u2", "Luis", missingDocuments = listOf(Named("t2", "Comprobante")))
        val incompletoDatos = RecordRow("u3", "Eva", missingFields = listOf("rfc"))
        val completo = RecordRow("u4", "Hugo")
        assertEquals(RECORD_REQUIRED, recordStatus(requerido))
        assertEquals(RECORD_INCOMPLETE, recordStatus(incompleto))
        assertEquals(RECORD_INCOMPLETE, recordStatus(incompletoDatos))
        assertEquals(RECORD_COMPLETE, recordStatus(completo))
        assertEquals("Falta obligatorio", recordStatusLabel(RECORD_REQUIRED))
        assertEquals("Completo", recordStatusLabel(RECORD_COMPLETE))
    }

    @Test
    fun losDatosPersonalesDelExpedienteTienenEtiquetaEnEspanol() {
        assertEquals("CURP", profileFieldLabel("curp"))
        assertEquals("Fecha de ingreso", profileFieldLabel("hireDate"))
        assertEquals("Teléfono de emergencia", profileFieldLabel("emergencyContactPhone"))
        assertEquals("otraClave", profileFieldLabel("otraClave"), "una clave nueva no se pierde")
    }

    @Test
    fun lasEtiquetasDeChecadasYCierresSonLegibles() {
        assertEquals("Entrada", punchTypeLabel("ENTRY"))
        assertEquals("Salida a comer", punchTypeLabel("LUNCH_START"))
        assertEquals("Checada de reloj", punchTypeLabel(null))
        assertEquals("Huella", punchMethodLabel("FINGERPRINT"))
        assertEquals("App", punchSourceLabel("APP"))
        assertEquals("Remoto", punchWorkModeLabel("REMOTO"))
        assertEquals("Corrección pendiente", adjustmentStatusLabel("PENDING"))
        assertEquals("Pensión alimenticia", discountLabel("CHILD_SUPPORT"))
    }

    @Test
    fun laExcepcionDePermisoOmiteLoQueNoSeLlena() {
        val simple = ApiJson.encodeToJsonElement(SetPermissionBody(scope = "ALL", reason = null, expiresAt = null)).jsonObject
        assertEquals(setOf("scope"), simple.keys)
        val completa = ApiJson.encodeToJsonElement(
            SetPermissionBody(scope = "OWN", reason = "Apoyo", expiresAt = "2026-12-31T00:00:00.000Z"),
        ).jsonObject
        assertEquals(JsonPrimitive("OWN"), completa["scope"])
        assertEquals(JsonPrimitive("Apoyo"), completa["reason"])
        assertEquals(JsonPrimitive("2026-12-31T00:00:00.000Z"), completa["expiresAt"])
    }
}
