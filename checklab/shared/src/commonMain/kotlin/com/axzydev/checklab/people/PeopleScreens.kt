package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import com.axzydev.checklab.navigation.Avatar
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** Etiqueta visible de una clave de rol; si el catálogo no la trae, la clave. */
fun roleLabel(roles: List<RoleOption>, key: String): String = roles.firstOrNull { it.key == key }?.name ?: key

/** Roles que llevan expediente (`staff` en `/permissions/roles`), para el alta. */
fun staffRoles(roles: List<RoleOption>): List<RoleOption> = roles.filter { it.active && it.staff }

// ── Personal: lista ───────────────────────────────────────────────────────

private const val PEOPLE_PAGE = 50

data class PeopleState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val people: List<Person> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val stats: PersonalStats? = null,
    val departments: List<Department> = emptyList(),
    val roles: List<RoleOption> = emptyList(),
    val query: String = "",
    val active: Boolean? = true,
    val departmentId: String? = null,
    val records: Boolean = true,
) {
    val canMore: Boolean get() = people.size < total
}

/**
 * Lista de personal: lee el expediente (`hr/query`) con `hr.records` y las
 * cuentas (`users/query`) sin él, igual que la web, con los mismos filtros.
 */
class PeopleViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(PeopleState())
    val state: StateFlow<PeopleState> = _state.asStateFlow()

    private var mode: Boolean? = null
    private var searchJob: Job? = null
    private var loadingJob: Job? = null

    fun start(records: Boolean) {
        if (mode == records) return
        mode = records
        _state.update { it.copy(records = records) }
        refresh()
        loadRefs()
    }

    fun refresh() {
        load(reset = true)
        loadStats()
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }

    fun notify(message: String) {
        _state.update { it.copy(notice = message) }
        refresh()
    }

    fun search(text: String) {
        _state.update { it.copy(query = text) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300)
            load(reset = true)
        }
    }

    fun filterActive(active: Boolean?) {
        _state.update { it.copy(active = active) }
        load(reset = true)
    }

    fun filterDepartment(departmentId: String?) {
        _state.update { it.copy(departmentId = departmentId) }
        load(reset = true)
    }

    fun loadMore() {
        if (!_state.value.loading && !_state.value.loadingMore && _state.value.canMore) load(reset = false)
    }

    private fun load(reset: Boolean) {
        if (!reset && loadingJob?.isActive == true) return
        if (reset) loadingJob?.cancel()
        val s = _state.value
        loadingJob = viewModelScope.launch {
            _state.update { it.copy(loading = reset, loadingMore = !reset, error = null) }
            try {
                val page = if (reset) 1 else s.page + 1
                val res = api.people(s.query, s.active, page, PEOPLE_PAGE, s.departmentId, s.records)
                _state.update {
                    it.copy(
                        loading = false,
                        loadingMore = false,
                        people = if (reset) res.data else it.people + res.data,
                        total = res.total,
                        page = page,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, loadingMore = false, error = e.message) }
            }
        }
    }

    private fun loadStats() {
        viewModelScope.launch {
            val records = mode ?: return@launch
            val stats = try {
                if (records) {
                    api.stats()
                } else {
                    val all = api.people("", null, 1, 1, null, false)
                    val act = api.people("", true, 1, 1, null, false)
                    val inact = api.people("", false, 1, 1, null, false)
                    PersonalStats(total = all.total, active = act.total, inactive = inact.total)
                }
            } catch (e: ApiException) {
                null
            }
            _state.update { it.copy(stats = stats) }
        }
    }

    private fun loadRefs() {
        viewModelScope.launch {
            val departments = runCatching { api.departments() }.getOrNull()
            val roles = runCatching { api.roles() }.getOrNull()
            _state.update {
                it.copy(
                    departments = departments ?: it.departments,
                    roles = roles ?: it.roles,
                )
            }
        }
    }
}

@Composable
fun ColumnScope.PeopleContent(me: Me, vm: PeopleViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf("list") }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }
    var backTo by rememberSaveable { mutableStateOf("list") }
    LaunchedEffect(Unit) { vm.start(me.can("hr.records")) }

    val openAccount = { id: String -> personId = id; backTo = screen; screen = "account" }
    val openHistory = { id: String -> personId = id; backTo = screen; screen = "history" }
    val openDetail = { id: String ->
        personId = id
        if (me.can("hr.records")) {
            screen = "detail"
        } else if (me.can("users.view")) {
            backTo = "list"
            screen = "account"
        }
    }

    when (screen) {
        "add" -> AddPersonContent(me, onBack = { screen = "list"; vm.dismiss() }, onCreated = { name ->
            screen = "list"
            vm.notify("Alta registrada: $name.")
        })
        "import" -> ImportPeopleContent(onBack = { screen = "list"; vm.refresh() }, onDone = { created ->
            screen = "list"
            vm.notify(if (created == 0) "No se importó ninguna persona." else "Importación terminada: $created persona(s).")
        })
        "detail" -> personId?.let { id ->
            EmployeeDetailContent(
                id = id,
                me = me,
                timezone = me.tenant?.timezone ?: "America/Mexico_City",
                onBack = { screen = "list"; vm.refresh() },
                onEditProfile = { backTo = "detail"; screen = "edit" },
                onAccount = { openAccount(id) },
                onHistory = { openHistory(id) },
            )
        }
        "edit" -> personId?.let { id ->
            EmployeeProfileEditContent(
                id = id,
                me = me,
                timezone = me.tenant?.timezone ?: "America/Mexico_City",
                onBack = { screen = backTo },
                onSaved = { screen = backTo },
            )
        }
        "account" -> personId?.let { id ->
            AccountContent(
                id = id,
                me = me,
                onBack = { screen = backTo; if (backTo == "list") vm.refresh() },
                onHistory = { openHistory(id) },
                onChanged = { vm.refresh() },
            )
        }
        "history" -> personId?.let { id ->
            HistoryContent(
                id = id,
                me = me,
                timezone = me.tenant?.timezone ?: "America/Mexico_City",
                onBack = { screen = backTo },
            )
        }
        else -> PeopleList(
            state,
            me,
            vm,
            onOpen = openDetail,
            onAccount = openAccount,
            onAdd = { screen = "add" },
            onImport = { screen = "import" },
        )
    }
}

@Composable
private fun ColumnScope.PeopleList(
    state: PeopleState,
    me: Me,
    vm: PeopleViewModel,
    onOpen: (String) -> Unit,
    onAccount: (String) -> Unit,
    onAdd: () -> Unit,
    onImport: () -> Unit,
) {
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (state.error != null && state.people.isEmpty()) {
        SecondaryButton("Reintentar", vm::refresh)
    }

    Field(state.query, vm::search, "Buscar por nombre")
    PillTabs(
        listOf("Activos", "De baja", "Todos"),
        if (state.active == true) 0 else if (state.active == false) 1 else 2,
        { vm.filterActive(listOf(true, false, null)[it]) },
    )
    ChoiceField(
        label = "Área",
        value = state.departmentId.orEmpty(),
        options = listOf("" to "Todas las áreas") + state.departments.map { it.id to it.name },
        onSelect = { vm.filterDepartment(it.ifBlank { null }) },
    )
    if (me.can("users.create")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LinkButton("+ Dar de alta a una persona", onAdd)
            Spacer(Modifier.width(4.dp))
            LinkButton("Importar", onImport)
        }
    }
    if (state.loading && state.people.isEmpty()) {
        CardSkeletonList()
        return
    }
    state.stats?.let { stats ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Plantilla")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Total", "${stats.total}", Modifier.weight(1f))
                Kpi("Activas", "${stats.active}", Modifier.weight(1f), accent = Brand.MintInk)
                Kpi("De baja", "${stats.inactive}", Modifier.weight(1f), accent = Brand.Rose)
            }
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("${state.total} persona${if (state.total == 1) "" else "s"}")
        if (state.people.isEmpty()) Text("No hay personas con este filtro.", color = Brand.Muted)
        state.people.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ListRow(
                        title = p.name,
                        detail = listOfNotNull(
                            "@${p.username}",
                            roleLabel(state.roles, p.role),
                            p.employeeNumber?.let { "#$it" },
                            p.jobTitle,
                            p.department?.name,
                        ).joinToString(" · "),
                        status = if (p.active) null else "Baja",
                        statusColor = Brand.Rose,
                        statusTint = Brand.RoseSoft,
                        leading = { Avatar(p.name, 34) },
                        onClick = { onOpen(p.id) },
                    )
                }
                if (me.can("users.edit")) SmallLink("Acceso") { onAccount(p.id) }
            }
        }
        if (state.loadingMore) {
            Skeleton(Modifier.fillMaxWidth(), 40)
        } else if (state.canMore) {
            LinkButton("Ver más personas", vm::loadMore)
        }
    }
}

@Composable
private fun ColumnScope.CardSkeletonList() {
    CardSkeleton(Modifier.fillMaxWidth())
    CardSkeleton(Modifier.fillMaxWidth())
}
