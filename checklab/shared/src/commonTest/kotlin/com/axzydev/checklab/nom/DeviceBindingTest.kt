package com.axzydev.checklab.nom

import com.axzydev.checklab.core.device.DeviceIdentity
import com.axzydev.checklab.core.device.DeviceKey
import com.axzydev.checklab.core.device.DeviceKeyException
import com.axzydev.checklab.core.device.DevicePublicKey
import com.axzydev.checklab.core.storage.InMemorySecureStore
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeKey(var biometric: Boolean = true, var invalidated: Boolean = false) : DeviceKey {
    var generation = 1
    val signed = mutableListOf<String>()
    override fun identity() = DeviceIdentity("hw-1", "ANDROID", "Pixel 8")
    override fun publicKey() = DevicePublicKey("KEY$generation", biometric)
    override suspend fun sign(payload: String, reason: String): String {
        if (invalidated) throw DeviceKeyException.Invalidated()
        signed += payload
        return "SIG"
    }
    override fun reset() {
        generation++
        invalidated = false
    }
}

class DeviceBindingTest {
    @Test
    fun registraElTelefonoYFirmaLaChecadaConSuId() = runTest {
        val api = MockApi { request ->
            when (request.route) {
                "nom/me/device" -> ok("""{"required":true,"device":{"id":"d1","status":"ACTIVE","biometric":true}}""")
                else -> ok("{}")
            }
        }
        val key = FakeKey()
        val binding = DeviceBinding(NomApi(api.client), key, InMemorySecureStore())
        val registration = binding.register("u1")!!
        assertEquals("hw-1", api.last.bodyJson()["hardwareId"]!!.jsonPrimitive.content)
        assertNull(blockOfDevice(registration))

        val signed = binding.sign("u1", registration, PunchRequest(PunchType.ENTRY, clientEventId = "e1"))
        assertEquals(DeviceProof("d1", "SIG"), signed.device)
        assertEquals("tm-punch-v1\nu1\nd1\ne1\nENTRY", key.signed.single())
    }

    @Test
    fun telefonoDeOtraPersonaPendienteOSinBiometriaBloquean() = runTest {
        var response = """{"required":true,"device":{"id":"d1","status":"PENDING","biometric":true}}"""
        var otherPerson = false
        val api = MockApi { request ->
            if (request.route == "nom/me/device" && otherPerson) fail(409, "DEVICE_BELONGS_TO_OTHER_PERSON", "ajeno") else ok(response)
        }
        val binding = DeviceBinding(NomApi(api.client), FakeKey(), InMemorySecureStore())
        assertEquals(DeviceBlock.Pending, blockOfDevice(binding.register("u1")))

        response = """{"required":true,"device":{"id":"d1","status":"ACTIVE","biometric":false}}"""
        assertEquals(DeviceBlock.NotBiometric, blockOfDevice(binding.register("u1")))

        otherPerson = true
        assertEquals(DeviceBlock.OtherPerson, blockOfDevice(binding.register("u1")))

        response = """{"required":false,"device":{"id":"d1","status":"PENDING","biometric":true}}"""
        otherPerson = false
        assertNull(blockOfDevice(binding.register("u1")), "sin «exigir teléfono» nada bloquea")
    }

    @Test
    fun sinRedUsaLoUltimoRegistrado() = runTest {
        var online = true
        val api = MockApi { if (!online) throw IllegalStateException("sin red") else ok("""{"required":true,"device":{"id":"d1","status":"ACTIVE","biometric":true}}""") }
        val binding = DeviceBinding(NomApi(api.client), FakeKey(), InMemorySecureStore())
        binding.register("u1")
        online = false
        assertEquals("d1", binding.register("u1")?.device?.id)
    }

    @Test
    fun siCambiaLaHuellaRegistraUnaLlaveNueva() = runTest {
        val api = MockApi { ok("""{"required":true,"device":{"id":"d1","status":"ACTIVE","biometric":true}}""") }
        val key = FakeKey()
        val binding = DeviceBinding(NomApi(api.client), key, InMemorySecureStore())
        val registration = binding.register("u1")!!
        key.invalidated = true
        assertFailsWith<DeviceKeyException.Invalidated> {
            binding.sign("u1", registration, PunchRequest(PunchType.ENTRY, clientEventId = "e1"))
        }
        assertTrue(api.last.bodyJson()["publicKey"]!!.jsonPrimitive.content == "KEY2", "se registra la llave nueva")
    }
}
