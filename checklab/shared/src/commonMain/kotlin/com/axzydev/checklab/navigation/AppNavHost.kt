package com.axzydev.checklab.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.axzydev.checklab.auth.ChangePasswordScreen
import com.axzydev.checklab.auth.Destination
import com.axzydev.checklab.auth.LoginScreen
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import com.axzydev.checklab.auth.destinationFor
import com.axzydev.checklab.core.tenancy.TenantContext
import com.axzydev.checklab.design.Brand
import androidx.compose.foundation.layout.ColumnScope
import androidx.navigation.toRoute
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.home.HomeContent
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.nom.CheckPanel
import com.axzydev.checklab.nom.MyWorkdayViewModel
import com.axzydev.checklab.nom.TodayPunchesCard
import com.axzydev.checklab.platform.PlatformHome
import org.koin.compose.viewmodel.koinViewModel
import com.axzydev.checklab.resources.Res
import com.axzydev.checklab.resources.symbol
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.koinInject

@Serializable data object SplashRoute
@Serializable data object LoginRoute
@Serializable data object ChangePasswordRoute
@Serializable data object HomeRoute
@Serializable data class SectionRoute(val id: String)

private fun Destination.route(): Any = when (this) {
    Destination.Splash -> SplashRoute
    Destination.Login -> LoginRoute
    Destination.ChangePassword -> ChangePasswordRoute
    Destination.Home -> HomeRoute
}

/**
 * Raíz de la app. La sesión decide la pantalla raíz (`destinationFor`): sin
 * sesión no se llega al inicio, y la contraseña provisional bloquea todo lo
 * demás. Cada cambio de raíz limpia la pila para que "atrás" no regrese.
 */
@Composable
fun AppNavHost(session: SessionRepository = koinInject(), nav: NavHostController = rememberNavController()) {
    val state by session.state.collectAsState()
    val destination = destinationFor(state)

    LaunchedEffect(Unit) { session.restore() }
    LaunchedEffect(destination) {
        nav.navigate(destination.route()) {
            popUpTo(nav.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    val me = (state as? SessionState.SignedIn)?.me
    val tenants: TenantContext = koinInject()
    val operating by tenants.selected.collectAsState()
    // Sin animación de deslizamiento entre pantallas: cambiar de pestaña es instantáneo.
    NavHost(
        nav,
        startDestination = SplashRoute,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable<SplashRoute> { Splash() }
        composable<LoginRoute> { LoginScreen(notice = (state as? SessionState.SignedOut)?.notice) }
        composable<ChangePasswordRoute> { ChangePasswordScreen() }
        composable<HomeRoute> {
            me?.let { current ->
                Shell(
                    current, HOME, nav, session,
                    operatingName = operating?.name,
                    onLeaveOperating = { tenants.clear() },
                ) {
                    if (current.isPlatform) {
                        PlatformHome(
                            current,
                            onNavigate = { id ->
                                nav.navigate(SectionRoute(id)) {
                                    popUpTo<SectionRoute> { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                        )
                    } else {
                        // Checar es lo primero: el panel va arriba del inicio para todo el cliente.
                        val workday: MyWorkdayViewModel = koinViewModel()
                        LaunchedEffect(current.id) { workday.start(current) }
                        // El personal (solo ve su asistencia) viene a checar: el panel completo, sin widgets del inicio.
                        val worker = employeeView(current)
                        CheckPanel(current, workday, compact = !worker)
                        if (worker) {
                            TodayPunchesCard(workday) { nav.navigate(SectionRoute(MY_WORKDAY)) }
                        } else {
                            LinkButton("Ver mis marcajes y opciones", { nav.navigate(SectionRoute(MY_WORKDAY)) }, Modifier.align(Alignment.CenterHorizontally))
                            HomeContent(
                                current,
                                onOpenSection = { id ->
                                    nav.navigate(SectionRoute(id)) {
                                        popUpTo<SectionRoute> { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        composable<SectionRoute> { entry ->
            val id = entry.toRoute<SectionRoute>().id
            val item = menuItem(id)
            me?.let { current ->
                // Guard por permiso: una sección que el rol no ve no se compone aunque se llegue por ruta.
                if (item == null || !item.visibleFor(current) || !allowedFor(current, id, operating != null)) {
                    Shell(current, HOME, nav, session) { Notice("No tienes acceso a esta sección.") }
                } else {
                    Shell(
                        current, id, nav, session,
                        operatingName = operating?.name,
                        onLeaveOperating = { tenants.clear() },
                    ) { SectionContent(id, current) }
                }
            }
        }
    }
}

/** Barra, drawer y navegación entre secciones; volver siempre regresa al inicio. */
@Composable
private fun Shell(
    me: Me,
    current: String,
    nav: NavHostController,
    session: SessionRepository,
    operatingName: String? = null,
    onLeaveOperating: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val item = menuItem(current)
    val counter: com.axzydev.checklab.approvals.UnreadCounter = koinInject()
    val unread by counter.count.collectAsState()
    val tenants: TenantContext = koinInject()
    LaunchedEffect(current) { counter.refresh() }
    AppShell(
        me = me,
        current = current,
        onNavigate = { id ->
            if (id == HOME) {
                nav.popBackStack(SectionRoute::class, inclusive = true)
            } else {
                nav.navigate(SectionRoute(id)) {
                    popUpTo<SectionRoute> { inclusive = true }
                    launchSingleTop = true
                }
            }
        },
        onSignOut = {
            tenants.clear()
            session.signOut()
        },
        title = when {
            current != HOME -> item?.label.orEmpty()
            me.isPlatform -> "Consola de plataforma"
            else -> "Hola, ${me.firstName}"
        },
        subtitle = if (me.isPlatform) operatingName ?: "Equipo CheckLab" else me.tenant?.name.orEmpty(),
        unread = unread,
        operatingName = if (me.isPlatform) operatingName else null,
        onLeaveOperating = if (me.isPlatform) onLeaveOperating else null,
        checkSheet = if (showsCheckButton(me)) {
            {
                val workday: MyWorkdayViewModel = koinViewModel()
                LaunchedEffect(me.id) { workday.start(me) }
                CheckPanel(me, workday, compact = true)
            }
        } else null,
        content = content,
    )
}

/**
 * La consola de clientes/planes solo existe en la app interna, y sus secciones
 * de cliente solo se abren cuando el equipo ya eligió un cliente que operar.
 */
private fun allowedFor(me: Me, id: String, operating: Boolean): Boolean {
    val platformOnly = id == PLATFORM_CLIENTS || id == PLATFORM_PLANS || id == PLATFORM_OPERATE
    return when {
        platformOnly -> me.isPlatform
        !me.isPlatform && CLIENT_APP_EMPLOYEE_ONLY -> id in employeeSections()
        me.isPlatform -> operating
        else -> true
    }
}

/** Guard por permiso para pantallas internas: sin permiso no se compone el contenido. */
@Composable
fun RequirePermission(me: Me, permission: String, denied: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    if (me.can(permission)) content() else denied()
}

@Composable
private fun Splash() {
    Box(Modifier.fillMaxSize().background(Brand.Navy), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.symbol), contentDescription = "CheckLab", modifier = Modifier.size(96.dp))
    }
}
