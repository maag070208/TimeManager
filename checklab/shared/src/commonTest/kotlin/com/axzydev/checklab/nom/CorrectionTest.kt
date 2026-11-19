package com.axzydev.checklab.nom

import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CorrectionTest {
    @Test
    fun laHoraSeAjustaSinSalirseDelDia() {
        assertEquals(8 * 60 + 15, shiftMinutes(8 * 60, 15))
        assertEquals(0, shiftMinutes(5, -15))
        assertEquals(23 * 60 + 59, shiftMinutes(23 * 60 + 50, 15))
        assertEquals("08:05", formatMinutes(8 * 60 + 5))
        assertEquals("00:00", formatMinutes(0))
    }

    @Test
    fun laHoraEquivocadaPideUnaHoraDistinta() {
        assertFalse(correctionReady(CorrectionReason.WRONG_TIME, 480, 480, ""))
        assertTrue(correctionReady(CorrectionReason.WRONG_TIME, 480, 485, ""))
    }

    @Test
    fun otroMotivoPideExplicarYLosDemasBastaConElegirlos() {
        assertFalse(correctionReady(CorrectionReason.OTHER, 480, 480, "  no "))
        assertTrue(correctionReady(CorrectionReason.OTHER, 480, 480, "Se cayó la red"))
        assertTrue(correctionReady(CorrectionReason.WRONG_TYPE, 480, 480, ""))
        assertTrue(correctionReady(CorrectionReason.NOT_ME, 480, 480, ""))
    }

    @Test
    fun elMensajeLlevaElMotivoYElComentarioSiLoHay() {
        assertEquals("Yo no hice esta checada", correctionMessage(CorrectionReason.NOT_ME, "   "))
        assertEquals("La hora no es correcta. Llegué antes", correctionMessage(CorrectionReason.WRONG_TIME, " Llegué antes "))
        // El API exige al menos 5 caracteres en el motivo: todos los motivos fijos los cumplen solos.
        CorrectionReason.entries.forEach { assertTrue(correctionMessage(it, "").length >= 5) }
    }

    @Test
    fun laCorreccionVaAlEndpointDeDiscrepanciasConLaHoraPropuesta() = runTest {
        val api = MockApi { ok("""{"id":"d1"}""") }
        NomApi(api.client).reportDiscrepancy("p1", correctionMessage(CorrectionReason.WRONG_TIME, ""), "2026-11-18T14:05:00Z")
        assertEquals("nom/me/discrepancies", api.last.route)
        val body = api.last.bodyJson()
        assertEquals(JsonPrimitive("p1"), body["punchId"])
        assertEquals(JsonPrimitive("La hora no es correcta"), body["reason"])
        assertEquals(JsonPrimitive("2026-11-18T14:05:00Z"), body["expectedOccurredAt"])
    }

    @Test
    fun laChecadaYaNoMandaModalidadParaQueValgaLaDeRh() = runTest {
        val api = MockApi { ok("""{"created":true,"punch":{"id":"p1","type":"ENTRY","occurredAt":"2026-11-08T15:00:00.000Z"}}""") }
        NomApi(api.client).punch(PunchRequest(PunchType.ENTRY))
        assertFalse("workMode" in api.last.bodyJson().keys)
    }
}
