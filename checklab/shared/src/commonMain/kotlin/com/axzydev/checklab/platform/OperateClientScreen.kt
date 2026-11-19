package com.axzydev.checklab.platform

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.tenancy.TenantContext
import com.axzydev.checklab.core.tenancy.TenantSummary
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.home.Slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class OperateClientState(
    val clients: Slot<List<Tenant>> = Slot.Loading,
    val operating: TenantSummary? = null,
    val busy: String? = null,
    val notice: String? = null,
    val error: String? = null,
)

/**
 * "Entrar como cliente": registra la auditoría (`impersonate`) y guarda la
 * elección en [TenantContext]; el `X-Tenant-Id` lo pone la sesión.
 */
class OperateClientViewModel(private val api: TenantsApi, private val context: TenantContext) : ViewModel() {
    private val _state = MutableStateFlow(OperateClientState(operating = context.selected.value))
    val state: StateFlow<OperateClientState> = _state.asStateFlow()

    init {
        viewModelScope.launch { context.selected.collect { selected -> _state.update { it.copy(operating = selected) } } }
    }

    fun load() {
        viewModelScope.launch {
            val result = try {
                Slot.Ready(api.list().filter { it.status == TENANT_ACTIVE || it.status == TENANT_SUSPENDED })
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(clients = result) }
        }
    }

    fun operate(tenant: Tenant, onEntered: () -> Unit = {}) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = tenant.id, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val summary = enterAsTenant(api, context, tenant)
                _state.update { it.copy(notice = "Ya operas ${summary.name}. El menú ya muestra sus pantallas.") }
                onEntered()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun leave() {
        context.clear()
        _state.update { it.copy(notice = "Dejaste de operar el cliente.") }
    }
}

/** Elegir el cliente cuyas pantallas abrirá el equipo CheckLab (queda en auditoría). */
@Composable
fun ColumnScope.OperateClientContent(onEntered: () -> Unit = {}, vm: OperateClientViewModel = koinViewModel()) {
    val me = currentMe() ?: return
    val access = platformAccess(me)
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }

    if (!access.canViewClients) {
        Notice("Tu rol no puede operar clientes de la plataforma.")
        return
    }

    state.operating?.let { current ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Operando cliente")
            Text(current.name, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            InfoRow("Código de empresa", current.slug)
            InfoRow("Plan", current.planName ?: "Sin plan")
            Text(
                "El menú ya muestra las pantallas del cliente y la barra superior te deja salir cuando termines.",
                color = Brand.Muted,
                fontSize = 13.sp,
            )
            SecondaryButton("Salir de ${current.name}", { vm.leave() })
        }
    }
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }

    var search by rememberSaveable { mutableStateOf("") }
    when (val slot = state.clients) {
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        Slot.Hidden -> Unit
        is Slot.Failed -> Notice(slot.message)
        is Slot.Ready -> {
            val query = search.trim().lowercase()
            val shown = slot.value.filter { tenant ->
                query.isEmpty() || tenant.name.lowercase().contains(query) || tenant.slug.contains(query)
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Elige un cliente para operar")
                Text(
                    "Se registra en auditoría quién entró y a qué cliente. No cambia tu sesión.",
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
                Field(search, { search = it }, "Buscar cliente")
                if (shown.isEmpty()) {
                    Text("No hay clientes que coincidan.", color = Brand.Muted)
                }
                shown.forEach { tenant ->
                    val problem = tenantOperableProblem(tenant)
                    ListRow(
                        title = tenant.name,
                        detail = listOfNotNull(
                            tenant.slug,
                            tenant.plan?.name ?: "Sin plan",
                            problem ?: "${tenant.usage.activeUsers} personas activas",
                        ).joinToString(" · "),
                        status = if (problem == null) "Entrar" else "Suspendido",
                        statusColor = if (problem == null) Brand.MintInk else Brand.AmberInk,
                        statusTint = if (problem == null) Brand.MintSoft else Brand.AmberSoft,
                        onClick = if (problem == null) {
                            { vm.operate(tenant) { onEntered() } }
                        } else null,
                    )
                }
            }
            Text(
                "Un cliente suspendido no se puede operar: reactívalo desde Clientes.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
    }
}
