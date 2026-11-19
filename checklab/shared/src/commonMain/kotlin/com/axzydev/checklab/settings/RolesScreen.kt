package com.axzydev.checklab.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.PermissionScope
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import org.koin.compose.viewmodel.koinViewModel

/**
 * Espejo de `APP_SCREENS` (`web/src/entities/permission/model/screens.ts`) con las
 * entradas del menú de la app (`navigation/Menu.kt`): sirve para la matriz
 * rol × pantalla del cliente.
 */
internal data class AppMenuScreen(
    val id: String,
    val label: String,
    val group: String? = null,
    val anyOf: List<String> = emptyList(),
    val allOf: List<String> = emptyList(),
)

internal val APP_MENU_SCREENS: List<AppMenuScreen> = listOf(
    AppMenuScreen("start", "Inicio"),
    AppMenuScreen("myWorkday", "Mi jornada"),
    AppMenuScreen("notifications", "Notificaciones"),
    AppMenuScreen("profile", "Mi perfil"),
    AppMenuScreen("employees", "Personal", "Recursos Humanos", anyOf = listOf("hr.records", "users.view")),
    AppMenuScreen("employeeRecords", "Expedientes", "Recursos Humanos", anyOf = listOf("hr.records")),
    AppMenuScreen("hrReports", "Actas administrativas", "Recursos Humanos", anyOf = listOf("hr.records")),
    AppMenuScreen("departments", "Departamentos", "Recursos Humanos", anyOf = listOf("departments.manage")),
    AppMenuScreen("attendance", "Asistencias", "Recursos Humanos", anyOf = listOf("time_clock.view")),
    AppMenuScreen("leave", "Vacaciones y permisos", "Recursos Humanos", anyOf = listOf("time_clock.write")),
    AppMenuScreen("workdayAgreements", "Convenios y acuerdos", "Recursos Humanos", anyOf = listOf("time_clock.write")),
    AppMenuScreen("telework", "Teletrabajo (NOM-037)", "Recursos Humanos", anyOf = listOf("time_clock.view")),
    AppMenuScreen("schedules", "Horarios", "Horarios y nómina", anyOf = listOf("schedules.view")),
    AppMenuScreen("schedulesAssign", "Asignar horarios", "Horarios y nómina", anyOf = listOf("schedules.view")),
    AppMenuScreen("overtime", "Tiempo extra", "Horarios y nómina", anyOf = listOf("overtime.view")),
    AppMenuScreen("payroll", "Pre Nómina", "Horarios y nómina", anyOf = listOf("payroll.view")),
    AppMenuScreen("payrollSettings", "Puestos de nómina", "Horarios y nómina", anyOf = listOf("payroll.close")),
    AppMenuScreen("clockDashboard", "Relojes", "Configuración", anyOf = listOf("time_clocks.manage", "time_clock.write")),
    AppMenuScreen("generalSettings", "Configuración del sistema", "Configuración", anyOf = listOf("time_clock.write")),
    AppMenuScreen("catalogs", "Catálogos", "Configuración", anyOf = listOf("time_clock.write", "hr.records")),
    AppMenuScreen("roles", "Roles y permisos", "Configuración", anyOf = listOf("roles.manage")),
    AppMenuScreen("audit", "Auditoría", "Configuración", anyOf = listOf("audit.view")),
)

internal fun screenVisible(scopeOf: (String) -> PermissionScope, screen: AppMenuScreen): Boolean = when {
    screen.allOf.isNotEmpty() -> screen.allOf.all { scopeOf(it) != PermissionScope.NONE }
    screen.anyOf.isNotEmpty() -> screen.anyOf.any { scopeOf(it) != PermissionScope.NONE }
    else -> true
}

internal fun visibleScreens(scopeOf: (String) -> PermissionScope): List<AppMenuScreen> =
    APP_MENU_SCREENS.filter { screenVisible(scopeOf, it) }

internal fun roleScopes(data: RolesData, role: String): (String) -> PermissionScope =
    { permission -> data.matrix[role]?.get(permission) ?: PermissionScope.NONE }

internal fun scopeLabel(scope: PermissionScope): String = when (scope) {
    PermissionScope.NONE -> "Sin acceso"
    PermissionScope.OWN -> "Propio"
    PermissionScope.AREA -> "Su área"
    PermissionScope.ALL -> "Todo"
}

internal val DEFAULT_SCOPE = mapOf(
    "access.log" to PermissionScope.AREA,
    "time_clock.view" to PermissionScope.AREA,
    "overtime.view" to PermissionScope.AREA,
    "overtime.approve" to PermissionScope.AREA,
    "users.permissions" to PermissionScope.AREA,
)

/** Alcances que ofrece el catálogo del permiso (sin `NONE`, que significa cerrarlo). */
internal fun scopeOptions(permission: PermissionInfo?): List<PermissionScope> =
    permission?.scopes.orEmpty().filter { it != PermissionScope.NONE }.ifEmpty {
        listOf(PermissionScope.OWN, PermissionScope.AREA, PermissionScope.ALL)
    }

internal fun defaultScopeFor(permission: PermissionInfo?): PermissionScope {
    val options = scopeOptions(permission)
    val predefined = permission?.key?.let { DEFAULT_SCOPE[it] }
    return when {
        predefined != null && options.contains(predefined) -> predefined
        permission == null -> PermissionScope.ALL
        else -> options.first()
    }
}

/** Siguiente alcance al tocar la fila: del mínimo útil al tope y de ahí a cerrado. */
internal fun nextScope(current: PermissionScope, permission: PermissionInfo?): PermissionScope {
    val options = scopeOptions(permission)
    val index = options.indexOf(current)
    return if (index == -1) defaultScopeFor(permission) else options.getOrElse(index + 1) { PermissionScope.NONE }
}

internal fun prettyRoleName(name: String): String = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
fun ColumnScope.RolesContent(vm: RolesViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val draft by vm.draft.collectAsState()
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.load() }
    ListFrame(state) { data ->
        if (data.roles.isEmpty()) {
            BentoCard(Modifier.fillMaxWidth()) { Text("Tu empresa aún no tiene roles configurados.", color = Brand.Muted) }
            return@ListFrame
        }
        if (!data.canAdmin) {
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Roles de tu empresa")
                data.roles.forEach { role ->
                    ListRow(
                        prettyRoleName(role.name),
                        role.description,
                        status = "${role.userCount}",
                        statusColor = Brand.Ink,
                        statusTint = Brand.Paper,
                    )
                }
            }
            Notice(
                "La matriz rol × pantalla y la edición de permisos viven en la consola web con un usuario de CheckLab; aquí ves los roles de tu empresa y cuántas personas los tienen.",
                error = false,
            )
            return@ListFrame
        }

        val role = data.roles.firstOrNull { it.key == selectedKey } ?: data.roles.first()
        PillTabs(data.roles.map { prettyRoleName(it.name) }, data.roles.indexOfFirst { it.key == role.key }.coerceAtLeast(0), {
            selectedKey = data.roles[it].key
        })

        val scopeOf = roleScopes(data, role.key)
        val screens = APP_MENU_SCREENS
        val visible = visibleScreens(scopeOf)
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Rol ${prettyRoleName(role.name)}")
            role.description?.let { Text(it, color = Brand.Muted, fontSize = 12.sp) }
            InfoRow("Personas con el rol", "${role.userCount}")
            InfoRow("Tipo", if (role.staff) "Personal de la empresa" else "Rol del sistema")
        }
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Pantallas que ve (${visible.size} de ${screens.size})")
            screens.forEach { screen ->
                val canSee = screenVisible(scopeOf, screen)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        screen.group?.let { Text(it, color = Brand.Muted, fontSize = 10.5.sp) }
                        Text(screen.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    Pill(
                        if (canSee) "Ve" else "No ve",
                        if (canSee) Brand.MintInk else Brand.Muted,
                        if (canSee) Brand.MintSoft else Brand.Paper,
                    )
                }
            }
        }
        if (data.catalog.isNotEmpty()) {
            val changes = if (draft.isEmpty()) emptyList() else vm.changes(data)
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Permisos y alcance")
                Text(
                    "Toca un permiso para cambiar su alcance: propio (sus registros), su área o todo el cliente. Sin acceso queda cerrado.",
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
                data.catalog.filter { it.active }.groupBy { it.module }.forEach { (module, permissions) ->
                    Text(module, color = Brand.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    permissions.forEach { permission ->
                        val scope = vm.scopeOf(data, role.key, permission.key)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { vm.setScope(role.key, permission.key, nextScope(scope, permission)) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(permission.name, fontSize = 13.sp)
                                Text(permission.key, color = Brand.Muted, fontSize = 10.5.sp)
                            }
                            Pill(
                                scopeLabel(scope),
                                if (scope == PermissionScope.NONE) Brand.Muted else Brand.MintInk,
                                if (scope == PermissionScope.NONE) Brand.Paper else Brand.MintSoft,
                            )
                        }
                    }
                }
            }
            if (changes.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinkButton("Descartar", { vm.discard() })
                    Spacer(Modifier.width(8.dp))
                    PrimaryButton("Guardar permisos", { vm.save(data) }, Modifier.weight(1f), busy = state.busy)
                }
                Text(
                    "${changes.size} cambio(s) sin guardar.",
                    color = Brand.AmberInk,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
