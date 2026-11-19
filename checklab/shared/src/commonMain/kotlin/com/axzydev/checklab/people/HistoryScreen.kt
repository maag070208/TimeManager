package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.core.time.timeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.SecondaryButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

private const val HISTORY_PAGE = 20

data class HistoryState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val user: Person? = null,
    val entries: List<UserHistoryEntry> = emptyList(),
    val roles: List<RoleOption> = emptyList(),
    val permissions: List<UserPermission> = emptyList(),
    val permissionsLoading: Boolean = false,
    val saving: Boolean = false,
)

/** Historial de la cuenta (`GET /users/:id/history`) y sus excepciones de permiso. */
class HistoryViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(HistoryState())
    val state: StateFlow<HistoryState> = _state.asStateFlow()

    private var permissionsRequested = false

    fun load(id: String, withPermissions: Boolean) {
        permissionsRequested = withPermissions
        _state.update { it.copy(loading = it.user == null, error = null) }
        viewModelScope.launch {
            try {
                val user = api.person(id)
                val entries = runCatching { api.history(id) }.getOrDefault(emptyList())
                val roles = runCatching { api.roles() }.getOrDefault(emptyList())
                _state.update { it.copy(loading = false, user = user, entries = entries, roles = roles) }
                if (withPermissions) loadPermissions(id)
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    private fun loadPermissions(id: String) {
        _state.update { it.copy(permissionsLoading = true) }
        viewModelScope.launch {
            try {
                val permissions = api.permissions(id)
                _state.update { it.copy(permissionsLoading = false, permissions = permissions) }
            } catch (e: ApiException) {
                _state.update { it.copy(permissionsLoading = false, error = e.message) }
            }
        }
    }

    fun setPermission(id: String, permission: String, scope: String, reason: String, expiresAt: String) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val body = SetPermissionBody(
                    scope = scope,
                    reason = reason.trim().ifBlank { null },
                    expiresAt = expiresAt.trim().takeIf { it.isNotBlank() }?.let { "${it.trim()}T00:00:00.000Z" },
                )
                val updated = api.setPermission(id, permission, body)
                _state.update { it.copy(saving = false, permissions = updated, notice = "Permiso actualizado.") }
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    fun removePermission(id: String, permission: String) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val updated = api.removePermission(id, permission)
                _state.update { it.copy(saving = false, permissions = updated, notice = "El permiso vuelve a seguir al rol.") }
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }
}

@Composable
fun ColumnScope.HistoryContent(
    id: String,
    me: Me,
    timezone: String,
    onBack: () -> Unit,
    vm: HistoryViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    var family by rememberSaveable { mutableStateOf("all") }
    var shown by rememberSaveable { mutableStateOf(HISTORY_PAGE) }
    var editing by remember { mutableStateOf<UserPermission?>(null) }
    val canManagePermissions = me.can("users.permissions")
    LaunchedEffect(id) { vm.load(id, canManagePermissions) }

    LinkButton("‹ Volver", onBack)
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (state.loading && state.user == null) {
        LinesSkeleton(4)
        return
    }
    val user = state.user
    if (user == null) {
        Notice("No se pudo leer la cuenta.")
        return
    }
    val stats = historyStats(state.entries, timezone)
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(user.name, user.photoUrl, 52)
            Column(Modifier.weight(1f)) {
                Text(user.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("@${user.username} · ${roleLabel(state.roles, user.role)}", color = Brand.Muted, fontSize = 13.sp)
                Text(
                    listOfNotNull(user.department?.name, user.employeeNumber?.let { "#$it" }).joinToString(" · "),
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
            }
            Pill(if (user.active) "Activa" else "De baja", if (user.active) Brand.MintInk else Brand.Rose, if (user.active) Brand.MintSoft else Brand.RoseSoft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Eventos", "${stats.sorted.size}", Modifier.weight(1f))
            Kpi("Cuenta", "${stats.account}", Modifier.weight(1f), accent = Brand.AmberInk)
            Kpi("Días", "${stats.days}", Modifier.weight(1f), accent = Brand.MintInk)
        }
    }
    val familyTabs = buildList {
        add("Todo" to "all")
        add("Cuenta" to HISTORY_FAMILY_ACCOUNT)
        if (stats.other > 0) add("Otros" to HISTORY_FAMILY_OTHER)
    }
    PillTabs(familyTabs.map { it.first }, familyTabs.indexOfFirst { it.second == family }.coerceAtLeast(0), {
        family = familyTabs[it].second
        shown = HISTORY_PAGE
    })
    val filtered = if (family == "all") stats.sorted else stats.sorted.filter { historyFamily(it.type) == family }
    val visible = filtered.take(shown)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Historial de la cuenta")
        if (filtered.isEmpty()) Text("Sin eventos en esta vista.", color = Brand.Muted)
        var currentDay = ""
        val today = tenantToday(timezone).toString()
        val yesterday = shiftDateKey(today, -1)
        visible.forEach { entry ->
            val day = dateKeyInZone(entry.timestamp, timezone) ?: entry.timestamp.take(10)
            if (day != currentDay) {
                currentDay = day
                val label = when (day) {
                    today -> "Hoy"
                    yesterday -> "Ayer"
                    else -> {
                        val p = day.split("-")
                        if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}" else day
                    }
                }
                Text(label, color = Brand.Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            ListRow(
                title = entry.title,
                detail = listOfNotNull(timeInZone(entry.timestamp, timezone), entry.detail).joinToString(" · "),
                status = if (historyFamily(entry.type) == HISTORY_FAMILY_ACCOUNT) "Cuenta" else null,
                statusColor = Brand.AmberInk,
                statusTint = Brand.AmberSoft,
            )
        }
        if (filtered.size > shown) LinkButton("Ver más eventos (${filtered.size - shown})", { shown += HISTORY_PAGE })
    }
    if (canManagePermissions) {
        PermissionsSection(state, vm, id, onEdit = { editing = it })
    }
    editing?.let { permission ->
        PermissionDialog(
            permission = permission,
            saving = state.saving,
            onClose = { editing = null },
            onRemove = { vm.removePermission(id, permission.permission); editing = null },
            onSave = { scope, reason, expiresAt ->
                vm.setPermission(id, permission.permission, scope, reason, expiresAt)
                editing = null
            },
        )
    }
}

@Composable
private fun ColumnScope.PermissionsSection(
    state: HistoryState,
    vm: HistoryViewModel,
    userId: String,
    onEdit: (UserPermission) -> Unit,
) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Permisos de la persona")
        Text("Los permisos vienen del rol. Aquí puedes subirlos, bajarlos o quitarlos solo para esta persona.", color = Brand.Muted, fontSize = 12.sp)
        if (state.permissionsLoading) {
            LinesSkeleton(2)
        }
        state.permissions.groupBy { it.module }.forEach { (module, rows) ->
            Text(module, color = Brand.Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            rows.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(row.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            if (row.exception != null) "Excepción: ${scopeLabel(row.exception.scope)} · rol: ${scopeLabel(row.roleScope)}" else "Sigue al rol: ${scopeLabel(row.roleScope)}",
                            color = Brand.Muted,
                            fontSize = 11.5.sp,
                        )
                    }
                    if (row.exception != null) Pill(scopeLabel(row.effective), Brand.MintInk, Brand.MintSoft)
                    SmallLink("Cambiar") { onEdit(row) }
                }
            }
        }
        if (state.permissions.isEmpty() && !state.permissionsLoading) Text("Sin permisos en el catálogo.", color = Brand.Muted)
        SecondaryButton("Recargar permisos", { vm.load(userId, true) })
    }
}

@Composable
private fun PermissionDialog(
    permission: UserPermission,
    saving: Boolean,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var scope by remember(permission.permission) { mutableStateOf(permission.exception?.scope ?: "NONE") }
    var reason by remember(permission.permission) { mutableStateOf(permission.exception?.reason.orEmpty()) }
    var expires by remember(permission.permission) { mutableStateOf(permission.exception?.expiresAt?.take(10).orEmpty()) }
    val scopes = listOf("NONE" to "Ninguno", "OWN" to "Propio", "AREA" to "Área", "ALL" to "Todo")
    AlertDialog(
        onDismissRequest = { if (!saving) onClose() },
        confirmButton = {
            TextButton(onClick = { onSave(scope, reason, expires) }, enabled = !saving) {
                Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !saving) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(permission.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Alcance para esta persona (el rol da ${scopeLabel(permission.roleScope)}).", color = Brand.Muted, fontSize = 12.sp)
                ChoiceField(
                    label = "Alcance",
                    value = scope,
                    options = scopes,
                    onSelect = { scope = it },
                )
                Field(reason, { reason = it }, "Motivo (opcional)")
                DateField("Vence el (opcional)", expires, { expires = it })
                if (permission.exception != null) {
                    SmallLink("Quitar excepción y seguir al rol", Brand.Rose, onClick = onRemove)
                }
            }
        },
    )
}

private fun scopeLabel(scope: String): String = when (scope) {
    "OWN" -> "Propio"
    "AREA" -> "Área"
    "ALL" -> "Todo"
    else -> "Ninguno"
}
