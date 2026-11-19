package com.axzydev.checklab.people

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class PersonFormState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val person: Person? = null,
    val departments: List<Department> = emptyList(),
    val roles: List<RoleOption> = emptyList(),
    val availability: Map<String, Boolean> = emptyMap(),
)

/** Alta de persona y edición de su cuenta: `user-form` + `account-actions` de la web. */
class PersonFormViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(PersonFormState())
    val state: StateFlow<PersonFormState> = _state.asStateFlow()

    private var checkJob: Job? = null

    fun load(id: String? = null) {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val departments = runCatching { api.departments() }.getOrDefault(emptyList())
            val roles = runCatching { api.roles() }.getOrDefault(emptyList())
            val person = if (id != null) runCatching { api.person(id) }.getOrElse {
                _state.update { it.copy(loading = false, error = it.error) }
                return@launch
            } else null
            _state.update {
                it.copy(loading = false, person = person, departments = departments, roles = roles)
            }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }

    /** Disponibilidad del usuario (la API exige estar libre para crear la cuenta). */
    fun checkAvailability(field: String, value: String, exceptId: String? = null) {
        checkJob?.cancel()
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return
        checkJob = viewModelScope.launch {
            delay(400)
            val result = runCatching { api.availability(field, trimmed, exceptId) }.getOrNull()
            result?.let { r -> _state.update { it.copy(availability = it.availability + (field to r.available)) } }
        }
    }

    fun create(input: CreatePerson, onCreated: (String) -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                api.create(input)
                _state.update { it.copy(saving = false) }
                onCreated(input.name)
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    fun updateAccount(
        id: String,
        role: String,
        extras: List<String>,
        password: String,
        onSaved: () -> Unit,
    ) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val updated = api.updateUser(id, UpdateUser(role = role, roles = extras.filter { it != role }))
                if (password.isNotBlank()) api.changePassword(id, password)
                _state.update { it.copy(saving = false, person = updated, notice = "Cuenta actualizada.") }
                onSaved()
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    fun deactivate(id: String, reason: String, onChanged: () -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.deactivate(id, reason)
                _state.update { it.copy(saving = false, notice = "Baja registrada.") }
                onChanged()
                load(id)
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    fun reactivate(id: String, onChanged: () -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.reactivate(id)
                _state.update { it.copy(saving = false, notice = "Persona reactivada.") }
                onChanged()
                load(id)
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    /** Borrado: si el API lo rechaza por historial, la pantalla ofrece forzarlo. */
    fun delete(id: String, force: Boolean, onDeleted: () -> Unit, onNeedsForce: () -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.deleteUser(id, force)
                _state.update { it.copy(saving = false) }
                onDeleted()
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false) }
                if (!force) onNeedsForce() else _state.update { it.copy(error = e.message) }
            }
        }
    }
}

// ── Alta de persona ───────────────────────────────────────────────────────

@Composable
fun ColumnScope.AddPersonContent(me: Me, onBack: () -> Unit, onCreated: (String) -> Unit, vm: PersonFormViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    var name by rememberSaveable { mutableStateOf("") }
    var middleName by rememberSaveable { mutableStateOf("") }
    var paternal by rememberSaveable { mutableStateOf("") }
    var maternal by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var number by rememberSaveable { mutableStateOf("") }
    var job by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("CLIENT_STAFF") }
    var departmentId by rememberSaveable { mutableStateOf("") }
    var subareaId by rememberSaveable { mutableStateOf("") }
    var usernameTouched by rememberSaveable { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LinkButton("‹ Cancelar alta", onBack)
    if (state.loading) {
        LinesSkeleton(4)
        return
    }
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }

    val staff = staffRoles(state.roles)
    val department = state.departments.firstOrNull { it.id == departmentId }
    val subareas = department?.subareas.orEmpty()

    fun suggest() {
        if (usernameTouched || username.isNotBlank()) return
        username = suggestUsername(name, paternal)
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Datos de la persona")
        Field(name, { name = it; suggest() }, "Nombre")
        Field(middleName, { middleName = it }, "Segundo nombre (opcional)")
        Field(paternal, { paternal = it; suggest() }, "Apellido paterno")
        Field(maternal, { maternal = it }, "Apellido materno (opcional)")
        Field(email, { email = it.trim() }, "Correo (opcional)")
        Field(number, { number = it.trim() }, "Número de empleado")
        Field(job, { job = it }, "Puesto (opcional)")
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Acceso")
        Field(username, { username = it.trim().lowercase(); usernameTouched = true; vm.checkAvailability("username", it) }, "Usuario (mínimo 3)")
        state.availability["username"]?.let { free ->
            Text(
                if (free) "Usuario disponible." else "Ese usuario ya existe.",
                color = if (free) Brand.MintInk else Brand.Rose,
                fontSize = 12.sp,
            )
        }
        Field(password, { password = it }, "Contraseña provisional (mínimo 12)", password = true)
        Text("La persona tendrá que cambiarla al entrar.", color = Brand.Muted, fontSize = 12.sp)
        ChoiceField(
            label = "Rol",
            value = role,
            options = staff.ifEmpty { listOf(RoleOption("CLIENT_STAFF", "Personal")) }.map { it.key to it.name },
            onSelect = { role = it },
        )
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Organización")
        ChoiceField(
            label = "Departamento (opcional)",
            value = departmentId,
            options = listOf("" to "Sin asignar") + state.departments.filter { it.active }.map { it.id to it.name },
            onSelect = { departmentId = it; subareaId = "" },
        )
        ChoiceField(
            label = "Subárea (opcional)",
            value = subareaId,
            options = listOf("" to "Sin asignar") + subareas.map { it.id to it.name },
            onSelect = { subareaId = it },
            enabled = subareas.isNotEmpty(),
        )
        errors.values.firstOrNull()?.let { Notice(it) }
        PrimaryButton(
            "Dar de alta",
            {
                val e = buildMap {
                    nameProblem(name)?.let { put("name", it) }
                    usernameProblem(username)?.let { put("username", it) }
                    passwordProblem(password, required = true)?.let { put("password", it) }
                    employeeNumberProblem(number, required = true)?.let { put("employeeNumber", it) }
                    emailProblem(email)?.let { put("email", it) }
                    jobTitleProblem(job)?.let { put("jobTitle", it) }
                }
                errors = e
                if (e.isNotEmpty() || state.availability["username"] == false) return@PrimaryButton
                vm.create(
                    CreatePerson(
                        username = username.trim(),
                        password = password,
                        name = name.trim(),
                        middleName = middleName.trim().ifBlank { null },
                        paternalSurname = paternal.trim().ifBlank { null },
                        maternalSurname = maternal.trim().ifBlank { null },
                        email = email.trim().ifBlank { null },
                        jobTitle = job.trim().ifBlank { null },
                        employeeNumber = number.trim().ifBlank { null },
                        departmentId = departmentId.ifBlank { null },
                        subareaId = subareaId.ifBlank { null },
                        role = role,
                    ),
                    onCreated,
                )
            },
            enabled = name.isNotBlank() && username.length >= 3 && password.length >= 12 && number.isNotBlank(),
            busy = state.saving,
        )
    }
}

// ── Cuenta (acceso) de una persona ────────────────────────────────────────

@Composable
fun ColumnScope.AccountContent(
    id: String,
    me: Me,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onChanged: () -> Unit,
    vm: PersonFormViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    var password by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable(id) { mutableStateOf("") }
    var askDeactivate by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    var askForceDelete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(id) { vm.load(id) }
    LaunchedEffect(state.person?.id) { state.person?.let { role = it.role } }

    LinkButton("‹ Volver", onBack)
    if (state.loading && state.person == null) {
        LinesSkeleton(4)
        return
    }
    val person = state.person
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (person == null) {
        Notice("No se pudo leer la cuenta.")
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(person.name, person.photoUrl, 52)
            Column(Modifier.weight(1f)) {
                Text(person.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("@${person.username}", color = Brand.Muted, fontSize = 13.sp)
            }
            Pill(if (person.active) "Activa" else "De baja", if (person.active) Brand.MintInk else Brand.Rose, if (person.active) Brand.MintSoft else Brand.RoseSoft)
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Acceso")
        Text("Usuario: @${person.username}", fontWeight = FontWeight.SemiBold)
        Text("El nombre de usuario no se puede cambiar desde la app.", color = Brand.Muted, fontSize = 12.sp)
        ChoiceField(
            label = "Rol",
            value = role.ifBlank { person.role },
            options = staffRoles(state.roles).ifEmpty { listOf(RoleOption(person.role, person.role)) }.map { it.key to it.name },
            onSelect = { role = it },
        )
        Field(password, { password = it }, "Nueva contraseña (vacía = conservar)", password = true)
        passwordProblem(password, required = false)?.let { Notice(it) }
        PrimaryButton(
            "Guardar cuenta",
            {
                if (passwordProblem(password, required = false) != null) return@PrimaryButton
                vm.updateAccount(
                    id = id,
                    role = role.ifBlank { person.role },
                    extras = person.extraRoles.map { it.role },
                    password = password,
                    onSaved = { password = ""; onChanged() },
                )
            },
            enabled = true,
            busy = state.saving,
        )
        if (me.can("users.view")) LinkButton("Ver historial de la cuenta", onHistory)
    }
    val canDeactivate = me.can("users.edit") || me.can("hr.records")
    if (canDeactivate) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Estado de la cuenta", color = if (person.active) Brand.MintInk else Brand.Rose)
            if (person.active) {
                Text("Al darla de baja deja de entrar y sale de los relojes; su historial se conserva.", color = Brand.Muted, fontSize = 13.sp)
                SecondaryButton("Dar de baja", { askDeactivate = true })
            } else {
                person.deactivationReason?.let { Text("Motivo de la baja: $it", color = Brand.Muted, fontSize = 13.sp) }
                PrimaryButton("Reactivar a la persona", { vm.reactivate(id, onChanged) }, busy = state.saving)
                if (me.can("users.delete")) SecondaryButton("Eliminar cuenta", { askDelete = true })
            }
        }
    }
    DeactivateDialog(askDeactivate, person.name, state.saving, { reason ->
        askDeactivate = false
        vm.deactivate(id, reason, onChanged)
    }, { askDeactivate = false })
    ConfirmDialog(
        open = askDelete,
        title = "Eliminar la cuenta",
        message = "Se borrará la cuenta de ${person.username}. Si tiene historial, se pedirá confirmar el borrado forzado.",
        confirm = "Eliminar",
        danger = true,
        onConfirm = { askDelete = false; vm.delete(id, force = false, onDeleted = onBack, onNeedsForce = { askForceDelete = true }) },
        onClose = { askDelete = false },
    )
    ConfirmDialog(
        open = askForceDelete,
        title = "Eliminar con historial",
        message = "La cuenta tiene historial ligado. El borrado forzado elimina también esos registros y no se puede deshacer.",
        confirm = "Eliminar de todos modos",
        danger = true,
        onConfirm = { askForceDelete = false; vm.delete(id, force = true, onDeleted = onBack, onNeedsForce = {}) },
        onClose = { askForceDelete = false },
    )
}
