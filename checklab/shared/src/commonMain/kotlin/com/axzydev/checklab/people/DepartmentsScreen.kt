package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Máximo del nombre de departamento/subárea (`DepartmentCreateDto` del API). */
const val MAX_DEPARTMENT_NAME_LENGTH = 80

/**
 * Sesión para las secciones que `Sections.kt` aún llama sin `me`: usa la que
 * se pasó o, si no vino, la de la sesión de Koin.
 */
@Composable
fun rememberSessionMe(provided: Me?): Me? {
    val session = koinInject<SessionRepository>()
    val state by session.state.collectAsState()
    val fromSession = (state as? SessionState.SignedIn)?.me
    return provided ?: fromSession
}

fun departmentNameProblem(value: String): String? {
    val name = value.trim()
    return when {
        name.length < 2 -> "El nombre debe tener al menos 2 caracteres."
        name.length > MAX_DEPARTMENT_NAME_LENGTH -> "Máximo $MAX_DEPARTMENT_NAME_LENGTH caracteres."
        else -> null
    }
}

fun subareaNameProblem(value: String): String? {
    val name = value.trim()
    return when {
        name.isEmpty() -> "Escribe el nombre de la subárea."
        name.length > MAX_DEPARTMENT_NAME_LENGTH -> "Máximo $MAX_DEPARTMENT_NAME_LENGTH caracteres."
        else -> null
    }
}

data class DepartmentsState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val departments: List<DepartmentRow> = emptyList(),
    val includeInactive: Boolean = false,
)

/** Departamentos y subáreas del cliente (CRUD, como `departments.manage` en la web). */
class DepartmentsViewModel(private val api: DepartmentsApi) : ViewModel() {
    private val _state = MutableStateFlow(DepartmentsState())
    val state: StateFlow<DepartmentsState> = _state.asStateFlow()

    fun load(includeInactive: Boolean = _state.value.includeInactive) {
        _state.update { it.copy(loading = it.departments.isEmpty(), includeInactive = includeInactive, error = null) }
        viewModelScope.launch {
            try {
                val rows = api.departments(includeInactive)
                _state.update { it.copy(loading = false, departments = rows) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }

    private fun run(done: String?, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(busy = false, notice = done) }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun createDepartment(name: String) = run("Departamento creado.") { api.createDepartment(name) }
    fun renameDepartment(id: String, name: String) = run("Departamento actualizado.") { api.updateDepartment(id, name = name) }
    fun reactivateDepartment(id: String) = run("Departamento reactivado.") { api.updateDepartment(id, active = true) }
    fun removeDepartment(id: String) = run("Departamento dado de baja.") { api.removeDepartment(id) }

    fun createSubarea(departmentId: String, name: String) = run("Subárea creada.") { api.createSubarea(departmentId, name) }
    fun renameSubarea(id: String, name: String) = run("Subárea actualizada.") { api.updateSubarea(id, name = name) }
    fun reactivateSubarea(id: String) = run("Subárea reactivada.") { api.updateSubarea(id, active = true) }
    fun removeSubarea(id: String) = run("Subárea dada de baja.") { api.removeSubarea(id) }
}

@Composable
fun ColumnScope.DepartmentsContent(me: Me? = null, vm: DepartmentsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val sessionMe = rememberSessionMe(me)
    val canManage = sessionMe?.can("departments.manage") ?: false
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var createDept by rememberSaveable { mutableStateOf(false) }
    var editDept by remember { mutableStateOf<DepartmentRow?>(null) }
    var createSubDept by remember { mutableStateOf<DepartmentRow?>(null) }
    var editSub by remember { mutableStateOf<SubareaRow?>(null) }
    var deleteDept by remember { mutableStateOf<DepartmentRow?>(null) }
    var deleteSub by remember { mutableStateOf<SubareaRow?>(null) }
    LaunchedEffect(Unit) { vm.load(state.includeInactive) }

    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (state.loading) {
        LinesSkeleton(4)
        return
    }
    val visible = state.departments.filter { state.includeInactive || it.active }
    val subareaCount = state.departments.sumOf { it.subareas.size }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Organización")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Departamentos", "${state.departments.size}", Modifier.weight(1f))
            Kpi("Activos", "${state.departments.count { it.active }}", Modifier.weight(1f), accent = Brand.MintInk)
            Kpi("Subáreas", "$subareaCount", Modifier.weight(1f), accent = Brand.AmberInk)
        }
        if (!canManage) {
            Text("Puedes consultar la organización; administrarla requiere el permiso de departamentos.", color = Brand.Muted, fontSize = 12.sp)
        }
    }
    PillTabs(listOf("Activos", "Todos"), if (state.includeInactive) 1 else 0, { vm.load(it == 1) })
    if (canManage) LinkButton("+ Nuevo departamento", { createDept = true })
    if (visible.isEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) { Text("No hay departamentos con este filtro.", color = Brand.Muted) }
    }
    visible.forEach { dept ->
        BentoCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(dept.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${dept.count?.users ?: 0} personas · ${dept.subareas.size} subárea${if (dept.subareas.size == 1) "" else "s"}",
                        color = Brand.Muted,
                        fontSize = 12.5.sp,
                    )
                }
                Pill(
                    if (dept.active) "Activo" else "De baja",
                    if (dept.active) Brand.MintInk else Brand.Rose,
                    if (dept.active) Brand.MintSoft else Brand.RoseSoft,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallLink(if (expanded == dept.id) "Ocultar subáreas" else "Ver subáreas (${dept.subareas.size})") {
                    expanded = if (expanded == dept.id) null else dept.id
                }
                if (canManage) {
                    Spacer(Modifier.width(4.dp))
                    SmallLink("Editar") { editDept = dept }
                    if (dept.active) {
                        SmallLink("Dar de baja", Brand.Rose) { deleteDept = dept }
                    } else {
                        SmallLink("Reactivar") { vm.reactivateDepartment(dept.id) }
                        SmallLink("Eliminar", Brand.Rose) { deleteDept = dept }
                    }
                }
            }
            if (expanded == dept.id) {
                Text("Subáreas", color = Brand.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (dept.subareas.isEmpty()) Text("Sin subáreas.", color = Brand.Muted, fontSize = 13.sp)
                dept.subareas.forEach { sub ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            ListRow(
                                title = sub.name,
                                status = if (sub.active) null else "De baja",
                                statusColor = Brand.Rose,
                                statusTint = Brand.RoseSoft,
                            )
                        }
                        if (canManage) {
                            SmallLink("Editar") { editSub = sub }
                            if (sub.active) {
                                SmallLink("Baja", Brand.Rose) { deleteSub = sub }
                            } else {
                                SmallLink("Reactivar") { vm.reactivateSubarea(sub.id) }
                                SmallLink("Eliminar", Brand.Rose) { deleteSub = sub }
                            }
                        }
                    }
                }
                if (canManage) LinkButton("+ Nueva subárea en ${dept.name}", { createSubDept = dept })
            }
        }
    }
    deleteDept?.let { dept ->
        ConfirmDialog(
            open = true,
            title = if (dept.active) "Dar de baja el departamento" else "Eliminar el departamento",
            message = if (dept.active) {
                "«${dept.name}» dejará de estar disponible para nuevas asignaciones. Si tiene personal activo, el API lo rechazará. El historial se conserva."
            } else {
                "«${dept.name}» se eliminará definitivamente. No se puede deshacer."
            },
            confirm = if (dept.active) "Dar de baja" else "Eliminar",
            danger = true,
            onConfirm = { vm.removeDepartment(dept.id); deleteDept = null },
            onClose = { deleteDept = null },
        )
    }
    deleteSub?.let { sub ->
        ConfirmDialog(
            open = true,
            title = if (sub.active) "Dar de baja la subárea" else "Eliminar la subárea",
            message = if (sub.active) {
                "«${sub.name}» dejará de estar disponible para nuevas asignaciones. Si tiene personal activo, el API lo rechazará."
            } else {
                "«${sub.name}» se eliminará definitivamente. No se puede deshacer."
            },
            confirm = if (sub.active) "Dar de baja" else "Eliminar",
            danger = true,
            onConfirm = { vm.removeSubarea(sub.id); deleteSub = null },
            onClose = { deleteSub = null },
        )
    }
    if (createDept) {
        NameDialog(
            title = "Nuevo departamento",
            label = "Nombre del departamento",
            initial = "",
            busy = state.busy,
            validate = ::departmentNameProblem,
            onSave = { vm.createDepartment(it); createDept = false },
            onClose = { createDept = false },
        )
    }
    editDept?.let { dept ->
        NameDialog(
            title = "Editar departamento",
            label = "Nombre del departamento",
            initial = dept.name,
            busy = state.busy,
            validate = ::departmentNameProblem,
            onSave = { vm.renameDepartment(dept.id, it); editDept = null },
            onClose = { editDept = null },
        )
    }
    createSubDept?.let { dept ->
        NameDialog(
            title = "Nueva subárea en ${dept.name}",
            label = "Nombre de la subárea",
            initial = "",
            busy = state.busy,
            validate = ::subareaNameProblem,
            onSave = { vm.createSubarea(dept.id, it); createSubDept = null },
            onClose = { createSubDept = null },
        )
    }
    editSub?.let { sub ->
        NameDialog(
            title = "Editar subárea",
            label = "Nombre de la subárea",
            initial = sub.name,
            busy = state.busy,
            validate = ::subareaNameProblem,
            onSave = { vm.renameSubarea(sub.id, it); editSub = null },
            onClose = { editSub = null },
        )
    }
}

/** Diálogo de un solo campo con validación, para altas y renombres de catálogo. */
@Composable
fun NameDialog(
    title: String,
    label: String,
    initial: String,
    busy: Boolean,
    validate: (String) -> String?,
    onSave: (String) -> Unit,
    onClose: () -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    val problem = validate(value)
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(onClick = { onSave(value.trim()) }, enabled = !busy && problem == null) {
                Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Field(value, { value = it }, label)
                if (value.isNotEmpty() && problem != null) Text(problem, color = Brand.Rose, fontSize = 12.sp)
            }
        },
    )
}
