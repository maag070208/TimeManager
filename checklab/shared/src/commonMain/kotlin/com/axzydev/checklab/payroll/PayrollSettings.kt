package com.axzydev.checklab.payroll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.home.Slot
import com.axzydev.checklab.navigation.Avatar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

// ── Configuración de nómina (misma ficha que la web) ──────────────────────

@Serializable
data class PayrollIsrBracket(val lower: Double = 0.0, val fixed: Double = 0.0, val rate: Double = 0.0)

@Serializable
data class PayrollImssRate(
    val key: String = "",
    val label: String = "",
    val workerPct: Double = 0.0,
    val employerPct: Double = 0.0,
)

/** `PayrollSettingsUpdateDto` del API: todos los parámetros fiscales y de prestaciones. */
@Serializable
data class PayrollSettings(
    val currency: String = "MXN",
    val defaultDailySalary: Double? = null,
    val sbcDaily: Double? = null,
    val umaDaily: Double? = null,
    val overtimeHourlyDivisor: Int = 8,
    val overtimeDoubleHoursPerWeek: Int = 9,
    val overtimeDoubleMultiplier: Double = 2.0,
    val overtimeTripleMultiplier: Double = 3.0,
    val aguinaldoDays: Int = 15,
    val aguinaldoExemptUmas: Double = 30.0,
    val vacationPremiumPct: Double = 25.0,
    val primaVacacionalExemptUmas: Double = 15.0,
    val valesMonthly: Double? = null,
    val valesExemptMonthly: Double? = null,
    val fondoAhorroPct: Double? = null,
    val fondoAhorroCapMonthly: Double? = null,
    val fondoAhorroExemptMonthly: Double? = null,
    val ptuRatePct: Double = 10.0,
    val isrEnabled: Boolean = false,
    val isrBrackets: List<PayrollIsrBracket>? = null,
    val isrSubsidyMonthly: Double? = null,
    val imssEnabled: Boolean = false,
    val imssRates: List<PayrollImssRate>? = null,
    val primaAntiguedadDaysPerYear: Int = 12,
    val primaAntiguedadCapDaily: Double? = null,
    val severanceMonths: Double = 3.0,
    val severanceDaysPerYear: Int = 20,
)

@Serializable
data class PayrollCalculate(
    val periodStart: String,
    val periodEnd: String,
    val daysWorked: Int? = null,
    val dailySalary: Double? = null,
    val overtimeDoubleHours: Double? = null,
    val overtimeTripleHours: Double? = null,
    val includeAguinaldo: Boolean? = null,
    val daysWorkedYear: Int? = null,
)

@Serializable
data class PayrollConcept(
    val key: String = "",
    val label: String = "",
    val kind: String = "",
    val amount: Double = 0.0,
    val taxable: Double = 0.0,
    val exempt: Double = 0.0,
)

@Serializable
data class PayrollCalculation(
    val currency: String = "MXN",
    val periodDays: Int = 0,
    val dailySalary: Double = 0.0,
    val hourlySalary: Double = 0.0,
    val perceptions: Double = 0.0,
    val exempt: Double = 0.0,
    val taxable: Double = 0.0,
    val isr: Double = 0.0,
    val imssWorker: Double = 0.0,
    val imssEmployer: Double = 0.0,
    val net: Double = 0.0,
    val employerCost: Double = 0.0,
    val warnings: List<String> = emptyList(),
    val concepts: List<PayrollConcept> = emptyList(),
)

data class PayrollSettingsState(
    val settings: Slot<PayrollSettings> = Slot.Loading,
    val draft: PayrollSettings? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
    val calc: PayrollCalculation? = null,
    val calcBusy: Boolean = false,
    val calcError: String? = null,
)

class PayrollSettingsViewModel(private val api: PayrollApi) : ViewModel() {
    private val _state = MutableStateFlow(PayrollSettingsState())
    val state: StateFlow<PayrollSettingsState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(settings = Slot.Loading, error = null) }
        viewModelScope.launch {
            try {
                val settings = api.settings()
                _state.update { it.copy(settings = Slot.Ready(settings), draft = settings) }
            } catch (e: ApiException) {
                _state.update { it.copy(settings = Slot.Failed(e.message)) }
            }
        }
    }

    fun edit(transform: (PayrollSettings) -> PayrollSettings) {
        _state.update { it.copy(draft = it.draft?.let(transform), notice = null) }
    }

    fun save() {
        val draft = _state.value.draft ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, notice = null, error = null) }
        viewModelScope.launch {
            try {
                val saved = api.updateSettings(draft)
                _state.update { it.copy(busy = false, draft = saved, settings = Slot.Ready(saved), notice = "Configuración de nómina guardada.") }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun calculate(daysWorked: Int, overtimeDoubleHours: Double, includeAguinaldo: Boolean) {
        val today = todayKey()
        _state.update { it.copy(calcBusy = true, calc = null, calcError = null) }
        viewModelScope.launch {
            try {
                val result = api.calculate(
                    PayrollCalculate(
                        periodStart = today,
                        periodEnd = today,
                        daysWorked = daysWorked,
                        overtimeDoubleHours = overtimeDoubleHours,
                        includeAguinaldo = includeAguinaldo,
                        daysWorkedYear = 365,
                    ),
                )
                _state.update { it.copy(calcBusy = false, calc = result) }
            } catch (e: ApiException) {
                _state.update { it.copy(calcBusy = false, calcError = e.message) }
            }
        }
    }
}

private fun todayKey(): String = com.axzydev.checklab.core.time.tenantToday(null).toString()

@Composable
fun ColumnScope.PayrollSettingsContent(canManage: Boolean, vm: PayrollSettingsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    when (val slot = state.settings) {
        Slot.Hidden -> Unit
        Slot.Loading -> {
            com.axzydev.checklab.design.CardSkeleton(Modifier.fillMaxWidth())
            com.axzydev.checklab.design.CardSkeleton(Modifier.fillMaxWidth())
        }
        is Slot.Failed -> Notice(slot.message)
        is Slot.Ready -> {
            val draft = state.draft ?: slot.value
            val hour = (draft.defaultDailySalary ?: 0.0) / draft.overtimeHourlyDivisor.coerceAtLeast(1)
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Configuración de nómina")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Salario diario", draft.defaultDailySalary?.let(::money) ?: "—", Modifier.weight(1f))
                    Kpi("Hora", if (hour > 0) money(hour) else "—", Modifier.weight(1f))
                }
                InfoRow("Semana de 6 días", money((draft.defaultDailySalary ?: 0.0) * 6))
                InfoRow("Tope de horas dobles", "${draft.overtimeDoubleHoursPerWeek} h/semana")
                InfoRow("ISR", if (draft.isrEnabled) "Activo" else "Inactivo")
                InfoRow("IMSS", if (draft.imssEnabled) "Activo" else "Inactivo")
                if (!canManage) Text("Puedes consultar la configuración; cambiarla requiere el permiso de cierre de nómina.", color = Brand.Muted, fontSize = 12.sp)
            }
            if (canManage) {
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Salario y jornada")
                    NumberField("Salario diario (MXN)", draft.defaultDailySalary) { v -> vm.edit { it.copy(defaultDailySalary = v) } }
                    NumberField("SBC diario (opcional)", draft.sbcDaily) { v -> vm.edit { it.copy(sbcDaily = v) } }
                    NumberField("UMA diaria (opcional)", draft.umaDaily) { v -> vm.edit { it.copy(umaDaily = v) } }
                    IntField("Horas base del día", draft.overtimeHourlyDivisor) { v -> vm.edit { it.copy(overtimeHourlyDivisor = v) } }
                }
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Horas extra")
                    IntField("Tope de horas dobles por semana", draft.overtimeDoubleHoursPerWeek) { v -> vm.edit { it.copy(overtimeDoubleHoursPerWeek = v) } }
                    NumberField("Multiplicador doble", draft.overtimeDoubleMultiplier) { v -> vm.edit { it.copy(overtimeDoubleMultiplier = v ?: 2.0) } }
                    NumberField("Multiplicador triple", draft.overtimeTripleMultiplier) { v -> vm.edit { it.copy(overtimeTripleMultiplier = v ?: 3.0) } }
                    Text("El excedente del tope se paga con el multiplicador triple.", color = Brand.Muted, fontSize = 12.sp)
                }
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Prestaciones")
                    IntField("Días de aguinaldo", draft.aguinaldoDays) { v -> vm.edit { it.copy(aguinaldoDays = v) } }
                    NumberField("Aguinaldo exento (UMA)", draft.aguinaldoExemptUmas) { v -> vm.edit { it.copy(aguinaldoExemptUmas = v ?: 0.0) } }
                    NumberField("Prima vacacional (%)", draft.vacationPremiumPct) { v -> vm.edit { it.copy(vacationPremiumPct = v ?: 0.0) } }
                    NumberField("Prima vacacional exenta (UMA)", draft.primaVacacionalExemptUmas) { v -> vm.edit { it.copy(primaVacacionalExemptUmas = v ?: 0.0) } }
                    NumberField("Vales mensuales", draft.valesMonthly) { v -> vm.edit { it.copy(valesMonthly = v) } }
                    NumberField("Vales exentos", draft.valesExemptMonthly) { v -> vm.edit { it.copy(valesExemptMonthly = v) } }
                    NumberField("Fondo de ahorro (%)", draft.fondoAhorroPct) { v -> vm.edit { it.copy(fondoAhorroPct = v) } }
                    NumberField("Tope fondo mensual", draft.fondoAhorroCapMonthly) { v -> vm.edit { it.copy(fondoAhorroCapMonthly = v) } }
                    NumberField("Fondo exento", draft.fondoAhorroExemptMonthly) { v -> vm.edit { it.copy(fondoAhorroExemptMonthly = v) } }
                    NumberField("PTU (%)", draft.ptuRatePct) { v -> vm.edit { it.copy(ptuRatePct = v ?: 0.0) } }
                }
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Finiquito")
                    IntField("Prima de antigüedad días/año", draft.primaAntiguedadDaysPerYear) { v -> vm.edit { it.copy(primaAntiguedadDaysPerYear = v) } }
                    NumberField("Tope prima de antigüedad", draft.primaAntiguedadCapDaily) { v -> vm.edit { it.copy(primaAntiguedadCapDaily = v) } }
                    NumberField("Meses de indemnización", draft.severanceMonths) { v -> vm.edit { it.copy(severanceMonths = v ?: 0.0) } }
                    IntField("Días/año de indemnización", draft.severanceDaysPerYear) { v -> vm.edit { it.copy(severanceDaysPerYear = v) } }
                }
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("ISR e IMSS")
                    ToggleRow("Calcular ISR", draft.isrEnabled) { v -> vm.edit { it.copy(isrEnabled = v) } }
                    NumberField("Subsidio al empleo mensual", draft.isrSubsidyMonthly) { v -> vm.edit { it.copy(isrSubsidyMonthly = v) } }
                    ToggleRow("Calcular IMSS", draft.imssEnabled) { v -> vm.edit { it.copy(imssEnabled = v) } }
                    JsonField(
                        "Tarifa ISR mensual (JSON: lower, fixed, rate)",
                        draft.isrBrackets,
                        PayrollIsrBracket.serializer(),
                    ) { v -> vm.edit { it.copy(isrBrackets = v) } }
                    JsonField(
                        "Cuotas IMSS (JSON: key, label, workerPct, employerPct)",
                        draft.imssRates,
                        PayrollImssRate.serializer(),
                    ) { v -> vm.edit { it.copy(imssRates = v) } }
                    Text("Si están activos y falta la tabla, el cálculo falla: nunca se inventan tasas.", color = Brand.Muted, fontSize = 12.sp)
                }
                PrimaryButton("Guardar configuración", vm::save, busy = state.busy)
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Probar cálculo")
                Text("Calcula con el salario guardado y las horas extra configuradas.", color = Brand.Muted, fontSize = 12.sp)
                var days by rememberSaveable { mutableStateOf("6") }
                var doubles by rememberSaveable { mutableStateOf("9") }
                var includeAguinaldo by rememberSaveable { mutableStateOf(true) }
                Field(days, { days = it.filter { c -> c.isDigit() } }, "Días trabajados", keyboardType = KeyboardType.Number)
                Field(doubles, { doubles = it.filter { c -> c.isDigit() || c == '.' } }, "Horas dobles", keyboardType = KeyboardType.Decimal)
                ToggleRow("Incluir aguinaldo", includeAguinaldo) { includeAguinaldo = it }
                PrimaryButton(
                    "Calcular",
                    { vm.calculate(days.toIntOrNull() ?: 6, doubles.toDoubleOrNull() ?: 0.0, includeAguinaldo) },
                    busy = state.calcBusy,
                )
                state.calcError?.let { Notice(it) }
                state.calc?.let { r ->
                    InfoRow("Percepciones", money(r.perceptions))
                    InfoRow("Gravado", money(r.taxable))
                    InfoRow("Exento", money(r.exempt))
                    InfoRow("ISR", money(r.isr))
                    InfoRow("IMSS obrero", money(r.imssWorker))
                    InfoRow("Neto", money(r.net))
                    InfoRow("Costo patronal", money(r.employerCost))
                    r.warnings.forEach { Text(it, color = Brand.AmberInk, fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: Double?, onChange: (Double?) -> Unit) {
    val initial = value?.let(::plainNumber) ?: ""
    var text by remember(value) { mutableStateOf(initial) }
    Field(
        text,
        { input ->
            text = input.filter { it.isDigit() || it == '.' }
            onChange(text.toDoubleOrNull())
        },
        label,
        keyboardType = KeyboardType.Decimal,
    )
}

@Composable
private fun IntField(label: String, value: Int, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Field(
        text,
        { input ->
            text = input.filter { it.isDigit() }
            text.toIntOrNull()?.let(onChange)
        },
        label,
        keyboardType = KeyboardType.Number,
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
    }
}

@Composable
private fun <T> JsonField(label: String, value: List<T>?, item: kotlinx.serialization.KSerializer<T>, onChange: (List<T>?) -> Unit) {
    val initial = value?.let { com.axzydev.checklab.core.network.ApiJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(item), it) }.orEmpty()
    var text by remember(value) { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            runCatching {
                com.axzydev.checklab.core.network.ApiJson.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(item),
                    text.ifBlank { "[]" },
                )
            }.getOrNull()?.let(onChange)
        },
        label = { Text(label) },
        minLines = 4,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun plainNumber(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

// ── Asignar personal a un puesto de nómina ────────────────────────────────

data class AssigneeRow(
    val id: String,
    val name: String,
    val employeeNumber: String? = null,
    val jobTitle: String? = null,
    val departmentName: String? = null,
    val active: Boolean = true,
    val positionId: String? = null,
)

data class AssignData(val positions: List<PayrollPosition> = emptyList(), val people: List<AssigneeRow> = emptyList())

class AssignPositionsViewModel(private val api: PayrollApi) : ListViewModel<AssignData>() {
    var positionId: String? = null
        private set
    var query = ""
        private set

    override suspend fun fetch(): AssignData {
        val positions = api.positions()
        if (positions.none { it.id == positionId && it.active }) positionId = positions.firstOrNull { it.active }?.id
        val owner = positions.flatMap { p -> p.employees.map { it.id to p.id } }.toMap()
        val people = api.employees().map { e ->
            AssigneeRow(e.id, e.name, e.employeeNumber, e.jobTitle, e.department?.name, e.active, owner[e.id])
        }
        return AssignData(positions, people)
    }

    fun pick(id: String) {
        positionId = id
        load()
    }

    fun search(q: String) {
        query = q
    }

    fun assign(personId: String) {
        val target = positionId ?: return
        val current = (state.value.items as? Slot.Ready<AssignData>)?.value ?: return
        val ids = current.people.filter { it.positionId == target }.map { it.id } + personId
        act("Personal asignado al puesto.") { api.assignPosition(target, ids.distinct()) }
    }

    fun remove(personId: String) {
        val target = positionId ?: return
        val current = (state.value.items as? Slot.Ready<AssignData>)?.value ?: return
        val ids = current.people.filter { it.positionId == target }.map { it.id }.filter { it != personId }
        act("Persona quitada del puesto.") { api.assignPosition(target, ids) }
    }
}

@Composable
fun ColumnScope.AssignPositionsContent(canManage: Boolean, vm: AssignPositionsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.load() }
    ListFrame(state) { data ->
        val active = data.positions.filter { it.active }
        val current = active.firstOrNull { it.id == vm.positionId }
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Puesto de nómina")
            if (active.isEmpty()) {
                Text("No hay puestos activos. Crea o activa uno en la pestaña Puestos.", color = Brand.Muted)
            } else {
                PillTabs(active.map { it.name }, active.indexOfFirst { it.id == vm.positionId }.coerceAtLeast(0), { vm.pick(active[it].id) })
                current?.let {
                    InfoRow("Salario diario", money(it.dailySalary))
                    it.sbcDaily?.let { sbc -> InfoRow("SBC diario", money(sbc)) }
                }
                Text(
                    if (canManage) "Asigna o quita personas; el cambio se guarda al instante." else "Puedes consultar la asignación; cambiarla requiere el permiso de cierre de nómina.",
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (current != null) {
            val term = vm.query.trim().lowercase()
            fun matches(row: AssigneeRow) = term.isEmpty() || row.name.lowercase().contains(term) || row.employeeNumber.orEmpty().lowercase().contains(term)
            val assigned = data.people.filter { it.positionId == current.id && matches(it) }
            val pending = data.people.filter { it.active && it.positionId != current.id && matches(it) }
            BentoCard(Modifier.fillMaxWidth()) {
                Field(search, { search = it; vm.search(it) }, "Buscar persona")
                Eyebrow("En este puesto (${assigned.size})")
                if (assigned.isEmpty()) Text("Nadie asignado a este puesto.", color = Brand.Muted)
                assigned.forEach { row ->
                    ListRow(
                        title = row.name,
                        detail = listOfNotNull(row.employeeNumber?.let { "#$it" }, row.jobTitle, row.departmentName).joinToString(" · ").ifBlank { "—" },
                        status = if (row.active) null else "Inactivo",
                        statusColor = Brand.Muted,
                        statusTint = Brand.Surface,
                        leading = { Avatar(row.name, 28) },
                    )
                    if (canManage) LinkButton("Quitar del puesto", { vm.remove(row.id) })
                }
            }
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Por asignar (${pending.size})")
                if (pending.isEmpty()) Text("Todo el personal activo con estos filtros ya está en el puesto.", color = Brand.Muted)
                pending.take(100).forEach { row ->
                    ListRow(
                        title = row.name,
                        detail = listOfNotNull(row.employeeNumber?.let { "#$it" }, row.jobTitle, row.departmentName).joinToString(" · ").ifBlank { "—" },
                        leading = { Avatar(row.name, 28) },
                    )
                    if (canManage) LinkButton("Asignar al puesto", { vm.assign(row.id) })
                }
            }
        }
    }
}

/** Módulo Koin de las pantallas nuevas de nómina; se engancha en `appModules`. */
val nominaAdminModule = module {
    viewModel { PayrollSettingsViewModel(get()) }
    viewModel { AssignPositionsViewModel(get()) }
}
