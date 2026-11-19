package com.axzydev.checklab.settings

import com.axzydev.checklab.approvals.ListState
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.ROLES
import com.axzydev.checklab.testing.bodyJson
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val CATALOG = """[
{"key":"time_clock.view","module":"Nom","name":"Ver checadas","description":null,"scopes":["NONE","OWN","AREA","ALL"],"sensitive":false,"active":true,"sortOrder":1},
{"key":"audit.view","module":"Audit","name":"Ver auditoría","description":null,"scopes":["NONE","ALL"],"sensitive":false,"active":true,"sortOrder":2},
{"key":"roles.manage","module":"Permissions","name":"Administrar roles","description":null,"scopes":["NONE","ALL"],"sensitive":true,"active":true,"sortOrder":3},
{"key":"access.log","module":"Access","name":"Ver bitácora de acceso","description":null,"scopes":["NONE","AREA","ALL"],"sensitive":false,"active":true,"sortOrder":4},
{"key":"hr.records","module":"Hr","name":"Ver expedientes","description":null,"scopes":["NONE","AREA","ALL"],"sensitive":false,"active":true,"sortOrder":5}
]"""

private val ADMIN = """{"roles":["ADMIN","CLIENT_ADMIN"],"catalog":$CATALOG,"matrix":[
{"role":"CLIENT_ADMIN","permission":"time_clock.view","scope":"ALL"},
{"role":"CLIENT_ADMIN","permission":"audit.view","scope":"ALL"},
{"role":"CLIENT_ADMIN","permission":"access.log","scope":"AREA"}]}"""

private fun rolesMock(adminAllowed: Boolean = true): MockApi {
    var roleCalls = 0
    return MockApi { request ->
    when (request.route) {
        "permissions/roles" -> {
            roleCalls++
            ok(ROLES.replace("\"userCount\":1", "\"userCount\":${roleCalls}"))
        }
        "permissions/catalog" -> ok(CATALOG)
        "permissions/admin" -> if (adminAllowed) ok(ADMIN) else fail(403, "INSUFFICIENT_PERMISSIONS", "Permisos insuficientes")
        "permissions/matrix" -> ok("{}")
        else -> ok("{}")
    }
    }
}

class RolesApiTest {
    @Test
    fun elPanelAdminTraeCatalogoYMatriz() = runTest {
        val mock = rolesMock()
        val admin = SettingsApi(mock.client).rolesAdmin()
        assertEquals("permissions/admin", mock.last.route)
        assertEquals(listOf("ADMIN", "CLIENT_ADMIN"), admin.roles)
        assertEquals(5, admin.catalog.size)
        assertEquals(listOf(PermissionScope.NONE, PermissionScope.OWN, PermissionScope.AREA, PermissionScope.ALL), admin.catalog.first().scopes)
        assertEquals(PermissionScope.AREA, admin.matrix.first { it.permission == "access.log" }.scope)
    }

    @Test
    fun guardarLaMatrizMandaSoloLosCambios() = runTest {
        val mock = rolesMock()
        SettingsApi(mock.client).saveMatrix(listOf(MatrixChange("CLIENT_ADMIN", "audit.view", PermissionScope.NONE)))
        assertEquals(HttpMethod.Put, mock.last.method)
        assertEquals("permissions/matrix", mock.last.route)
        val changes = mock.last.bodyJson()["changes"]?.jsonArray
        assertEquals(1, changes?.size)
        assertEquals(JsonPrimitive("CLIENT_ADMIN"), changes!!.first().jsonObject["role"])
        assertEquals(JsonPrimitive("audit.view"), changes.first().jsonObject["permission"])
        assertEquals(JsonPrimitive("NONE"), changes.first().jsonObject["scope"])
    }
}

class RolesRulesTest {
    @Test
    fun laMatrizDePantallasRespetaAnyOfYAllOf() {
        val data = RolesData(
            matrix = mapOf(
                "CLIENT_ADMIN" to mapOf(
                    "time_clock.view" to PermissionScope.ALL,
                    "audit.view" to PermissionScope.ALL,
                    "access.log" to PermissionScope.AREA,
                ),
            ),
        )
        val scopeOf = roleScopes(data, "CLIENT_ADMIN")
        val visible = visibleScreens(scopeOf).map { it.id }
        assertTrue(visible.contains("attendance"))
        assertTrue(visible.contains("audit"))
        assertFalse(visible.contains("roles"))
        assertFalse(visible.contains("employees"))

        val custom = AppMenuScreen("custom", "Custom", anyOf = listOf("hr.records"))
        assertFalse(screenVisible(scopeOf, custom))
        val both = AppMenuScreen("both", "Both", allOf = listOf("time_clock.view", "audit.view"))
        assertTrue(screenVisible(scopeOf, both))
        val missingOne = AppMenuScreen("missingOne", "Missing", allOf = listOf("time_clock.view", "roles.manage"))
        assertFalse(screenVisible(scopeOf, missingOne))
        assertTrue(screenVisible(scopeOf, AppMenuScreen("always", "Siempre")))
    }

    @Test
    fun elAlcanceSugeridoYElCicloSiguenAlCatalogo() {
        val timed = PermissionInfo("time_clock.view", "Nom", "Ver checadas", scopes = listOf(PermissionScope.NONE, PermissionScope.OWN, PermissionScope.AREA, PermissionScope.ALL))
        val audit = PermissionInfo("audit.view", "Audit", "Ver auditoría", scopes = listOf(PermissionScope.NONE, PermissionScope.ALL))
        val accessLog = PermissionInfo("access.log", "Access", "Bitácora", scopes = listOf(PermissionScope.NONE, PermissionScope.AREA, PermissionScope.ALL))
        assertEquals(PermissionScope.AREA, defaultScopeFor(timed))
        assertEquals(PermissionScope.ALL, defaultScopeFor(audit))
        assertEquals(PermissionScope.AREA, defaultScopeFor(accessLog))
        assertEquals(PermissionScope.ALL, defaultScopeFor(null))
        assertEquals(PermissionScope.AREA, nextScope(PermissionScope.NONE, timed))
        assertEquals(PermissionScope.ALL, nextScope(PermissionScope.AREA, timed))
        assertEquals(PermissionScope.NONE, nextScope(PermissionScope.ALL, timed))
    }

    @Test
    fun lasEtiquetasDeAlcanceSonLasDeLaWeb() {
        assertEquals("Sin acceso", scopeLabel(PermissionScope.NONE))
        assertEquals("Propio", scopeLabel(PermissionScope.OWN))
        assertEquals("Su área", scopeLabel(PermissionScope.AREA))
        assertEquals("Todo", scopeLabel(PermissionScope.ALL))
        assertEquals("Administrador del cliente", prettyRoleName("ADMINISTRADOR DEL CLIENTE"))
    }
}

/** Espera a que el estado del ViewModel cumpla [done]; el MockEngine responde en otro hilo. */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitState(
    done: (ListState<T>) -> Boolean,
): ListState<T> = withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(done) } }

private fun <T> ListState<T>.settled() = items !is Slot.Loading && !busy

/** Espera a que una recarga termine (el ViewModel no marca `busy` al recargar). */
private suspend fun <T> com.axzydev.checklab.approvals.ListViewModel<T>.awaitItemsReplaced(previous: Slot<T>) =
    awaitState { it.items !== previous }

@OptIn(ExperimentalCoroutinesApi::class)
class RolesViewModelTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun conSesionDePlataformaLlegaLaMatriz() = runTest {
        val mock = rolesMock()
        val vm = RolesViewModel(SettingsApi(mock.client))
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<RolesData>).value
        assertTrue(data.canAdmin)
        assertEquals(2, data.roles.size)
        assertEquals(PermissionScope.ALL, data.matrix["CLIENT_ADMIN"]?.get("audit.view"))
        assertEquals(PermissionScope.AREA, vm.scopeOf(data, "CLIENT_ADMIN", "access.log"))
        assertEquals(PermissionScope.NONE, vm.scopeOf(data, "CLIENT_ADMIN", "roles.manage"))
    }

    @Test
    fun unClienteSinConsolaDeRolesQuedaEnSoloLectura() = runTest {
        val mock = rolesMock(adminAllowed = false)
        val vm = RolesViewModel(SettingsApi(mock.client))
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<RolesData>).value
        assertFalse(data.canAdmin)
        assertTrue(data.matrix.isEmpty())
        assertEquals(2, data.roles.size)
        assertTrue(data.catalog.isNotEmpty())
    }

    @Test
    fun losCambiosDelBorradorSeGuardanYSeRecargan() = runTest {
        val mock = rolesMock()
        val vm = RolesViewModel(SettingsApi(mock.client))
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<RolesData>).value
        vm.setScope("CLIENT_ADMIN", "audit.view", PermissionScope.NONE)
        assertEquals(listOf(MatrixChange("CLIENT_ADMIN", "audit.view", PermissionScope.NONE)), vm.changes(data))
        val previous = vm.state.value.items
        vm.save(data)
        val saved = vm.awaitState { it.notice != null && it.settled() }
        assertEquals("Permisos actualizados.", saved.notice)
        val put = mock.requests.last { it.method == HttpMethod.Put }
        assertEquals("permissions/matrix", put.route)
        assertEquals(PermissionScope.NONE.name, put.bodyJson()["changes"]!!.jsonArray.first().jsonObject["scope"]!!.toString().trim('"'))
        vm.awaitItemsReplaced(previous)
    }

    @Test
    fun sinCambiosNoSeLlamaAlApi() = runTest {
        val mock = rolesMock()
        val vm = RolesViewModel(SettingsApi(mock.client))
        vm.load()
        val data = (vm.awaitState { it.settled() }.items as Slot.Ready<RolesData>).value
        vm.save(data)
        assertTrue(mock.requests.none { it.method == HttpMethod.Put })
    }
}
