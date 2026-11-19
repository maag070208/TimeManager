package com.axzydev.checklab.platform

import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.tenancy.TenantContext
import com.axzydev.checklab.core.tenancy.TenantSummary
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToLong
import kotlin.random.Random

const val TENANT_ACTIVE = "ACTIVE"
const val TENANT_SUSPENDED = "SUSPENDED"

const val PAYMENT_PENDING = "PENDING"
const val PAYMENT_PAID = "PAID"
const val PAYMENT_OVERDUE = "OVERDUE"
const val PAYMENT_CANCELLED = "CANCELLED"

/** Canales de checada, en el orden en que los muestra la consola (igual que la web). */
val PUNCH_CHANNELS = listOf("WEB", "APP", "CLOCK")

/** Un cliente sin configuración explícita se comporta como web+app (`/auth/me`). */
val DEFAULT_PUNCH_CHANNELS = listOf("WEB", "APP")

/** Zonas horarias de México (el API acepta cualquier IANA). */
val MX_TIMEZONES = listOf(
    "America/Mexico_City",
    "America/Monterrey",
    "America/Cancun",
    "America/Chihuahua",
    "America/Hermosillo",
    "America/Mazatlan",
    "America/Tijuana",
)

private val SLUG_PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$")
private val EMAIL_PATTERN = Regex("^\\S+@\\S+\\.\\S+$")

/** Subdominios de plataforma e infraestructura que no pueden ser de un cliente. */
val RESERVED_SLUGS = setOf("app", "admin", "api", "www", "static", "cdn", "mail")

/** Usuarios que no puede llevar el administrador de un cliente (espejo de `COMMON_ADMIN_USERNAMES`). */
private val COMMON_ADMIN_USERNAMES = setOf(
    "admin", "administrador", "administrator", "root", "superadmin", "sysadmin",
    "user", "usuario", "test", "prueba", "soporte", "support", "demo",
)

/** Vocal o letra sin acento (las direcciones y usuarios no llevan acentos). */
private fun fold(char: Char): Char? = when (char) {
    in 'a'..'z', in '0'..'9' -> char
    'á', 'à', 'ä', 'â' -> 'a'
    'é', 'è', 'ë', 'ê' -> 'e'
    'í', 'ì', 'ï', 'î' -> 'i'
    'ó', 'ò', 'ö', 'ô' -> 'o'
    'ú', 'ù', 'ü', 'û' -> 'u'
    'ñ' -> 'n'
    else -> null
}

/** "Hotel Playa Azul S.A." → "hotel-playa-azul-sa". */
fun slugify(name: String): String =
    name
        .lowercase()
        .map { char -> if (char.isWhitespace() || char == '-') '-' else fold(char) }
        .filterNotNull()
        .joinToString("")
        .replace(Regex("-+"), "-")
        .trim('-')
        .take(40)
        .trimEnd('-')

fun isValidSlug(slug: String): Boolean = SLUG_PATTERN.matches(slug) && slug !in RESERVED_SLUGS

/** "María José Pérez" → "maria.perez": nombre y último apellido, sin acentos. */
fun usernameFrom(name: String): String {
    val words = name
        .lowercase()
        .map { char -> if (char.isWhitespace()) ' ' else fold(char) }
        .filterNotNull()
        .joinToString("")
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words.first()
        else -> "${words.first()}.${words.last()}"
    }
}

fun isCommonAdminUsername(username: String): Boolean = username.trim().lowercase() in COMMON_ADMIN_USERNAMES

/** Contraseña inicial legible, sin caracteres ambiguos (misma regla que la web). */
fun generateInitialPassword(random: Random = Random.Default): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
    return buildString { repeat(14) { append(alphabet[random.nextInt(alphabet.length)]) } }
}

/** Lo que el permiso deja hacer en la consola; la autorización real la decide el API. */
data class PlatformAccess(
    val canViewClients: Boolean,
    val canManageClients: Boolean,
    val canViewPlans: Boolean,
    val canManagePlans: Boolean,
) {
    companion object {
        fun of(me: Me): PlatformAccess = PlatformAccess(
            canViewClients = me.can("tenants.view"),
            canManageClients = me.can("tenants.manage"),
            canViewPlans = me.can("plans.view"),
            canManagePlans = me.can("plans.manage"),
        )
    }
}

fun platformAccess(me: Me): PlatformAccess = PlatformAccess.of(me)

/** Lectura de la plataforma para la portada: clientes, personas y estimado de ingreso. */
data class PlatformSummary(
    val clients: Int,
    val active: Int,
    val suspended: Int,
    val people: Int,
    val monthlyRevenue: Double,
)

fun platformSummary(tenants: List<Tenant>): PlatformSummary {
    val active = tenants.filter { it.status == TENANT_ACTIVE }
    return PlatformSummary(
        clients = tenants.size,
        active = active.size,
        suspended = tenants.size - active.size,
        people = active.sumOf { it.usage.activeUsers },
        monthlyRevenue = active.sumOf { it.plan?.monthlyPrice?.toDoubleOrNull() ?: 0.0 },
    )
}

/** Precio de lista como número; `null` cuando el plan no tiene precio definido. */
fun planPrice(monthlyPrice: String?): Double? = monthlyPrice?.toDoubleOrNull()

/** `$12,500`: pesos sin centavos, como los KPIs de la consola web. */
fun money(value: Double): String {
    val rounded = value.roundToLong()
    val grouped = rounded.toString().trimStart('-').reversed().chunked(3).joinToString(",").reversed()
    return if (rounded < 0) "-$" + grouped else "$" + grouped
}

/** Canales contratados; sin configuración se comportan como WEB+APP. */
fun tenantChannels(tenant: Tenant): List<String> =
    (tenant.punchChannels.ifEmpty { DEFAULT_PUNCH_CHANNELS }).filter { it in PUNCH_CHANNELS }

fun channelLabel(channel: String): String = when (channel) {
    "WEB" -> "Web"
    "APP" -> "App CheckLab"
    "CLOCK" -> "Reloj"
    else -> channel
}

fun channelHint(channel: String): String = when (channel) {
    "WEB" -> "Checada desde el navegador del cliente."
    "APP" -> "Checada desde la app CheckLab en el teléfono."
    "CLOCK" -> "Checador físico instalado en sus instalaciones."
    else -> ""
}

fun channelNext(current: List<String>, channel: String): List<String> =
    if (channel in current) current.filter { it != channel } else current + channel

/** Uso contra límite: `12 / 500` o `12 / sin límite`, y si ya se rebasó. */
fun usageText(usage: Int, limit: Int?): String = "$usage / ${limit ?: "sin límite"}"

fun paymentStatusLabel(status: String): String = when (status) {
    PAYMENT_PAID -> "Pagado"
    PAYMENT_OVERDUE -> "Vencido"
    PAYMENT_CANCELLED -> "Cancelado"
    else -> "Pendiente"
}

fun overLimit(usage: Int, limit: Int?): Boolean = limit != null && usage > limit

/** Un cliente suspendido no se opera: el API rechaza el header y aquí se explica antes. */
fun tenantOperableProblem(tenant: Tenant): String? =
    if (tenant.status == TENANT_ACTIVE) null
    else "No puedes operar un cliente suspendido. Reactívalo en Clientes y vuelve a intentarlo."

/**
 * Entra como el cliente: primero deja el evento de auditoría (`impersonate`) y
 * solo entonces guarda la elección en [TenantContext], que viaja como `X-Tenant-Id`.
 */
suspend fun enterAsTenant(api: TenantsApi, context: TenantContext, tenant: Tenant): TenantSummary {
    tenantOperableProblem(tenant)?.let { throw ApiException(400, "TENANT_SUSPENDED", it) }
    val fresh = api.impersonate(tenant.id)
    val summary = TenantSummary(
        id = fresh.id,
        slug = fresh.slug,
        name = fresh.name,
        status = fresh.status,
        planName = fresh.plan?.name,
    )
    context.select(summary)
    return summary
}

/** Alta de cliente en curso; los campos van como texto porque así se capturan en pantalla. */
data class TenantDraft(
    val name: String = "",
    val slug: String = "",
    val timezone: String = MX_TIMEZONES.first(),
    val planId: String? = null,
    val employeeLimit: String = "",
    val punchChannels: List<String> = DEFAULT_PUNCH_CHANNELS,
    val adminName: String = "",
    val adminUsername: String = "",
    val adminEmail: String = "",
    val adminPassword: String = "",
)

/** Primer problema del alta con las reglas del API; `null` cuando ya se puede enviar. */
fun tenantDraftProblem(draft: TenantDraft): String? = when {
    draft.name.trim().length !in 2..120 -> "Escribe el nombre del cliente (entre 2 y 120 caracteres)."
    !isValidSlug(draft.slug.trim()) -> "El código de empresa usa minúsculas, números y guiones; no puede ser una palabra reservada."
    draft.employeeLimit.isNotBlank() && (draft.employeeLimit.toIntOrNull() ?: 0) < 1 ->
        "El límite de personas debe ser un número mayor que cero."
    draft.adminName.trim().length !in 2..120 -> "Escribe el nombre del administrador del cliente."
    draft.adminUsername.trim().length !in 3..60 -> "El usuario del administrador necesita entre 3 y 60 caracteres."
    isCommonAdminUsername(draft.adminUsername) -> "Ese usuario es demasiado común; elige otro."
    draft.adminEmail.isNotBlank() && !EMAIL_PATTERN.matches(draft.adminEmail.trim()) -> "Revisa el correo del administrador."
    draft.adminPassword.isNotBlank() && draft.adminPassword.length !in 12..128 ->
        "La contraseña inicial necesita entre 12 y 128 caracteres."
    draft.punchChannels.isEmpty() -> "Elige al menos un canal de checada."
    else -> null
}

fun tenantDraftInput(draft: TenantDraft): TenantCreateInput = TenantCreateInput(
    name = draft.name.trim(),
    slug = draft.slug.trim(),
    timezone = draft.timezone,
    planId = draft.planId,
    employeeLimit = draft.employeeLimit.toIntOrNull(),
    punchChannels = draft.punchChannels.ifEmpty { DEFAULT_PUNCH_CHANNELS },
    admin = TenantAdminInput(
        name = draft.adminName.trim(),
        username = draft.adminUsername.trim().lowercase(),
        email = draft.adminEmail.trim().ifBlank { null },
        password = draft.adminPassword.ifBlank { null },
    ),
)

/** Alta/edición de un plan en curso (campos como texto). */
data class PlanDraft(
    val name: String = "",
    val employeeLimit: String = "",
    val clockLimit: String = "",
    val monthlyPrice: String = "",
)

fun planDraftProblem(draft: PlanDraft): String? = when {
    draft.name.trim().length !in 2..80 -> "Escribe el nombre del plan (entre 2 y 80 caracteres)."
    (draft.employeeLimit.toIntOrNull() ?: 0) < 1 -> "El límite de personas debe ser un número mayor que cero."
    (draft.clockLimit.toIntOrNull() ?: 0) < 1 -> "El límite de relojes debe ser un número mayor que cero."
    draft.monthlyPrice.isNotBlank() && ((draft.monthlyPrice.toDoubleOrNull() ?: -1.0) < 0.0) ->
        "El precio mensual no puede ser negativo."
    else -> null
}

fun planDraftCreate(draft: PlanDraft): PlanCreateInput = PlanCreateInput(
    name = draft.name.trim(),
    employeeLimit = draft.employeeLimit.toIntOrNull() ?: 0,
    clockLimit = draft.clockLimit.toIntOrNull() ?: 0,
    monthlyPrice = draft.monthlyPrice.toDoubleOrNull(),
)

fun planDraftUpdate(draft: PlanDraft): PlanUpdateInput = PlanUpdateInput(
    name = draft.name.trim(),
    employeeLimit = draft.employeeLimit.toIntOrNull(),
    clockLimit = draft.clockLimit.toIntOrNull(),
    monthlyPrice = draft.monthlyPrice.toDoubleOrNull(),
    clearMonthlyPrice = draft.monthlyPrice.isBlank(),
)

/** Un plan del catálogo cargado en un borrador de edición. */
fun Plan.toDraft(): PlanDraft = PlanDraft(
    name = name,
    employeeLimit = employeeLimit.toString(),
    clockLimit = clockLimit.toString(),
    monthlyPrice = planPrice(monthlyPrice)?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty(),
)

// ── Módulos por cliente (plataforma los enciende y apaga) ─────────────────

/** Un módulo que la plataforma puede apagar por cliente (`web/src/shared/lib/tenant-modules.ts`). */
data class TenantModule(val id: String, val label: String, val description: String, val group: String)

val TENANT_MODULE_GROUPS = listOf("Operación", "Nómina y cumplimiento", "Administración")

val TENANT_MODULES = listOf(
    TenantModule("employees", "Personal y expedientes", "Personal, departamentos, subáreas, expedientes y reportes.", "Operación"),
    TenantModule("attendance", "Asistencia y relojes", "Checadas, reportes, roster, relojes y vinculación.", "Operación"),
    TenantModule("schedules", "Horarios y tiempo extra", "Horarios, asignación, tiempo extra e historial de pre-nómina.", "Operación"),
    TenantModule("payroll", "Nómina", "Configuración de nómina, perfiles y cálculo.", "Nómina y cumplimiento"),
    TenantModule("leave", "Vacaciones y permisos", "Solicitudes, aprobación y tipos de permiso.", "Operación"),
    TenantModule("agreements", "Acuerdos con el personal", "Jornada acordada (art. 58) y forma de registro.", "Nómina y cumplimiento"),
    TenantModule("telework", "Teletrabajo NOM-037", "Política, teletrabajadores, checklists y desconexión.", "Operación"),
    TenantModule("settings", "Configuración del cliente", "Semana, tolerancias, límites y checada web.", "Administración"),
    TenantModule("roles", "Roles y permisos", "Roles, matriz de permisos y políticas.", "Administración"),
    TenantModule("notifications", "Notificaciones", "Centro de avisos y alertas.", "Administración"),
)

fun isModuleDisabled(disabled: List<String>, moduleId: String): Boolean = moduleId in disabled

/** Alterna un módulo; conserva los ids que la app no conoce para no borrarlos al guardar. */
fun moduleNext(disabled: List<String>, moduleId: String): List<String> =
    if (moduleId in disabled) disabled.filter { it != moduleId } else disabled + moduleId

fun activeModuleCount(disabled: List<String>): Int = TENANT_MODULES.count { it.id !in disabled }

// ── Datos y marca del cliente ─────────────────────────────────────────────

private val BRAND_COLOR_PATTERN = Regex("^#[0-9a-fA-F]{6}$")

/** Mismo formato que `BrandColorSchema` del API (`#RRGGBB`). */
fun isValidBrandColor(value: String): Boolean = BRAND_COLOR_PATTERN.matches(value.trim())

/** Mismo formato que `EmailFromSchema` del API. */
fun isValidEmailFrom(value: String): Boolean {
    val email = value.trim()
    return email.length in 3..320 && EMAIL_PATTERN.matches(email)
}

/** Datos y marca del cliente en edición; correo y color vacíos = quitarlos. */
data class ClientDataDraft(
    val name: String = "",
    val slug: String = "",
    val timezone: String = MX_TIMEZONES.first(),
    val emailFrom: String = "",
    val brandColor: String = "",
)

fun Tenant.toDataDraft(): ClientDataDraft = ClientDataDraft(
    name = name,
    slug = slug,
    timezone = timezone.ifBlank { MX_TIMEZONES.first() },
    emailFrom = emailFrom.orEmpty(),
    brandColor = brandColor.orEmpty(),
)

/** Primer problema de los datos del cliente con las reglas del API; `null` cuando se puede enviar. */
fun clientDataProblem(draft: ClientDataDraft): String? = when {
    draft.name.trim().length !in 2..120 -> "Escribe el nombre del cliente (entre 2 y 120 caracteres)."
    !isValidSlug(draft.slug.trim()) -> "El código de empresa usa minúsculas, números y guiones; no puede ser una palabra reservada."
    draft.emailFrom.isNotBlank() && !isValidEmailFrom(draft.emailFrom) -> "Revisa el correo del remitente propio."
    draft.brandColor.isNotBlank() && !isValidBrandColor(draft.brandColor) -> "El color de marca va como #RRGGBB (por ejemplo #1D2636)."
    else -> null
}

/** Cuerpo del PATCH de datos: solo lo que cambió; correo o color vacíos se mandan `null` (quita el branding). */
internal fun clientDataBody(draft: ClientDataDraft, tenant: Tenant): JsonObject = buildJsonObject {
    val name = draft.name.trim()
    if (name != tenant.name) put("name", name)
    val slug = draft.slug.trim()
    if (slug != tenant.slug) put("slug", slug)
    if (draft.timezone != tenant.timezone) put("timezone", draft.timezone)
    val email = draft.emailFrom.trim()
    if (email != tenant.emailFrom.orEmpty()) {
        if (email.isEmpty()) put("emailFrom", JsonNull) else put("emailFrom", email)
    }
    val color = draft.brandColor.trim()
    if (!color.equals(tenant.brandColor.orEmpty(), ignoreCase = true)) {
        if (color.isEmpty()) put("brandColor", JsonNull) else put("brandColor", color)
    }
}

/** `true` si el borrador cambia algún dato del cliente. */
fun clientDataChanged(draft: ClientDataDraft, tenant: Tenant): Boolean = clientDataBody(draft, tenant).isNotEmpty()

// ── Cargos y pagos del cliente ────────────────────────────────────────────

private val PERIOD_PATTERN = Regex("^\\d{4}-\\d{2}$")
private val PAYMENT_DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")

/** Alta de cargo en curso; los campos van como texto porque así se capturan. */
data class PaymentDraft(
    val concept: String = "Suscripción mensual",
    val period: String = "",
    val amount: String = "",
    val dueDate: String = "",
    val notes: String = "",
)

/** Borrador con el periodo y el vencimiento de hoy ya propuestos. */
fun paymentDraft(today: String): PaymentDraft = PaymentDraft(period = currentPeriod(today), dueDate = today)

/** `AAAA-MM` de la fecha de hoy en la zona del cliente. */
fun currentPeriod(today: String): String = today.take(7)

fun paymentDraftProblem(draft: PaymentDraft): String? = when {
    draft.concept.trim().length !in 3..120 -> "Escribe el concepto del cargo (entre 3 y 120 caracteres)."
    !PERIOD_PATTERN.matches(draft.period.trim()) -> "El periodo va como AAAA-MM (por ejemplo 2026-11)."
    (draft.amount.replace(',', '.').toDoubleOrNull() ?: 0.0) <= 0.0 -> "El monto debe ser mayor que cero."
    !PAYMENT_DATE_PATTERN.matches(draft.dueDate.trim()) -> "Elige la fecha de vencimiento."
    draft.notes.trim().length > 500 -> "Las notas no pueden pasar de 500 caracteres."
    else -> null
}

fun paymentDraftInput(draft: PaymentDraft): TenantPaymentInput = TenantPaymentInput(
    concept = draft.concept.trim(),
    period = draft.period.trim(),
    amount = draft.amount.replace(',', '.').toDoubleOrNull() ?: 0.0,
    dueDate = draft.dueDate.trim(),
    notes = draft.notes.trim().ifBlank { null },
)

fun paymentNotesProblem(notes: String): String? =
    if (notes.trim().length > 500) "Las notas no pueden pasar de 500 caracteres." else null

/** Un cargo sin pagar cuya fecha de vencimiento ya pasó (o que el API marcó vencido). */
fun paymentOverdue(payment: TenantPayment, today: String): Boolean =
    payment.status != PAYMENT_PAID && payment.status != PAYMENT_CANCELLED &&
        (payment.status == PAYMENT_OVERDUE || payment.dueDate.take(10) < today)

/** Estado a mostrar en el kardex: pendiente vencido se enseña como vencido. */
fun paymentDisplayStatus(payment: TenantPayment, today: String): String =
    if (paymentOverdue(payment, today)) PAYMENT_OVERDUE else payment.status

fun overdueTotal(payments: TenantPayments, today: String): Double =
    payments.rows.filter { paymentOverdue(it, today) }.sumOf { it.amount }
