package com.axzydev.checklab.platform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.navigation.PLATFORM_CLIENTS
import com.axzydev.checklab.navigation.PLATFORM_OPERATE
import com.axzydev.checklab.navigation.PLATFORM_PLANS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class PlatformHomeState(
    val clients: Slot<List<Tenant>> = Slot.Loading,
    val plans: Slot<List<Plan>> = Slot.Hidden,
)

/** Portada de la consola: se pide cada bloque solo con su permiso, como el inicio del cliente. */
class PlatformHomeViewModel(private val tenants: TenantsApi, private val plans: PlansApi) : ViewModel() {
    private val _state = MutableStateFlow(PlatformHomeState())
    val state: StateFlow<PlatformHomeState> = _state.asStateFlow()

    fun load(me: Me) {
        fetch(me.can("tenants.view"), { tenants.list() }) { s, v -> s.copy(clients = v) }
        fetch(me.can("plans.view"), { plans.list() }) { s, v -> s.copy(plans = v) }
    }

    private fun <T> fetch(enabled: Boolean, call: suspend () -> T, set: (PlatformHomeState, Slot<T>) -> PlatformHomeState) {
        if (!enabled) {
            _state.update { set(it, Slot.Hidden) }
            return
        }
        _state.update { set(it, Slot.Loading) }
        viewModelScope.launch {
            val result = try {
                Slot.Ready(call())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { set(it, result) }
        }
    }
}

/** Consola de inicio del equipo CheckLab: clientes, planes y entradas rápidas. */
@Composable
fun ColumnScope.PlatformHome(me: Me, onNavigate: (String) -> Unit = {}, vm: PlatformHomeViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    LaunchedEffect(me.id) { vm.load(me) }

    when (val clients = state.clients) {
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        Slot.Hidden -> Unit
        is Slot.Failed -> Notice(clients.message)
        is Slot.Ready -> {
            val summary = platformSummary(clients.value)
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Clientes de la plataforma")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Clientes", "${summary.clients}", Modifier.weight(1f))
                    Kpi("Activos", "${summary.active}", Modifier.weight(1f), accent = Brand.MintInk)
                    Kpi("Suspendidos", "${summary.suspended}", Modifier.weight(1f), accent = Brand.AmberInk)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Personas activas", "${summary.people}", Modifier.weight(1f))
                    Kpi("Ingreso mensual", money(summary.monthlyRevenue), Modifier.weight(1f), accent = Brand.MintInk)
                }
            }
            if (clients.value.isEmpty()) {
                BentoCard(Modifier.fillMaxWidth()) {
                    Text("Aún no hay clientes. Da de alta el primero desde Clientes.", color = Brand.Muted)
                }
            } else {
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Clientes recientes")
                    clients.value.take(5).forEach { tenant ->
                        ListRow(
                            title = tenant.name,
                            detail = listOfNotNull(
                                tenant.slug,
                                tenant.plan?.name ?: "Sin plan",
                                "${tenant.usage.activeUsers} personas",
                            ).joinToString(" · "),
                            status = if (tenant.status == TENANT_ACTIVE) "Activo" else "Suspendido",
                            statusColor = if (tenant.status == TENANT_ACTIVE) Brand.MintInk else Brand.AmberInk,
                            statusTint = if (tenant.status == TENANT_ACTIVE) Brand.MintSoft else Brand.AmberSoft,
                        )
                    }
                }
            }
        }
    }

    val access = platformAccess(me)
    val shortcuts = buildList {
        if (access.canViewClients) {
            add(Triple("Clientes", "Estado, plan, canales y pagos de cada cliente", PLATFORM_CLIENTS))
            add(Triple("Operar cliente", "Entra a las pantallas de un cliente (queda en auditoría)", PLATFORM_OPERATE))
        }
        if (access.canViewPlans) add(Triple("Planes", "Catálogo, límites y precio mensual de lista", PLATFORM_PLANS))
    }
    if (shortcuts.isNotEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Accesos rápidos")
            shortcuts.forEach { (title, detail, id) ->
                ListRow(title, detail, status = "Abrir", statusColor = Brand.MintInk, statusTint = Brand.MintSoft, onClick = { onNavigate(id) })
            }
        }
    }

    when (val plans = state.plans) {
        Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
        Slot.Hidden -> Unit
        is Slot.Failed -> Notice(plans.message)
        is Slot.Ready -> BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Catálogo de planes")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Planes", "${plans.value.size}", Modifier.weight(1f))
                Kpi("Disponibles", "${plans.value.count { it.active }}", Modifier.weight(1f), accent = Brand.MintInk)
                Kpi("Dados de baja", "${plans.value.count { !it.active }}", Modifier.weight(1f), accent = Brand.AmberInk)
            }
        }
    }

    Text(
        "Elige un cliente en Operar cliente para abrir sus pantallas sin cambiar de sesión.",
        style = MaterialTheme.typography.bodyMedium,
        color = Brand.Muted,
    )
}
