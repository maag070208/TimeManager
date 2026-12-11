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

private fun platformMe(vararg permissions: String) = Me(
    id = "p", username = "p", name = "Equipo CheckLab", role = "ADMIN",
    tenant = null,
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
        assertTrue(!employeeView(platformMe("tenants.view")), "la app interna no cambia")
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
        assertTrue(PLATFORM_CLIENTS !in clientMenu && PLATFORM_PLANS !in clientMenu && PLATFORM_OPERATE !in clientMenu)
        assertTrue("tenants" !in clientMenu)
    }

    @Test
    fun laAppInternaTieneSuMenuDePlataforma() {
        val platform = ids(platformMe("tenants.view", "plans.view"))
        assertTrue(PLATFORM_CLIENTS in platform && PLATFORM_PLANS in platform && PLATFORM_OPERATE in platform)
        assertTrue(MY_WORKDAY !in platform, "la plataforma no tiene jornada propia")
        assertTrue("employees" !in platform, "sin cliente elegido no se ven secciones del cliente")
        assertEquals(listOf(HOME, "profile"), bottomTabs(platformMe("tenants.view")).map { it.id })
    }

    @Test
    fun operarUnClienteSumaElMenuCompletoDelCliente() {
        val platform = platformMe("tenants.view", "plans.view", "hr.records", "attendance.view", "time_clock.view")
        val withClient = visibleMenu(platform, operatingClient = true).flatMap { s -> s.items.map { it.id } }
        assertTrue(PLATFORM_CLIENTS in withClient && "employees" in withClient && "attendance" in withClient)
        assertEquals(1, withClient.count { it == HOME }, "el inicio no se duplica")
        assertTrue("myWorkday" !in withClient, "la plataforma no checa")
    }

    @Test
    fun laPlataformaNoEscondeSeccionesPorSusPropiosPermisos() {
        val sinPermisos = ids(platformMe())
        assertEquals(listOf(HOME, "notifications", "profile"), sinPermisos)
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
