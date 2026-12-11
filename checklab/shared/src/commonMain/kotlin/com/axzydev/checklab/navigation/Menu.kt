package com.axzydev.checklab.navigation

import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.design.Lucide
import com.axzydev.checklab.design.LucideIcon

/**
 * Una entrada del drawer. `anyOf` vacío = visible para cualquier sesión.
 */
data class MenuItem(
    val id: String,
    val label: String,
    val icon: LucideIcon,
    val anyOf: List<String> = emptyList(),
) {
    fun visibleFor(me: Me): Boolean = anyOf.isEmpty() || anyOf.any(me::can)
}

data class MenuSection(val title: String?, val items: List<MenuItem>)

const val HOME = "start"
const val MY_WORKDAY = "myWorkday"

/** Consola de plataforma: solo existe en la app interna del equipo CheckLab. */
const val PLATFORM_CLIENTS = "clients"
const val PLATFORM_PLANS = "plans"
const val PLATFORM_OPERATE = "operate"

/**
 * Menú del cliente: espejo de `APP_SCREENS` (`web/src/entities/permission/model/screens.ts`):
 * mismas secciones, etiquetas y permisos. La autorización real la decide el API.
 */
val MENU: List<MenuSection> = listOf(
    MenuSection(
        null,
        listOf(
            MenuItem(HOME, "Inicio", Lucide.House),
            MenuItem(MY_WORKDAY, "Mi jornada", Lucide.CalendarCheck),
            MenuItem("notifications", "Notificaciones", Lucide.Bell),
            MenuItem("profile", "Mi perfil", Lucide.User),
        ),
    ),
    MenuSection(
        "Recursos Humanos",
        listOf(
            MenuItem("employees", "Personal", Lucide.Users, listOf("hr.records", "users.view")),
            MenuItem("employeeRecords", "Expedientes", Lucide.FolderOpen, listOf("hr.records")),
            MenuItem("hrReports", "Actas administrativas", Lucide.MessageSquareWarning, listOf("hr.records")),
            MenuItem("departments", "Departamentos", Lucide.Building, listOf("departments.manage")),
            MenuItem("attendance", "Asistencias", Lucide.Clock, listOf("time_clock.view")),
            MenuItem("leave", "Vacaciones y permisos", Lucide.Plane, listOf("time_clock.write")),
            MenuItem("workdayAgreements", "Convenios y acuerdos", Lucide.Handshake, listOf("time_clock.write")),
            MenuItem("telework", "Teletrabajo (NOM-037)", Lucide.Laptop, listOf("time_clock.view")),
        ),
    ),
    MenuSection(
        "Horarios y nómina",
        listOf(
            MenuItem("schedules", "Horarios", Lucide.CalendarDays, listOf("schedules.view")),
            MenuItem("schedulesAssign", "Asignar horarios", Lucide.ArrowLeftRight, listOf("schedules.view")),
            MenuItem("overtime", "Tiempo extra", Lucide.Timer, listOf("overtime.view")),
            MenuItem("payroll", "Pre Nómina", Lucide.Wallet, listOf("payroll.view")),
            MenuItem("payrollSettings", "Puestos de nómina", Lucide.Briefcase, listOf("payroll.close")),
        ),
    ),
    MenuSection(
        "Configuración",
        listOf(
            MenuItem("clockDashboard", "Relojes", Lucide.ScanFace, listOf("time_clocks.manage", "time_clock.write")),
            MenuItem("generalSettings", "Configuración del sistema", Lucide.Settings, listOf("time_clock.write")),
            MenuItem("catalogs", "Catálogos", Lucide.FolderOpen, listOf("time_clock.write", "hr.records")),
            MenuItem("roles", "Roles y permisos", Lucide.ShieldCheck, listOf("roles.manage")),
            MenuItem("audit", "Auditoría", Lucide.ScrollText, listOf("audit.view")),
        ),
    ),
)

/**
 * Menú de la app interna: consola de clientes y planes, más la cuenta. Cuando el
 * equipo opera un cliente, además aparece el menú completo del cliente.
 */
val PLATFORM_MENU: List<MenuSection> = listOf(
    MenuSection(
        null,
        listOf(
            MenuItem(HOME, "Inicio", Lucide.House),
            MenuItem(PLATFORM_CLIENTS, "Clientes", Lucide.Building, listOf("tenants.view")),
            MenuItem(PLATFORM_PLANS, "Planes", Lucide.Wallet, listOf("plans.view")),
            MenuItem(PLATFORM_OPERATE, "Operar cliente", Lucide.ArrowLeftRight, listOf("tenants.view")),
            MenuItem("notifications", "Notificaciones", Lucide.Bell),
            MenuItem("profile", "Mi perfil", Lucide.User),
        ),
    ),
)

private fun visibleSections(menu: List<MenuSection>, me: Me): List<MenuSection> =
    menu.map { section -> section.copy(items = section.items.filter { it.visibleFor(me) }) }
        .filter { it.items.isNotEmpty() }

/**
 * Por ahora la app de clientes es solo para checar: quien entre (personal, RH o
 * administrador) ve su checada, su jornada, sus avisos y su perfil; la
 * administración del cliente se hace en la web. Las pantallas de RH siguen en el
 * código: con `false` vuelven a salir según los permisos de cada rol.
 */
const val CLIENT_APP_EMPLOYEE_ONLY = true

/** Secciones del empleado: el primer bloque del menú del cliente. */
fun employeeSections(): Set<String> = MENU.first().items.map { it.id }.toSet()

/** ¿La sesión ve la app como empleado (inicio = checar, sin widgets ni menú de RH)? */
fun employeeView(me: Me, employeeOnly: Boolean = CLIENT_APP_EMPLOYEE_ONLY): Boolean =
    me.isWorker || (!me.isPlatform && employeeOnly)

/** Secciones con al menos una entrada visible para la sesión, en el orden del menú. */
fun visibleMenu(me: Me, operatingClient: Boolean = false, employeeOnly: Boolean = CLIENT_APP_EMPLOYEE_ONLY): List<MenuSection> = when {
    !me.isPlatform && employeeOnly -> visibleSections(MENU.take(1), me)
    !me.isPlatform -> visibleSections(MENU, me)
    operatingClient -> visibleSections(PLATFORM_MENU, me) + visibleSections(MENU.drop(1), me)
    else -> visibleSections(PLATFORM_MENU, me)
}

fun menuItem(id: String): MenuItem? =
    (PLATFORM_MENU + MENU).flatMap { it.items }.firstOrNull { it.id == id }

/** Pestaña de la barra inferior: una sección base del menú con etiqueta corta. El resto vive en el drawer (☰ de la barra superior). */
data class BottomTab(val id: String, val label: String, val icon: LucideIcon)

// Mi jornada no va (el inicio ya es la checada) ni Avisos (campana junto al avatar). Siguen en el drawer.
private val BOTTOM_SECTIONS = listOf(HOME to "Inicio", "profile" to "Perfil")

/** Pestañas para la sesión: las secciones base que el rol puede ver. */
fun bottomTabs(me: Me): List<BottomTab> =
    BOTTOM_SECTIONS.mapNotNull { (id, label) -> menuItem(id)?.takeIf { it.visibleFor(me) }?.let { BottomTab(id, label, it.icon) } }

/** Pestaña marcada en la sección [current], o `null` si se llegó desde el drawer. */
fun selectedTab(current: String, tabs: List<BottomTab>): String? = tabs.firstOrNull { it.id == current }?.id

/** Pestañas a cada lado del botón central: la mitad (redondeando hacia arriba) a la izquierda. */
fun splitAroundCenter(tabs: List<BottomTab>): Pair<List<BottomTab>, List<BottomTab>> =
    tabs.take((tabs.size + 1) / 2) to tabs.drop((tabs.size + 1) / 2)

/** El botón Checar del centro: solo para personas de un cliente (la plataforma no checa). */
fun showsCheckButton(me: Me): Boolean = me.tenant != null
