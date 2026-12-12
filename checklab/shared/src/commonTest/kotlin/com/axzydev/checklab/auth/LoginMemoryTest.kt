package com.axzydev.checklab.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class LoginMemoryTest {
    @Test
    fun sinEmpresaRecordadaPideElCodigo() {
        assertEquals(LoginStep.Company, initialLoginState(null, null).step)
        assertEquals(LoginStep.Company, initialLoginState("  ", "Algo").step)
    }

    @Test
    fun conEmpresaRecordadaAbreEnUsuarioYContrasena() {
        val state = initialLoginState("ithub", "ITHUB")
        assertEquals(LoginStep.Credentials, state.step)
        assertEquals("ithub", state.company)
        assertEquals("ITHUB", state.companyName)
    }

    @Test
    fun sinNombreGuardadoMuestraElCodigo() {
        assertEquals("ithub", initialLoginState("ithub", null).companyName)
    }
}
