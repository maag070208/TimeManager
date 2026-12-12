package com.axzydev.checklab.navigation

import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.auth.TenantInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val tenant = TenantInfo("t1", "altamira", "Grupo Logístico Altamira", "America/Mexico_City")

private fun me(vararg permissions: String) = Me(
    id = "u", username = "u", name = "Persona Demo", role = "X",
    tenant = tenant,
    permissions = permissions.associateWith { PermissionScope.ALL },
)

private fun ids(me: Me) = visibleMenu(me).flatMap { s -> s.items.map { it.id } }

class MenuTest {
    @Test
    fun miJornadaNoEstaEnLaBarraPorqueElInicioEsLaChecada() {
        val tabs = bottomTabs(me("attendance.view"))
        assertTrue(tabs.none { it.id == MY_WORKDAY || it.id == "notifications" })
        assertTrue(menuItem(MY_WORKDAY) != null && menuItem("notifications") != null, "siguen en el drawer")
    }

    @Test
    fun elBotonChecarQuedaAlCentro() {
        val (left, right) = splitAroundCenter(bottomTabs(me("attendance.view")))
        assertEquals(listOf(HOME), left.map { it.id })
        assertEquals(listOf("profile"), right.map { it.id })
        val (l4, r4) = splitAroundCenter(listOf("a", "b", "c", "d").map { BottomTab(it, it, com.axzydev.checklab.design.Lucide.House) })
        assertEquals(2, l4.size)
        assertEquals(2, r4.size)
    }

    @Test
    fun soloQuienEsDeUnClienteVeElBotonChecar() {
        assertTrue(showsCheckButton(me("attendance.view")))
        assertTrue(!showsCheckButton(me("attendance.view").copy(tenant = null)))
    }

    @Test
    fun soloElPersonalDeAPieEntraDirectoAChecar() {
        assertTrue(me("attendance.view").isWorker)
        assertTrue(!me("attendance.view", "hr.records").isWorker)
        assertTrue(!me().isWorker)
        assertTrue(!me("attendance.view").copy(tenant = null).isWorker)
    }

    @Test
    fun elPersonalSoloVeSuInicioJornadaYAvisos() {
        assertEquals(listOf(HOME, "myWorkday", "notifications", "profile"), ids(me("attendance.view")))
    }

    @Test
    fun laAppDeClientesPorAhoraEsSoloDelEmpleado() {
        val rh = me("hr.records", "time_clock.view", "overtime.view", "payroll.view")
        assertEquals(listOf(HOME, "myWorkday", "notifications", "profile"), ids(rh))
        assertTrue(employeeView(rh), "RH y admin entran directo a checar")
    }

    @Test
    fun cadaPantallaSaleConSuPermisoComoEnLaWeb() {
        val rh = visibleMenu(me("hr.records", "time_clock.view", "overtime.view"), employeeOnly = false).flatMap { s -> s.items.map { it.id } }
        assertTrue("employees" in rh && "employeeRecords" in rh && "attendance" in rh && "overtime" in rh)
        assertTrue("payroll" !in rh && "roles" !in rh && "tenants" !in rh)
    }

    @Test
    fun laConsolaDePlataformaNoSeLeOfreceALosClientes() {
        val clientMenu = MENU.flatMap { s -> s.items.map { it.id } }
        assertTrue("tenants" !in clientMenu && "clients" !in clientMenu && "plans" !in clientMenu)
    }

    @Test
    fun unaSeccionSinEntradasVisiblesNoSeMuestra() {
        val titles = visibleMenu(me("attendance.view")).map { it.title }
        assertEquals(listOf<String?>(null), titles)
    }

    @Test
    fun laBarraInferiorTieneLasSeccionesBaseYMenuAlFinal() {
        val tabs = bottomTabs(me("attendance.view"))
        assertEquals(listOf(HOME, "profile"), tabs.map { it.id })
        assertEquals(listOf("Inicio", "Perfil"), tabs.map { it.label })
    }

    @Test
    fun cadaPestanaDeSeccionAbreUnaSeccionQueExiste() {
        bottomTabs(me()).forEach { assertTrue(menuItem(it.id) != null, "sin sección: ${it.id}") }
    }

    @Test
    fun enUnaSeccionDelDrawerSeMarcaMenu() {
        val tabs = bottomTabs(me("payroll.view"))
        assertEquals("profile", selectedTab("profile", tabs))
        assertEquals(HOME, selectedTab(HOME, tabs))
        assertEquals(null, selectedTab("payroll", tabs))
    }
}
