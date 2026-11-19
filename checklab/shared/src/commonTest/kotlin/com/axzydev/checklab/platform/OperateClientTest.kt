package com.axzydev.checklab.platform

import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.storage.InMemorySecureStore
import com.axzydev.checklab.core.tenancy.TenantContext
import com.axzydev.checklab.core.tenancy.TenantSummary
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun client() = Tenant(
    id = "t-altamira",
    name = "Altamira Logística",
    slug = "altamira",
    status = TENANT_ACTIVE,
    plan = TenantPlan(id = "p500", key = "PLAN_500", name = "500 personas", employeeLimit = 500, clockLimit = 1),
)

class EnterAsTenantTest {
    @Test
    fun primeroQuedaLaAuditoriaYDespuesSeGuardaElCliente() = runTest {
        val mock = MockApi { ok(TENANT_ALTAMIRA) }
        val context = TenantContext(InMemorySecureStore())

        val summary = enterAsTenant(TenantsApi(mock.client), context, client())

        assertEquals(HttpMethod.Post, mock.last.method)
        assertEquals("tenants/t-altamira/impersonate", mock.last.route)
        assertEquals("t-altamira", summary.id)
        assertEquals("Altamira Logística", summary.name)
        assertEquals("altamira", context.selected.value?.slug)
        assertEquals("500 personas", context.selected.value?.planName)
        assertEquals(TENANT_ACTIVE, context.selected.value?.status)
    }

    @Test
    fun laEleccionSobreviveCerrarLaApp() = runTest {
        val mock = MockApi { ok(TENANT_ALTAMIRA) }
        val store = InMemorySecureStore()
        enterAsTenant(TenantsApi(mock.client), TenantContext(store), client())
        assertEquals("t-altamira", TenantContext(store).selected.value?.id)
    }

    @Test
    fun unClienteSuspendidoSeExplicaYNoLlamaAlApi() = runTest {
        val mock = MockApi { ok(TENANT_ALTAMIRA) }
        val context = TenantContext(InMemorySecureStore())

        val e = assertFailsWith<ApiException> {
            enterAsTenant(TenantsApi(mock.client), context, client().copy(status = TENANT_SUSPENDED))
        }

        assertEquals(400, e.status)
        assertEquals("TENANT_SUSPENDED", e.code)
        assertTrue(e.message.contains("suspendido"))
        assertTrue(mock.requests.isEmpty())
        assertNull(context.selected.value)
    }

    @Test
    fun siElApiRechazaLaEntradaNoSeGuardaNada() = runTest {
        val mock = MockApi { fail(400, "INVALID_TENANT_HEADER", "El cliente elegido ya no existe o está suspendido. Elige otro.") }
        val context = TenantContext(InMemorySecureStore())

        val e = assertFailsWith<ApiException> { enterAsTenant(TenantsApi(mock.client), context, client()) }

        assertEquals("INVALID_TENANT_HEADER", e.code)
        assertEquals("El cliente elegido ya no existe o está suspendido. Elige otro.", e.message)
        assertNull(context.selected.value)
    }

    @Test
    fun salirDeOperarBorraLaEleccion() {
        val context = TenantContext(InMemorySecureStore())
        context.select(TenantSummary(id = "t1", slug = "acme", name = "Acme"))
        assertNotNull(context.selected.value)

        context.clear()

        assertNull(context.selected.value)
    }
}
