package com.axzydev.checklab.platform

import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.core.network.ApiJson
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sesión de plataforma con los permisos indicados (ADMIN/SUPPORT no tienen empresa). */
private fun platformMe(vararg permissions: String): Me = Me(
    id = "u-admin",
    username = "ana",
    name = "Ana Torres",
    role = "ADMIN",
    roles = listOf("ADMIN"),
    permissions = permissions.associateWith { PermissionScope.ALL },
)

private fun tenant(id: String = "t-altamira", status: String = TENANT_ACTIVE): Tenant =
    ApiJson.decodeFromString<List<Tenant>>(TENANTS).first().copy(id = id, status = status)

class PlatformAccessTest {
    @Test
    fun adminVeYAdministraClientesYPlanes() {
        val access = platformAccess(platformMe("tenants.view", "tenants.manage", "plans.view", "plans.manage"))
        assertEquals(true, access.canViewClients)
        assertEquals(true, access.canManageClients)
        assertEquals(true, access.canViewPlans)
        assertEquals(true, access.canManagePlans)
    }

    @Test
    fun soporteSoloConsulta() {
        val access = platformAccess(platformMe("tenants.view", "plans.view"))
        assertEquals(true, access.canViewClients)
        assertEquals(false, access.canManageClients)
        assertEquals(true, access.canViewPlans)
        assertEquals(false, access.canManagePlans)
    }

    @Test
    fun sinPermisosNoHayConsola() {
        val access = platformAccess(platformMe())
        assertEquals(false, access.canViewClients)
        assertEquals(false, access.canManageClients)
        assertEquals(false, access.canViewPlans)
        assertEquals(false, access.canManagePlans)
    }

    @Test
    fun lasAccionesDeAltaYEstadoExigenTenantsManage() {
        val support = platformAccess(platformMe("tenants.view"))
        val admin = platformAccess(platformMe("tenants.view", "tenants.manage"))
        // Alta, suspender, cambiar plan y canales: mismo permiso que la web.
        assertEquals(false, support.canManageClients)
        assertEquals(true, admin.canManageClients)
    }
}

class PlatformSummaryTest {
    @Test
    fun laPortadaCuentaActivosSuspendidosPersonasEIngreso() {
        val tenants = ApiJson.decodeFromString<List<Tenant>>(TENANTS)
        val summary = platformSummary(tenants)
        assertEquals(2, summary.clients)
        assertEquals(1, summary.active)
        assertEquals(1, summary.suspended)
        assertEquals(143, summary.people)
        assertEquals(500.0, summary.monthlyRevenue)
    }

    @Test
    fun unClienteSinPlanNoSumaIngreso() {
        val summary = platformSummary(listOf(tenant().copy(plan = null, planId = null)))
        assertEquals(0.0, summary.monthlyRevenue)
    }

    @Test
    fun losPesosSeEscribenSinCentavos() {
        assertEquals("$0", money(0.0))
        assertEquals("$500", money(500.0))
        assertEquals("$12,500", money(12500.0))
        assertEquals("$1,234,567", money(1234567.0))
    }
}

class TenantFormRulesTest {
    @Test
    fun elCodigoDeEmpresaSeProponeDesdeElNombre() {
        assertEquals("hotel-playa-azul-sa", slugify("Hotel Playa Azul S.A."))
        assertEquals("maria-jose-perez", slugify("María José Pérez"))
        assertEquals("acme", slugify("  ACME  "))
        assertEquals("", slugify("!!!"))
    }

    @Test
    fun elCodigoRespetaLasReglasDelApi() {
        assertTrue(isValidSlug("acme"))
        assertTrue(isValidSlug("grupo-norte-2"))
        assertEquals(false, isValidSlug("Acme"))
        assertEquals(false, isValidSlug("-acme"))
        assertEquals(false, isValidSlug("acme-"))
        assertEquals(false, isValidSlug("app"))
        assertEquals(false, isValidSlug("api"))
        assertEquals(false, isValidSlug(""))
    }

    @Test
    fun elUsuarioDelAdministradorSaleDelNombre() {
        assertEquals("maria.perez", usernameFrom("María José Pérez"))
        assertEquals("ana", usernameFrom("Ana"))
        assertEquals("", usernameFrom("  "))
        assertEquals(true, isCommonAdminUsername("Admin"))
        assertEquals(false, isCommonAdminUsername("ana.torres"))
    }

    @Test
    fun laContrasenaInicialEsLargaYLegible() {
        val password = generateInitialPassword(Random(7))
        assertEquals(14, password.length)
        assertTrue(password.all { it.isLetterOrDigit() })
        assertTrue(password.none { it in "0O1lI" })
    }

    @Test
    fun unAltaCompletaNoTieneProblema() {
        assertNull(tenantDraftProblem(validDraft()))
    }

    @Test
    fun elAltaValidaLoMismoQueElApi() {
        assertNotNull(tenantDraftProblem(validDraft().copy(name = "A")))
        assertNotNull(tenantDraftProblem(validDraft().copy(slug = "App")))
        assertNotNull(tenantDraftProblem(validDraft().copy(slug = "admin")))
        assertNotNull(tenantDraftProblem(validDraft().copy(employeeLimit = "0")))
        assertNotNull(tenantDraftProblem(validDraft().copy(adminName = "")))
        assertNotNull(tenantDraftProblem(validDraft().copy(adminUsername = "ab")))
        assertNotNull(tenantDraftProblem(validDraft().copy(adminUsername = "admin")))
        assertNotNull(tenantDraftProblem(validDraft().copy(adminEmail = "sin-arroba")))
        assertNotNull(tenantDraftProblem(validDraft().copy(adminPassword = "corta")))
        assertNotNull(tenantDraftProblem(validDraft().copy(punchChannels = emptyList())))
    }

    @Test
    fun elBorradorSeConvierteEnElCuerpoDelAlta() {
        val input = tenantDraftInput(
            validDraft().copy(
                name = "  Hotel Playa Azul  ",
                slug = "playa-azul",
                employeeLimit = "25",
                adminName = " Ana Torres ",
                adminUsername = "Ana.Torres",
                adminEmail = " ",
                adminPassword = "",
            ),
        )
        assertEquals("Hotel Playa Azul", input.name)
        assertEquals("playa-azul", input.slug)
        assertEquals("America/Mexico_City", input.timezone)
        assertEquals(25, input.employeeLimit)
        assertEquals("Ana Torres", input.admin.name)
        assertEquals("ana.torres", input.admin.username)
        assertNull(input.admin.email)
        assertNull(input.admin.password)
        assertEquals(listOf("WEB", "APP"), input.punchChannels)
    }

    private fun validDraft() = TenantDraft(
        name = "Hotel Playa Azul",
        slug = "playa-azul",
        timezone = "America/Mexico_City",
        planId = "p500",
        employeeLimit = "",
        punchChannels = listOf("WEB", "APP"),
        adminName = "Ana Torres",
        adminUsername = "ana.torres",
        adminEmail = "ana@playa-azul.test",
        adminPassword = "ClaveInicial123",
    )
}

class PlanFormRulesTest {
    @Test
    fun unPlanCompletoNoTieneProblema() {
        assertNull(planDraftProblem(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1", monthlyPrice = "750")))
    }

    @Test
    fun elPrecioEsOpcionalPeroLosLimitesNo() {
        assertNull(planDraftProblem(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1")))
        assertNotNull(planDraftProblem(PlanDraft(name = "B", employeeLimit = "100", clockLimit = "1")))
        assertNotNull(planDraftProblem(PlanDraft(name = "Básico", employeeLimit = "0", clockLimit = "1")))
        assertNotNull(planDraftProblem(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "0")))
        assertNotNull(planDraftProblem(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1", monthlyPrice = "-5")))
    }

    @Test
    fun editarConPrecioVacioPideDejarloPorDefinir() {
        val update = planDraftUpdate(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1"))
        assertEquals(true, update.clearMonthlyPrice)
        assertNull(update.monthlyPrice)
        val withPrice = planDraftUpdate(PlanDraft(name = "Básico", employeeLimit = "100", clockLimit = "1", monthlyPrice = "750"))
        assertEquals(false, withPrice.clearMonthlyPrice)
        assertEquals(750.0, withPrice.monthlyPrice)
    }

    @Test
    fun elPlanSeCargaEnElFormularioConSuPrecio() {
        val plan = ApiJson.decodeFromString<List<Plan>>(PLANS).first()
        val draft = plan.toDraft()
        assertEquals("500 personas", draft.name)
        assertEquals("500", draft.employeeLimit)
        assertEquals("1", draft.clockLimit)
        assertEquals("500", draft.monthlyPrice)
        assertEquals("", ApiJson.decodeFromString<List<Plan>>(PLANS)[1].toDraft().monthlyPrice)
    }

    @Test
    fun elAltaDelPlanUsaElBorrador() {
        val input = planDraftCreate(PlanDraft(name = " Básico ", employeeLimit = "100", clockLimit = "1", monthlyPrice = "750"))
        assertEquals("Básico", input.name)
        assertEquals(100, input.employeeLimit)
        assertEquals(1, input.clockLimit)
        assertEquals(750.0, input.monthlyPrice)
    }
}

class TenantChannelsTest {
    @Test
    fun sinConfiguracionSeComportaComoWebYApp() {
        assertEquals(listOf("WEB", "APP"), tenantChannels(tenant().copy(punchChannels = emptyList())))
        assertEquals(listOf("CLOCK"), tenantChannels(tenant().copy(punchChannels = listOf("CLOCK"))))
        // Un canal que la app no conoce no se muestra ni se puede guardar.
        assertEquals(listOf("WEB"), tenantChannels(tenant().copy(punchChannels = listOf("WEB", "KIOSK"))))
    }

    @Test
    fun alternarCanalesNuncaDejaLaListaVacia() {
        assertEquals(listOf("WEB", "APP", "CLOCK"), channelNext(listOf("WEB", "APP"), "CLOCK"))
        assertEquals(listOf("WEB"), channelNext(listOf("WEB", "APP"), "APP"))
        assertEquals(emptyList(), channelNext(listOf("WEB"), "WEB"))
    }

    @Test
    fun cadaCanalTieneNombreYAyudaEnEspanol() {
        PUNCH_CHANNELS.forEach { channel ->
            assertTrue(channelLabel(channel).isNotBlank())
            assertTrue(channelHint(channel).isNotBlank())
        }
        assertEquals("Reloj", channelLabel("CLOCK"))
    }
}

class TenantUsageRulesTest {
    @Test
    fun elUsoContraElLimiteSeLeeSinAmbiguedad() {
        assertEquals("143 / 500", usageText(143, 500))
        assertEquals("0 / sin límite", usageText(0, null))
        assertEquals(false, overLimit(143, 500))
        assertEquals(true, overLimit(501, 500))
        assertEquals(false, overLimit(999, null))
    }

    @Test
    fun losEstadosDePagoSeTraducen() {
        assertEquals("Pagado", paymentStatusLabel(PAYMENT_PAID))
        assertEquals("Pendiente", paymentStatusLabel(PAYMENT_PENDING))
        assertEquals("Vencido", paymentStatusLabel(PAYMENT_OVERDUE))
        assertEquals("Cancelado", paymentStatusLabel(PAYMENT_CANCELLED))
        assertEquals("Pendiente", paymentStatusLabel("OTRO"))
    }

    @Test
    fun unClienteSuspendidoNoSeOpera() {
        assertNull(tenantOperableProblem(tenant()))
        assertEquals(true, tenantOperableProblem(tenant(status = TENANT_SUSPENDED))?.contains("suspendido") == true)
    }
}

class TenantModulesRulesTest {
    @Test
    fun elCatalogoEspejaElDeLaWeb() {
        assertEquals(
            listOf("employees", "attendance", "schedules", "payroll", "leave", "agreements", "telework", "settings", "roles", "notifications"),
            TENANT_MODULES.map { it.id },
        )
        assertEquals(listOf("Operación", "Nómina y cumplimiento", "Administración"), TENANT_MODULE_GROUPS)
        assertEquals(TENANT_MODULE_GROUPS.toSet(), TENANT_MODULES.map { it.group }.toSet())
        TENANT_MODULES.forEach { module ->
            assertTrue(module.label.isNotBlank())
            assertTrue(module.description.isNotBlank())
        }
    }

    @Test
    fun apagarUnModuloLoSumaYEncenderloLoQuita() {
        assertEquals(listOf("telework", "payroll"), moduleNext(listOf("telework"), "payroll"))
        assertEquals(listOf("telework"), moduleNext(listOf("telework", "payroll"), "payroll"))
        assertTrue(moduleNext(emptyList(), "telework").contains("telework"))
        assertTrue(isModuleDisabled(listOf("telework"), "telework"))
        assertFalse(isModuleDisabled(emptyList(), "telework"))
        assertEquals(9, activeModuleCount(listOf("telework")))
        assertEquals(TENANT_MODULES.size, activeModuleCount(emptyList()))
    }
}

class ClientDataRulesTest {
    private val base = tenant().copy(emailFrom = "rh@altamira.test", brandColor = "#1D2636")

    @Test
    fun elBorradorSeCargaConLosDatosActuales() {
        val draft = base.toDataDraft()
        assertEquals("Altamira Logística", draft.name)
        assertEquals("altamira", draft.slug)
        assertEquals("America/Mexico_City", draft.timezone)
        assertEquals("rh@altamira.test", draft.emailFrom)
        assertEquals("#1D2636", draft.brandColor)
        assertFalse(clientDataChanged(draft, base))
        assertTrue(clientDataBody(draft, base).isEmpty())
    }

    @Test
    fun elCorreoDelRemitenteSeValidaComoElApi() {
        assertTrue(isValidEmailFrom("rh@altamira.test"))
        assertTrue(isValidEmailFrom("  pagos@altamira.test  "))
        assertFalse(isValidEmailFrom("rh@altamira"))
        assertFalse(isValidEmailFrom("@altamira.test"))
        assertFalse(isValidEmailFrom(""))
    }

    @Test
    fun elColorDeMarcaVaComoHexDeSeis() {
        assertTrue(isValidBrandColor("#1D2636"))
        assertTrue(isValidBrandColor(" #0e9f6e "))
        assertFalse(isValidBrandColor("1D2636"))
        assertFalse(isValidBrandColor("#12345"))
        assertFalse(isValidBrandColor("#GGGGGG"))
    }

    @Test
    fun validaNombreCodigoCorreoYColor() {
        assertNull(clientDataProblem(base.toDataDraft()))
        assertNotNull(clientDataProblem(base.toDataDraft().copy(name = "A")))
        assertNotNull(clientDataProblem(base.toDataDraft().copy(slug = "admin")))
        assertNotNull(clientDataProblem(base.toDataDraft().copy(slug = "Con Mayúsculas")))
        assertNotNull(clientDataProblem(base.toDataDraft().copy(emailFrom = "sin arroba")))
        assertNotNull(clientDataProblem(base.toDataDraft().copy(brandColor = "#12345")))
        assertNull(clientDataProblem(base.toDataDraft().copy(emailFrom = "", brandColor = "")))
    }

    @Test
    fun elCuerpoLlevaSoloCambiosYElBrandingVacioVaNull() {
        val body = clientDataBody(
            base.toDataDraft().copy(name = "Altamira Logística Norte", slug = "altamira-norte", emailFrom = "", brandColor = ""),
            base,
        )
        assertEquals(setOf("name", "slug", "emailFrom", "brandColor"), body.keys)
        assertEquals(JsonPrimitive("Altamira Logística Norte"), body["name"])
        assertEquals(JsonPrimitive("altamira-norte"), body["slug"])
        assertEquals(JsonNull, body["emailFrom"])
        assertEquals(JsonNull, body["brandColor"])

        val color = clientDataBody(base.toDataDraft().copy(brandColor = "#0E9F6E"), base)
        assertEquals(setOf("brandColor"), color.keys)
        assertEquals(JsonPrimitive("#0E9F6E"), color["brandColor"])
    }

    @Test
    fun elMismoColorEnOtraCajaNoCuentaComoCambio() {
        assertFalse(clientDataChanged(base.toDataDraft().copy(brandColor = "#1d2636"), base))
    }
}

class PaymentRulesTest {
    private fun payment(
        status: String = PAYMENT_PENDING,
        dueDate: String = "2026-10-15T00:00:00.000Z",
        amount: Double = 500.0,
    ) = TenantPayment(
        id = "p1",
        tenantId = "t-altamira",
        concept = "Suscripción mensual",
        period = "2026-10",
        amount = amount,
        dueDate = dueDate,
        status = status,
    )

    @Test
    fun elAltaProponeElPeriodoYElVencimientoDeHoy() {
        val draft = paymentDraft("2026-11-19")
        assertEquals("2026-11", draft.period)
        assertEquals("2026-11-19", draft.dueDate)
        assertEquals("Suscripción mensual", draft.concept)
        assertEquals("2026-11", currentPeriod("2026-11-19"))
    }

    @Test
    fun elAltaValidaComoElApi() {
        assertNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(amount = "500")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(concept = "ab")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(period = "noviembre")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(amount = "0")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(amount = "-5")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(dueDate = "19/11/2026")))
        assertNotNull(paymentDraftProblem(paymentDraft("2026-11-19").copy(notes = "x".repeat(501))))
    }

    @Test
    fun elCuerpoDelAltaRecortaYConvierteElMonto() {
        val input = paymentDraftInput(
            PaymentDraft(
                concept = "  Suscripción mensual ",
                period = "2026-11",
                amount = "500.50",
                dueDate = "2026-11-15",
                notes = "  Factura A-12  ",
            ),
        )
        assertEquals("Suscripción mensual", input.concept)
        assertEquals("2026-11", input.period)
        assertEquals(500.5, input.amount)
        assertEquals("2026-11-15", input.dueDate)
        assertEquals("Factura A-12", input.notes)

        val sinNotas = paymentDraftInput(PaymentDraft(concept = "Suscripción mensual", period = "2026-11", amount = "500", dueDate = "2026-11-15", notes = "  "))
        assertNull(sinNotas.notes)
    }

    @Test
    fun lasNotasDelCargoNoPasanDe500() {
        assertNull(paymentNotesProblem(""))
        assertNull(paymentNotesProblem("x".repeat(500)))
        assertNotNull(paymentNotesProblem("x".repeat(501)))
    }

    @Test
    fun unCargoPendienteConVencimientoPasadoSeMuestraVencido() {
        assertTrue(paymentOverdue(payment(dueDate = "2026-10-15T00:00:00.000Z"), "2026-11-19"))
        assertFalse(paymentOverdue(payment(dueDate = "2026-11-19T00:00:00.000Z"), "2026-11-19"))
        assertFalse(paymentOverdue(payment(dueDate = "2026-12-01T00:00:00.000Z"), "2026-11-19"))
        assertTrue(paymentOverdue(payment(status = PAYMENT_OVERDUE, dueDate = "2026-12-01T00:00:00.000Z"), "2026-11-19"))
        assertFalse(paymentOverdue(payment(status = PAYMENT_PAID, dueDate = "2026-01-01T00:00:00.000Z"), "2026-11-19"))
        assertFalse(paymentOverdue(payment(status = PAYMENT_CANCELLED, dueDate = "2026-01-01T00:00:00.000Z"), "2026-11-19"))
        assertEquals(PAYMENT_OVERDUE, paymentDisplayStatus(payment(dueDate = "2026-10-15T00:00:00.000Z"), "2026-11-19"))
        assertEquals(PAYMENT_PENDING, paymentDisplayStatus(payment(dueDate = "2026-12-15T00:00:00.000Z"), "2026-11-19"))
        assertEquals(PAYMENT_PAID, paymentDisplayStatus(payment(status = PAYMENT_PAID), "2026-11-19"))
    }

    @Test
    fun elResumenSumaLosVencidos() {
        val payments = TenantPayments(
            rows = listOf(
                payment(dueDate = "2026-10-15T00:00:00.000Z", amount = 500.0),
                payment(dueDate = "2026-11-15T00:00:00.000Z", amount = 300.0),
                payment(status = PAYMENT_PAID, dueDate = "2026-09-01T00:00:00.000Z", amount = 1000.0),
                payment(status = PAYMENT_OVERDUE, dueDate = "2026-12-01T00:00:00.000Z", amount = 200.0),
            ),
            summary = TenantPaymentSummary(paid = 1000.0, pending = 1000.0),
        )
        assertEquals(1000.0, overdueTotal(payments, "2026-11-19"))
        assertEquals(0.0, overdueTotal(TenantPayments(), "2026-11-19"))
    }
}
