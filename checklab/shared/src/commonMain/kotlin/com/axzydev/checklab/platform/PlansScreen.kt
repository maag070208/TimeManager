package com.axzydev.checklab.platform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.home.Slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class PlansState(
    val plans: Slot<List<Plan>> = Slot.Loading,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
)

/** Catálogo de planes: alta, edición y baja lógica (los clientes conservan su plan). */
class PlansViewModel(private val api: PlansApi) : ViewModel() {
    private val _state = MutableStateFlow(PlansState())
    val state: StateFlow<PlansState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val result = try {
                Slot.Ready(api.list(includeInactive = true))
            } catch (e: ApiException) {
                Slot.Failed(e.message)
            }
            _state.update { it.copy(plans = result) }
        }
    }

    fun save(editing: Plan?, draft: PlanDraft, onSaved: () -> Unit) {
        planDraftProblem(draft)?.let { problem ->
            _state.update { it.copy(error = problem, notice = null) }
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                if (editing == null) api.create(planDraftCreate(draft)) else api.update(editing.id, planDraftUpdate(draft))
                _state.update { it.copy(notice = if (editing == null) "Plan creado." else "Plan actualizado.") }
                onSaved()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Baja lógica (`DELETE`) o reactivación (`active = true`). */
    fun setActive(plan: Plan, active: Boolean) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                if (active) api.update(plan.id, PlanUpdateInput(active = true)) else api.deactivate(plan.id)
                _state.update { it.copy(notice = if (active) "Plan reactivado." else "Plan dado de baja; sus clientes lo conservan.") }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}

/** Catálogo de planes del SaaS: límites y precio mensual de lista (solo plataforma). */
@Composable
fun ColumnScope.PlansContent(vm: PlansViewModel = koinViewModel()) {
    val me = currentMe() ?: return
    val access = platformAccess(me)
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }

    var filter by rememberSaveable { mutableStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var confirmBaja by rememberSaveable { mutableStateOf<String?>(null) }

    if (creating || editing != null) {
        val plan = (state.plans as? Slot.Ready<List<Plan>>)?.value?.firstOrNull { it.id == editing }
        PlanForm(
            plan = plan,
            busy = state.busy,
            error = state.error,
            onCancel = { creating = false; editing = null },
            onSave = { draft -> vm.save(plan, draft) { creating = false; editing = null } },
        )
        return
    }

    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }

    when (val plans = state.plans) {
        Slot.Loading -> {
            CardSkeleton(Modifier.fillMaxWidth())
            CardSkeleton(Modifier.fillMaxWidth())
        }
        Slot.Hidden -> Unit
        is Slot.Failed -> Notice(plans.message)
        is Slot.Ready -> {
            val all = plans.value
            PillTabs(listOf("Todos", "Activos", "Bajas"), filter, { filter = it })
            val shown = all.filter { plan ->
                when (filter) {
                    1 -> plan.active
                    2 -> !plan.active
                    else -> true
                }
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Catálogo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Planes", "${all.size}", Modifier.weight(1f))
                    Kpi("Activos", "${all.count { it.active }}", Modifier.weight(1f), accent = Brand.MintInk)
                    Kpi("Bajas", "${all.count { !it.active }}", Modifier.weight(1f), accent = Brand.AmberInk)
                }
                if (access.canManagePlans) {
                    PrimaryButton("Nuevo plan", { creating = true })
                }
            }
            if (shown.isEmpty()) {
                BentoCard(Modifier.fillMaxWidth()) { Text("No hay planes en este filtro.", color = Brand.Muted) }
            }
            shown.forEach { plan ->
                BentoCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(plan.name, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            Text(plan.key, color = Brand.Muted, fontSize = 12.sp)
                        }
                        Pill(
                            if (plan.active) "Disponible" else "Baja",
                            if (plan.active) Brand.MintInk else Brand.AmberInk,
                            if (plan.active) Brand.MintSoft else Brand.AmberSoft,
                        )
                    }
                    InfoRow("Personas incluidas", "${plan.employeeLimit}")
                    InfoRow("Relojes incluidos", "${plan.clockLimit}")
                    InfoRow("Precio mensual", planPrice(plan.monthlyPrice)?.let { money(it) } ?: "Por definir")
                    if (access.canManagePlans) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinkButton("Editar", { editing = plan.id })
                            if (plan.active) {
                                LinkButton("Dar de baja", { confirmBaja = plan.id })
                            } else {
                                LinkButton("Reactivar", { vm.setActive(plan, active = true) })
                            }
                        }
                    }
                    if (confirmBaja == plan.id) {
                        Text(
                            "¿Dar de baja ${plan.name}? Deja de ofrecerse a clientes nuevos; los que ya lo tienen lo conservan.",
                            fontSize = 13.sp,
                            color = Brand.Ink,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinkButton("Cancelar", { confirmBaja = null })
                            LinkButton("Sí, dar de baja", { confirmBaja = null; vm.setActive(plan, active = false) })
                        }
                    }
                }
            }
            if (all.isEmpty()) {
                BentoCard(Modifier.fillMaxWidth()) {
                    Text("Aún no hay planes en el catálogo.", color = Brand.Muted)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PlanForm(plan: Plan?, busy: Boolean, error: String?, onCancel: () -> Unit, onSave: (PlanDraft) -> Unit) {
    var draft by remember(plan) { mutableStateOf(plan?.toDraft() ?: PlanDraft()) }
    val problem = planDraftProblem(draft)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow(if (plan == null) "Nuevo plan" else "Editar plan")
        error?.let { Notice(it) }
        Field(draft.name, { draft = draft.copy(name = it) }, "Nombre del plan")
        Field(
            draft.employeeLimit,
            { draft = draft.copy(employeeLimit = it.filter(Char::isDigit)) },
            "Personas incluidas",
            keyboardType = KeyboardType.Number,
        )
        Field(
            draft.clockLimit,
            { draft = draft.copy(clockLimit = it.filter(Char::isDigit)) },
            "Relojes incluidos",
            keyboardType = KeyboardType.Number,
        )
        Field(
            draft.monthlyPrice,
            { draft = draft.copy(monthlyPrice = it.filter { char -> char.isDigit() || char == '.' }) },
            "Precio mensual (MXN, opcional)",
            keyboardType = KeyboardType.Number,
        )
        Text(
            "El precio es de lista: el cobro va por fuera. Sin precio queda «por definir».",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        if (problem != null && (draft.name.isNotBlank() || draft.employeeLimit.isNotBlank() || draft.clockLimit.isNotBlank())) {
            Notice(problem)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
                if (plan == null) "Crear plan" else "Guardar cambios",
                { onSave(draft) },
                Modifier.weight(1f),
                busy = busy,
                enabled = problem == null,
            )
            LinkButton("Cancelar", onCancel, Modifier.align(Alignment.CenterVertically))
        }
    }
}
