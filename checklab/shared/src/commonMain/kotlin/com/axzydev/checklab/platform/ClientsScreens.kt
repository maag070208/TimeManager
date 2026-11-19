package com.axzydev.checklab.platform

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.home.Slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import org.koin.compose.viewmodel.koinViewModel

data class ClientsState(
    val tenants: Slot<List<Tenant>> = Slot.Loading,
    val detail: Slot<Tenant> = Slot.Hidden,
    val payments: Slot<TenantPayments> = Slot.Hidden,
    val plans: Slot<List<Plan>> = Slot.Hidden,
    val creating: Boolean = false,
    val created: TenantCreated? = null,
    val createdPassword: String? = null,
    val busy: String? = null,
    val notice: String? = null,
    val error: String? = null,
)

/**
 * Clientes de la plataforma: lista, ficha, alta, estado, plan, canales de
 * checada y pagos. Cada acción avisa y refresca la lista al terminar.
 */
class ClientsViewModel(private val api: TenantsApi, private val plansApi: PlansApi) : ViewModel() {
    private val _state = MutableStateFlow(ClientsState())
    val state: StateFlow<ClientsState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val result = try {
                Slot.Ready(api.list())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(tenants = result) }
        }
    }

    fun startCreate(withPlans: Boolean) {
        _state.update {
            it.copy(creating = true, created = null, createdPassword = null, notice = null, error = null, plans = if (withPlans) Slot.Loading else Slot.Hidden)
        }
        if (withPlans) loadPlans()
    }

    fun cancelCreate() {
        _state.update { it.copy(creating = false, notice = null, error = null) }
    }

    fun dismissCreated() {
        _state.update { it.copy(created = null, createdPassword = null) }
    }

    fun create(input: TenantCreateInput) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = "create", error = null, notice = null) }
        viewModelScope.launch {
            try {
                val created = api.create(input)
                _state.update {
                    it.copy(
                        created = created,
                        createdPassword = input.admin.password,
                        creating = false,
                        notice = "Cliente creado.",
                    )
                }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    fun open(id: String, withPlans: Boolean) {
        _state.update {
            it.copy(
                detail = Slot.Loading,
                payments = Slot.Loading,
                notice = null,
                error = null,
                plans = if (withPlans && it.plans is Slot.Hidden) Slot.Loading else it.plans,
            )
        }
        viewModelScope.launch {
            val detail = try {
                Slot.Ready(api.get(id))
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(detail = detail) }
        }
        viewModelScope.launch {
            val payments = try {
                Slot.Ready(api.payments(id))
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(payments = payments) }
        }
        if (withPlans) loadPlans()
    }

    fun close() {
        _state.update { it.copy(detail = Slot.Hidden, payments = Slot.Hidden, plans = Slot.Hidden, notice = null, error = null) }
        load()
    }

    fun loadPlans() {
        viewModelScope.launch {
            val result = try {
                Slot.Ready(plansApi.list())
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(plans = result) }
        }
    }

    fun setStatus(tenant: Tenant, status: String) {
        act("status", if (status == TENANT_SUSPENDED) "Cliente suspendido." else "Cliente reactivado.") {
            val updated = api.update(tenant.id, TenantUpdateInput(status = status))
            _state.update { it.copy(detail = Slot.Ready(updated)) }
        }
    }

    fun saveChannels(tenant: Tenant, channels: List<String>) {
        act("channels", "Canales actualizados.") {
            val updated = api.update(tenant.id, TenantUpdateInput(punchChannels = channels))
            _state.update { it.copy(detail = Slot.Ready(updated)) }
        }
    }

    fun assignPlan(tenant: Tenant, planId: String?) {
        act("plan", "Plan actualizado.") {
            val updated = if (planId == null) api.clearPlan(tenant.id) else api.update(tenant.id, TenantUpdateInput(planId = planId))
            _state.update { it.copy(detail = Slot.Ready(updated)) }
        }
    }

    fun markPaid(tenant: Tenant, payment: TenantPayment) {
        act("payment", "Pago registrado.") {
            api.updatePayment(tenant.id, payment.id, TenantPaymentPatch(status = PAYMENT_PAID, paidAt = Clock.System.now().toString()))
            _state.update { it.copy(payments = Slot.Ready(api.payments(tenant.id))) }
        }
    }

    fun saveClientData(tenant: Tenant, draft: ClientDataDraft, onSaved: () -> Unit = {}) {
        clientDataProblem(draft)?.let { problem ->
            _state.update { it.copy(error = problem, notice = null) }
            return
        }
        val body = clientDataBody(draft, tenant)
        if (body.isEmpty()) {
            _state.update { it.copy(error = "No cambiaste ningún dato del cliente.", notice = null) }
            return
        }
        act("data", "Datos del cliente guardados.") {
            val updated = api.updateData(tenant.id, body)
            _state.update { it.copy(detail = Slot.Ready(updated)) }
            onSaved()
        }
    }

    fun toggleModule(tenant: Tenant, module: TenantModule) {
        val next = moduleNext(tenant.disabledModules, module.id)
        act("module", if (module.id in next) "Módulo «${module.label}» apagado." else "Módulo «${module.label}» activado.") {
            val updated = api.update(tenant.id, TenantUpdateInput(disabledModules = next))
            _state.update { it.copy(detail = Slot.Ready(updated)) }
        }
    }

    fun createPayment(tenant: Tenant, draft: PaymentDraft, onSaved: () -> Unit = {}) {
        paymentDraftProblem(draft)?.let { problem ->
            _state.update { it.copy(error = problem, notice = null) }
            return
        }
        act("payment-create", "Cargo registrado.") {
            api.createPayment(tenant.id, paymentDraftInput(draft))
            _state.update { it.copy(payments = Slot.Ready(api.payments(tenant.id))) }
            onSaved()
        }
    }

    fun savePaymentNotes(tenant: Tenant, payment: TenantPayment, notes: String, onSaved: () -> Unit = {}) {
        paymentNotesProblem(notes)?.let { problem ->
            _state.update { it.copy(error = problem, notice = null) }
            return
        }
        act("payment-notes", "Notas del cargo guardadas.") {
            api.updatePaymentNotes(tenant.id, payment.id, notes)
            _state.update { it.copy(payments = Slot.Ready(api.payments(tenant.id))) }
            onSaved()
        }
    }

    private fun act(key: String, done: String, block: suspend () -> Unit) {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = key, notice = null, error = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(notice = done) }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }
}

/** Clientes de CheckLab: alta, ficha, estado, plan, canales y pagos (solo plataforma). */
@Composable
fun ColumnScope.ClientsContent(vm: ClientsViewModel = koinViewModel()) {
    val me = currentMe() ?: return
    val access = platformAccess(me)
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }

    val created = state.created
    when {
        created != null -> CreatedClientView(
            created = created,
            password = created.temporaryPassword ?: state.createdPassword,
            onView = {
                vm.dismissCreated()
                vm.open(created.tenant.id, access.canViewPlans)
            },
            onBack = vm::dismissCreated,
        )
        state.creating -> CreateClientView(state, vm)
        state.detail !is Slot.Hidden -> ClientDetailView(access, state, vm)
        else -> ClientListView(access, state, onNew = { vm.startCreate(access.canViewPlans) }, onOpen = { vm.open(it, access.canViewPlans) })
    }
}

@Composable
private fun ColumnScope.ClientListView(access: PlatformAccess, state: ClientsState, onNew: () -> Unit, onOpen: (String) -> Unit) {
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    var search by rememberSaveable { mutableStateOf("") }

    when (val tenants = state.tenants) {
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        Slot.Hidden -> Notice("Tu rol no puede ver los clientes de la plataforma.", error = false)
        is Slot.Failed -> Notice(tenants.message)
        is Slot.Ready -> {
            val summary = platformSummary(tenants.value)
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Clientes")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Total", "${summary.clients}", Modifier.weight(1f))
                    Kpi("Activos", "${summary.active}", Modifier.weight(1f), accent = Brand.MintInk)
                    Kpi("Suspendidos", "${summary.suspended}", Modifier.weight(1f), accent = Brand.AmberInk)
                }
                if (access.canManageClients) PrimaryButton("Nuevo cliente", onNew)
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Field(search, { search = it }, "Buscar cliente")
                val query = search.trim().lowercase()
                val shown = tenants.value.filter { t ->
                    query.isEmpty() || t.name.lowercase().contains(query) || t.slug.contains(query)
                }
                if (shown.isEmpty()) Text("No hay clientes que coincidan.", color = Brand.Muted)
                shown.forEach { tenant ->
                    ListRow(
                        title = tenant.name,
                        detail = listOfNotNull(
                            tenant.slug,
                            tenant.plan?.name ?: "Sin plan",
                            "Personas ${tenant.usage.activeUsers}/${tenant.limits.people ?: "sin límite"}",
                            "Relojes ${tenant.usage.clocks}/${tenant.limits.clocks ?: "sin límite"}",
                        ).joinToString(" · "),
                        status = if (tenant.status == TENANT_ACTIVE) "Activo" else "Suspendido",
                        statusColor = if (tenant.status == TENANT_ACTIVE) Brand.MintInk else Brand.AmberInk,
                        statusTint = if (tenant.status == TENANT_ACTIVE) Brand.MintSoft else Brand.AmberSoft,
                        onClick = { onOpen(tenant.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ClientDetailView(access: PlatformAccess, state: ClientsState, vm: ClientsViewModel) {
    LinkButton("← Volver a clientes", vm::close)
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }

    when (val slot = state.detail) {
        Slot.Hidden -> Unit
        Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
        is Slot.Failed -> Notice(slot.message)
        is Slot.Ready -> {
            val tenant = slot.value
            BentoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tenant.name, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("Código de empresa: ${tenant.slug}", color = Brand.Muted, fontSize = 13.sp)
                    }
                    Pill(
                        if (tenant.status == TENANT_ACTIVE) "Activo" else "Suspendido",
                        if (tenant.status == TENANT_ACTIVE) Brand.MintInk else Brand.AmberInk,
                        if (tenant.status == TENANT_ACTIVE) Brand.MintSoft else Brand.AmberSoft,
                    )
                }
                InfoRow("Zona horaria", tenant.timezone)
                InfoRow("Alta", tenant.createdAt.take(10))
                InfoRow("Plan", tenant.plan?.name ?: "Sin plan")
                InfoRow("Personas", usageText(tenant.usage.activeUsers, tenant.limits.people))
                InfoRow("Relojes", usageText(tenant.usage.clocks, tenant.limits.clocks))
                if (overLimit(tenant.usage.activeUsers, tenant.limits.people) || overLimit(tenant.usage.clocks, tenant.limits.clocks)) {
                    Notice("El uso rebasa el límite del plan: se bloquean altas nuevas hasta que baje.", error = false)
                }
                if (access.canManageClients) {
                    var confirmStatus by rememberSaveable(tenant.id) { mutableStateOf(false) }
                    if (confirmStatus) {
                        Text(
                            if (tenant.status == TENANT_ACTIVE) {
                                "¿Suspender ${tenant.name}? Su personal no podrá entrar y las sesiones abiertas se cortan."
                            } else {
                                "¿Reactivar ${tenant.name}? Su personal podrá entrar de nuevo."
                            },
                            fontSize = 13.sp,
                            color = Brand.Ink,
                        )
                        ButtonPair(
                            primary = if (tenant.status == TENANT_ACTIVE) "Sí, suspender" else "Sí, reactivar",
                            onPrimary = {
                                confirmStatus = false
                                vm.setStatus(tenant, if (tenant.status == TENANT_ACTIVE) TENANT_SUSPENDED else TENANT_ACTIVE)
                            },
                            secondary = "Cancelar",
                            onSecondary = { confirmStatus = false },
                            busy = state.busy != null,
                        )
                    } else {
                        SecondaryButton(
                            if (tenant.status == TENANT_ACTIVE) "Suspender cliente" else "Reactivar cliente",
                            { confirmStatus = true },
                        )
                    }
                }
            }

            ClientDataCard(access, tenant, state, vm)
            ClientPlanCard(access, tenant, state, vm)
            ClientModulesCard(access, tenant, state, vm)
            ClientChannelsCard(access, tenant, state, vm)
            ClientPaymentsCard(access, tenant, state, vm)
        }
    }
}

@Composable
private fun ColumnScope.ClientPlanCard(access: PlatformAccess, tenant: Tenant, state: ClientsState, vm: ClientsViewModel) {
    var choosing by rememberSaveable(tenant.id) { mutableStateOf(false) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Plan contratado")
        InfoRow("Plan", tenant.plan?.name ?: "Sin plan")
        InfoRow("Precio mensual", planPrice(tenant.plan?.monthlyPrice)?.let { money(it) } ?: "Por definir")
        InfoRow("Límite de personas", tenant.limits.people?.toString() ?: "Sin límite")
        InfoRow("Límite de relojes", tenant.limits.clocks?.toString() ?: "Sin límite")
        if (access.canManageClients && access.canViewPlans) {
            if (!choosing) {
                LinkButton("Cambiar plan", { choosing = true })
            } else {
                when (val plans = state.plans) {
                    Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
                    Slot.Hidden -> Unit
                    is Slot.Failed -> Notice(plans.message)
                    is Slot.Ready -> {
                        ListRow(
                            title = "Sin plan",
                            detail = "El cliente queda sin límites ni precio.",
                            status = if (tenant.plan == null) "Actual" else null,
                            statusColor = Brand.MintInk,
                            statusTint = Brand.MintSoft,
                            onClick = { choosing = false; vm.assignPlan(tenant, null) },
                        )
                        plans.value.forEach { plan ->
                            ListRow(
                                title = plan.name,
                                detail = "${plan.employeeLimit} personas · ${plan.clockLimit} relojes · " +
                                    (planPrice(plan.monthlyPrice)?.let { money(it) } ?: "por definir"),
                                status = if (tenant.planId == plan.id) "Actual" else "Elegir",
                                statusColor = if (tenant.planId == plan.id) Brand.MintInk else Brand.Navy,
                                statusTint = if (tenant.planId == plan.id) Brand.MintSoft else Brand.Paper,
                                onClick = { choosing = false; vm.assignPlan(tenant, plan.id) },
                            )
                        }
                    }
                }
                LinkButton("Cancelar", { choosing = false })
            }
        }
    }
}

@Composable
private fun ColumnScope.ClientChannelsCard(access: PlatformAccess, tenant: Tenant, state: ClientsState, vm: ClientsViewModel) {
    val channels = tenantChannels(tenant)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Canales de checada")
        Text("Por dónde puede checar el personal de este cliente.", color = Brand.Muted, fontSize = 12.sp)
        PUNCH_CHANNELS.forEach { channel ->
            val on = channel in channels
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(channelLabel(channel), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(channelHint(channel), color = Brand.Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = on,
                    onCheckedChange = {
                        val next = channelNext(channels, channel)
                        if (next.isNotEmpty()) vm.saveChannels(tenant, next)
                    },
                    enabled = access.canManageClients && !(on && channels.size == 1) && state.busy == null,
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk),
                )
            }
        }
        if (channels.size == 1) Text("Debe quedar al menos un canal de checada.", color = Brand.AmberInk, fontSize = 12.sp)
    }
}

@Composable
private fun ColumnScope.ClientPaymentsCard(access: PlatformAccess, tenant: Tenant, state: ClientsState, vm: ClientsViewModel) {
    val today = tenantToday(tenant.timezone).toString()
    var creating by rememberSaveable(tenant.id) { mutableStateOf(false) }
    var notesFor by rememberSaveable(tenant.id) { mutableStateOf<String?>(null) }

    if (creating) PaymentForm(tenant, state, vm, today, onClose = { creating = false })

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Pagos")
        when (val payments = state.payments) {
            Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
            Slot.Hidden -> Unit
            is Slot.Failed -> Notice(payments.message)
            is Slot.Ready -> {
                val data = payments.value
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Pagado", money(data.summary.paid), Modifier.weight(1f), accent = Brand.MintInk)
                    Kpi("Por cobrar", money(data.summary.pending), Modifier.weight(1f), accent = Brand.AmberInk)
                    Kpi("Vencido", money(overdueTotal(data, today)), Modifier.weight(1f), accent = Brand.Rose)
                }
                if (data.rows.isEmpty()) Text("Aún no hay cargos ni pagos.", color = Brand.Muted)
                data.rows.forEach { payment ->
                    key(payment.id) {
                        val display = paymentDisplayStatus(payment, today)
                        Text(
                            "${payment.concept} · ${payment.period} · ${money(payment.amount)}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Text(
                            "Vence ${payment.dueDate.take(10)}" + (payment.paidAt?.let { " · pagado ${it.take(10)}" } ?: ""),
                            color = Brand.Muted,
                            fontSize = 12.sp,
                        )
                        payment.notes?.takeIf { it.isNotBlank() }?.let { Text("Nota: $it", fontSize = 12.sp, color = Brand.Muted) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(paymentStatusLabel(display), paymentStatusColor(display), paymentStatusTint(display))
                            if (access.canManageClients) {
                                if (payment.status != PAYMENT_PAID && payment.status != PAYMENT_CANCELLED) {
                                    LinkButton("Registrar pago", { vm.markPaid(tenant, payment) })
                                }
                                LinkButton(
                                    if (notesFor == payment.id) "Cancelar nota" else "Editar nota",
                                    { notesFor = if (notesFor == payment.id) null else payment.id },
                                )
                            }
                        }
                        if (notesFor == payment.id) {
                            var notes by rememberSaveable(payment.id) { mutableStateOf(payment.notes.orEmpty()) }
                            Field(notes, { notes = it }, "Nota del cargo")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryButton(
                                    "Guardar nota",
                                    { vm.savePaymentNotes(tenant, payment, notes) { notesFor = null } },
                                    Modifier.weight(1f),
                                    busy = state.busy == "payment-notes",
                                )
                                LinkButton("Cancelar", { notesFor = null }, Modifier.align(Alignment.CenterVertically))
                            }
                        }
                    }
                }
                if (access.canManageClients && !creating) PrimaryButton("Registrar cargo", { creating = true })
            }
        }
    }
}

@Composable
private fun ColumnScope.PaymentForm(tenant: Tenant, state: ClientsState, vm: ClientsViewModel, today: String, onClose: () -> Unit) {
    var draft by remember { mutableStateOf(paymentDraft(today)) }
    val problem = paymentDraftProblem(draft)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Nuevo cargo")
        Text("Cargos y pagos son manuales: no hay pasarela de cobro.", color = Brand.Muted, fontSize = 12.sp)
        Field(draft.concept, { draft = draft.copy(concept = it) }, "Concepto")
        Field(
            draft.period,
            { draft = draft.copy(period = it.filter { char -> char.isDigit() || char == '-' }) },
            "Periodo (AAAA-MM)",
        )
        Field(
            draft.amount,
            { draft = draft.copy(amount = it.filter { char -> char.isDigit() || char == '.' || char == ',' }) },
            "Monto (MXN)",
            keyboardType = KeyboardType.Decimal,
        )
        DateField("Vence", draft.dueDate, { draft = draft.copy(dueDate = it) })
        Field(draft.notes, { draft = draft.copy(notes = it) }, "Notas (opcional)")
        if (draft.amount.isNotBlank()) problem?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                "Registrar cargo",
                { vm.createPayment(tenant, draft, onSaved = onClose) },
                Modifier.weight(1f),
                busy = state.busy == "payment-create",
                enabled = problem == null,
            )
            LinkButton("Cancelar", onClose, Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun ColumnScope.ClientDataCard(access: PlatformAccess, tenant: Tenant, state: ClientsState, vm: ClientsViewModel) {
    var editing by rememberSaveable(tenant.id) { mutableStateOf(false) }
    if (editing) {
        ClientDataForm(tenant, state, vm, onClose = { editing = false })
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Datos y marca")
        InfoRow("Nombre", tenant.name)
        InfoRow("Código de empresa", tenant.slug)
        InfoRow("Zona horaria", tenant.timezone)
        InfoRow("Remitente propio", tenant.emailFrom ?: "El de CheckLab")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Color de marca", color = Brand.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            brandColorOf(tenant.brandColor)?.let { color ->
                Box(Modifier.size(14.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
            }
            Text(tenant.brandColor ?: "Marca CheckLab", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        InfoRow("Logo", if (tenant.logoDataUrl.isNullOrBlank()) "Sin logo (marca CheckLab)" else "Logo del cliente cargado")
        if (access.canManageClients) {
            LinkButton("Editar datos y marca", { editing = true })
            Text("El logo se edita por API como data URL; la app lo muestra en solo lectura.", color = Brand.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ColumnScope.ClientDataForm(tenant: Tenant, state: ClientsState, vm: ClientsViewModel, onClose: () -> Unit) {
    var draft by remember(tenant.updatedAt) { mutableStateOf(tenant.toDataDraft()) }
    val zones = if (tenant.timezone in MX_TIMEZONES) MX_TIMEZONES else listOf(tenant.timezone) + MX_TIMEZONES
    val tzIndex = zones.indexOf(draft.timezone).coerceAtLeast(0)
    val problem = clientDataProblem(draft)
    val changed = clientDataChanged(draft, tenant)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Editar datos y marca")
        Field(draft.name, { draft = draft.copy(name = it) }, "Nombre del cliente")
        Field(
            draft.slug,
            { draft = draft.copy(slug = it.lowercase().filter { char -> char.isLetterOrDigit() || char == '-' }) },
            "Código de empresa",
        )
        Text(
            if (draft.slug.trim() != tenant.slug) {
                "La dirección actual (${tenant.slug}) dejará de funcionar de inmediato. Avisa al cliente: sus enlaces guardados ya no abrirán."
            } else {
                "Su personal entra a la app con el código ${tenant.slug}."
            },
            color = if (draft.slug.trim() != tenant.slug) Brand.AmberInk else Brand.Muted,
            fontSize = 12.sp,
        )
        Text("Zona horaria", color = Brand.Muted, fontSize = 12.sp)
        PillTabs(
            zones.map { it.substringAfterLast('/').replace('_', ' ') },
            tzIndex,
            { draft = draft.copy(timezone = zones[it]) },
        )
        Field(draft.emailFrom, { draft = draft.copy(emailFrom = it) }, "Remitente propio (opcional)", keyboardType = KeyboardType.Email)
        Text("Vacío = los correos salen con el remitente de CheckLab.", color = Brand.Muted, fontSize = 12.sp)
        Field(
            draft.brandColor,
            { draft = draft.copy(brandColor = it.filter { char -> char == '#' || char.isLetterOrDigit() }) },
            "Color de marca #RRGGBB (opcional)",
        )
        Text(
            "Vacío = la marca CheckLab. El logo se sube por API como data URL; la app no permite elegir imagen.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        if (changed) problem?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                "Guardar datos",
                { vm.saveClientData(tenant, draft) { onClose() } },
                Modifier.weight(1f),
                busy = state.busy == "data",
                enabled = changed && problem == null,
            )
            LinkButton("Cancelar", onClose, Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun ColumnScope.ClientModulesCard(access: PlatformAccess, tenant: Tenant, state: ClientsState, vm: ClientsViewModel) {
    val disabled = tenant.disabledModules
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Módulos habilitados")
        Text("Apagar un módulo lo quita del menú de este cliente; los datos no se borran.", color = Brand.Muted, fontSize = 12.sp)
        TENANT_MODULE_GROUPS.forEach { group ->
            Text(group.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Brand.Muted)
            TENANT_MODULES.filter { it.group == group }.forEach { module ->
                val on = !isModuleDisabled(disabled, module.id)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(module.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(module.description, color = Brand.Muted, fontSize = 12.sp)
                    }
                    Text(
                        if (on) "Activo" else "Apagado",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (on) Brand.MintInk else Brand.AmberInk,
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = on,
                        onCheckedChange = { vm.toggleModule(tenant, module) },
                        enabled = access.canManageClients && state.busy == null,
                        colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk),
                    )
                }
            }
        }
        Text("${activeModuleCount(disabled)} de ${TENANT_MODULES.size} módulos activos.", color = Brand.Muted, fontSize = 12.sp)
    }
}

/** Color de marca `#RRGGBB` del muestrario; `null` si no es válido. */
private fun brandColorOf(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6) return null
    val value = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or value)
}

@Composable
private fun ColumnScope.CreateClientView(state: ClientsState, vm: ClientsViewModel) {
    LinkButton("← Cancelar", vm::cancelCreate)
    state.error?.let { Notice(it) }

    var draft by remember { mutableStateOf(TenantDraft(adminPassword = generateInitialPassword())) }
    var slugTouched by remember { mutableStateOf(false) }
    var usernameTouched by remember { mutableStateOf(false) }
    val problem = tenantDraftProblem(draft)

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("1 · Empresa")
        Field(draft.name, {
            draft = draft.copy(name = it, slug = if (slugTouched) draft.slug else slugify(it))
        }, "Nombre del cliente")
        Field(draft.slug, {
            slugTouched = true
            draft = draft.copy(slug = it.lowercase().filter { char -> char.isLetterOrDigit() || char == '-' })
        }, "Código de empresa (dirección de entrada)")
        Text(
            if (isValidSlug(draft.slug)) "Su personal entra a la app con el código ${draft.slug}." else "Minúsculas, números y guiones; no puede ser una palabra reservada.",
            color = if (isValidSlug(draft.slug)) Brand.MintInk else Brand.Muted,
            fontSize = 12.sp,
        )
        Text("Zona horaria", color = Brand.Muted, fontSize = 12.sp)
        val tzIndex = MX_TIMEZONES.indexOf(draft.timezone).coerceAtLeast(0)
        PillTabs(
            MX_TIMEZONES.map { it.substringAfterLast('/').replace('_', ' ') },
            tzIndex,
            { draft = draft.copy(timezone = MX_TIMEZONES[it]) },
        )
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("2 · Plan")
        when (val plans = state.plans) {
            Slot.Loading -> CardSkeleton(Modifier.fillMaxWidth())
            Slot.Hidden -> Text("Tu rol no puede consultar el catálogo de planes.", color = Brand.Muted)
            is Slot.Failed -> Notice(plans.message)
            is Slot.Ready -> {
                ListRow(
                    title = "Sin plan",
                    detail = "Sin límites ni precio; se puede asignar después.",
                    status = if (draft.planId == null) "Elegido" else null,
                    statusColor = Brand.MintInk,
                    statusTint = Brand.MintSoft,
                    onClick = { draft = draft.copy(planId = null) },
                )
                plans.value.forEach { plan ->
                    ListRow(
                        title = plan.name,
                        detail = "${plan.employeeLimit} personas · ${plan.clockLimit} relojes · " +
                            (planPrice(plan.monthlyPrice)?.let { money(it) } ?: "por definir"),
                        status = if (draft.planId == plan.id) "Elegido" else null,
                        statusColor = Brand.MintInk,
                        statusTint = Brand.MintSoft,
                        onClick = { draft = draft.copy(planId = plan.id) },
                    )
                }
            }
        }
        Field(
            draft.employeeLimit,
            { draft = draft.copy(employeeLimit = it.filter(Char::isDigit)) },
            "Límite de personas propio (opcional)",
            keyboardType = KeyboardType.Number,
        )
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("3 · Canales de checada")
        Text("Mínimo uno. Se pueden cambiar después en la ficha.", color = Brand.Muted, fontSize = 12.sp)
        PUNCH_CHANNELS.forEach { channel ->
            val on = channel in draft.punchChannels
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(channelLabel(channel), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(channelHint(channel), color = Brand.Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = on,
                    onCheckedChange = {
                        val next = channelNext(draft.punchChannels, channel)
                        if (next.isNotEmpty()) draft = draft.copy(punchChannels = next)
                    },
                    enabled = !(on && draft.punchChannels.size == 1),
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk),
                )
            }
        }
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("4 · Administrador del cliente")
        Field(draft.adminName, {
            draft = draft.copy(adminName = it, adminUsername = if (usernameTouched) draft.adminUsername else usernameFrom(it))
        }, "Nombre del administrador")
        Field(draft.adminUsername, {
            usernameTouched = true
            draft = draft.copy(adminUsername = it.lowercase().filter { char -> char.isLetterOrDigit() || char == '.' || char == '_' })
        }, "Usuario")
        Field(draft.adminEmail, { draft = draft.copy(adminEmail = it) }, "Correo (opcional)", keyboardType = KeyboardType.Email)
        Field(draft.adminPassword, { draft = draft.copy(adminPassword = it) }, "Contraseña inicial (mín. 12)")
        Text("Se cambia al primer ingreso. Sin contraseña, el API genera una provisional.", color = Brand.Muted, fontSize = 12.sp)
        LinkButton("Generar otra contraseña", { draft = draft.copy(adminPassword = generateInitialPassword()) })
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Resumen")
        InfoRow("Cliente", draft.name.ifBlank { "—" })
        InfoRow("Código de empresa", draft.slug.ifBlank { "—" })
        InfoRow("Zona horaria", draft.timezone.substringAfterLast('/').replace('_', ' '))
        val planName = when (val plans = state.plans) {
            is Slot.Ready -> plans.value.firstOrNull { it.id == draft.planId }?.name ?: "Sin plan"
            else -> "Sin plan"
        }
        InfoRow("Plan", planName)
        InfoRow("Canales", draft.punchChannels.joinToString(" · ") { channelLabel(it) })
        InfoRow("Administrador", draft.adminName.ifBlank { "—" })
        problem?.let { if (draft.name.isNotBlank() || draft.adminName.isNotBlank() || draft.slug.isNotBlank()) Notice(it) }
        PrimaryButton(
            "Crear cliente",
            { vm.create(tenantDraftInput(draft)) },
            busy = state.busy == "create",
            enabled = problem == null,
        )
    }
}

@Composable
private fun ColumnScope.CreatedClientView(created: TenantCreated, password: String?, onView: () -> Unit, onBack: () -> Unit) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Cliente creado")
        Text(created.tenant.name, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text("Código de empresa: ${created.tenant.slug}", color = Brand.Muted, fontSize = 13.sp)
        Text("Estos accesos se muestran una sola vez. Compártelos con el administrador del cliente.", color = Brand.AmberInk, fontSize = 12.sp)
        InfoRow("Entrada en la app", "Código ${created.tenant.slug}")
        InfoRow("Usuario", created.admin.username)
        if (!password.isNullOrBlank()) InfoRow("Contraseña inicial", password)
        InfoRow(
            "Correo de bienvenida",
            created.welcomeEmail ?: "No se envió (el administrador no tiene correo)",
        )
        InfoRow("Catálogos plantilla", "${created.catalogs.removalCategories} motivos · ${created.catalogs.documentTypes} documentos")
        PrimaryButton("Ver cliente", onView)
        SecondaryButton("Volver a clientes", onBack)
    }
}

fun paymentStatusColor(status: String): androidx.compose.ui.graphics.Color = when (status) {
    PAYMENT_PAID -> Brand.MintInk
    PAYMENT_OVERDUE -> Brand.Rose
    PAYMENT_CANCELLED -> Brand.Muted
    else -> Brand.AmberInk
}

fun paymentStatusTint(status: String): androidx.compose.ui.graphics.Color = when (status) {
    PAYMENT_PAID -> Brand.MintSoft
    PAYMENT_OVERDUE -> Brand.RoseSoft
    PAYMENT_CANCELLED -> Brand.Paper
    else -> Brand.AmberSoft
}
