package com.axzydev.checklab.catalogs

import com.axzydev.checklab.payroll.PayrollPosition
import com.axzydev.checklab.payroll.PayrollApi
import com.axzydev.checklab.payroll.PositionEdit
import com.axzydev.checklab.payroll.PositionInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.people.DepartmentRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val CATALOG_NAME_MAX_LENGTH = 80
internal const val LEAVE_KEY_MIN_LENGTH = 3
internal const val LEAVE_KEY_MAX_LENGTH = 50

fun catalogNameProblem(value: String, min: Int = 3): String? {
    val name = value.trim()
    return when {
        name.length < min -> "El nombre debe tener al menos $min caracteres."
        name.length > CATALOG_NAME_MAX_LENGTH -> "Máximo $CATALOG_NAME_MAX_LENGTH caracteres."
        else -> null
    }
}

/** Clave del tipo de permiso: mayúsculas, números y guion bajo (igual que el API). */
fun leaveKeyOf(value: String): String = value.trim().uppercase()
    .replace("Á", "A").replace("É", "E").replace("Í", "I").replace("Ó", "O").replace("Ú", "U").replace("Ñ", "N")
    .replace(Regex("[^A-Z0-9_]"), "_")

fun leaveKeyProblem(value: String): String? {
    val key = value.trim()
    return when {
        key.isEmpty() -> "Escribe la clave."
        key.length < LEAVE_KEY_MIN_LENGTH -> "La clave necesita al menos $LEAVE_KEY_MIN_LENGTH caracteres."
        key.length > LEAVE_KEY_MAX_LENGTH -> "La clave admite máximo $LEAVE_KEY_MAX_LENGTH caracteres."
        else -> null
    }
}

fun dailySalaryProblem(value: String): String? {
    val salary = value.trim().toDoubleOrNull() ?: return "Escribe un salario diario válido."
    return if (salary > 0) null else "El salario diario debe ser mayor que cero."
}

fun leaveTypeLabel(kind: String): String = when (kind) {
    "VACATION" -> "Vacaciones"
    "PAID_LEAVE" -> "Permiso con goce"
    "UNPAID_LEAVE" -> "Permiso sin goce"
    "SICK_LEAVE" -> "Incapacidad"
    else -> "Otro"
}

data class CatalogsState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val leaveTypes: List<LeaveTypeRow> = emptyList(),
    val documents: List<DocumentTypeRow> = emptyList(),
    val departments: List<DepartmentRow> = emptyList(),
    val positions: List<PayrollPosition> = emptyList(),
    val genders: List<CatalogKindRow> = emptyList(),
    val bloodTypes: List<CatalogKindRow> = emptyList(),
)

/** Pantalla de catálogos: carga, altas, ediciones y bajas lógicas de cada pestaña. */
class CatalogsViewModel(
    private val api: CatalogsApi,
    private val payroll: PayrollApi,
) : ViewModel() {
    private val _state = MutableStateFlow(CatalogsState())
    val state: StateFlow<CatalogsState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = it.leaveTypes.isEmpty() && it.documents.isEmpty(), error = null) }
        viewModelScope.launch {
            var firstError: String? = null
            suspend fun <T> guard(block: suspend () -> T, fallback: T): T =
                try {
                    block()
                } catch (e: ApiException) {
                    if (firstError == null) firstError = e.message
                    fallback
                }
            val leave = guard({ api.leaveTypes() }, emptyList())
            val documents = guard({ api.documentTypes() }, emptyList())
            val departments = guard({ api.departments() }, emptyList())
            val positions = guard({ payroll.positions() }, emptyList())
            val genders = guard({ api.genders() }, emptyList())
            val blood = guard({ api.bloodTypes() }, emptyList())
            _state.update {
                it.copy(
                    loading = false,
                    error = firstError,
                    leaveTypes = leave,
                    documents = documents,
                    departments = departments,
                    positions = positions,
                    genders = genders,
                    bloodTypes = blood,
                )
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

    // ── Tipos de permiso (nom/leave/types) ──────────────────────────────

    fun saveLeaveType(existing: LeaveTypeRow?, key: String, name: String, paid: Boolean) {
        if (existing == null) {
            run("Tipo de permiso agregado.") { api.createLeaveType(leaveKeyOf(key.ifBlank { name }), name, paid) }
        } else {
            run("Tipo de permiso actualizado.") { api.updateLeaveType(existing.id, name = name, paid = paid) }
        }
    }

    fun removeLeaveType(row: LeaveTypeRow) =
        run("Tipo de permiso dado de baja.") { api.deleteLeaveType(row.id) }

    fun reactivateLeaveType(row: LeaveTypeRow) =
        run("Tipo de permiso reactivado.") { api.updateLeaveType(row.id, active = true) }

    // ── Tipos de documento (hr/catalogs/document-types) ──────────────────

    fun saveDocument(existing: DocumentTypeRow?, name: String, required: Boolean) {
        if (existing == null) {
            run("Tipo de documento agregado.") { api.createDocumentType(name) }
        } else {
            run("Tipo de documento actualizado.") { api.updateDocumentType(existing.id, name = name, required = required) }
        }
    }

    fun toggleDocumentRequired(row: DocumentTypeRow) =
        run(null) { api.updateDocumentType(row.id, required = !row.required) }

    fun removeDocument(row: DocumentTypeRow) =
        run("Tipo de documento dado de baja.") { api.deleteDocumentType(row.id) }

    fun reactivateDocument(row: DocumentTypeRow) =
        run("Tipo de documento reactivado.") { api.updateDocumentType(row.id, active = true) }

    // ── Departamentos ────────────────────────────────────────────────────

    fun saveDepartment(existing: DepartmentRow?, name: String) {
        if (existing == null) {
            run("Departamento agregado.") { api.createDepartment(name) }
        } else {
            run("Departamento actualizado.") { api.updateDepartment(existing.id, name = name) }
        }
    }

    fun removeDepartment(row: DepartmentRow) =
        run("Departamento dado de baja.") { api.removeDepartment(row.id) }

    fun reactivateDepartment(row: DepartmentRow) =
        run("Departamento reactivado.") { api.updateDepartment(row.id, active = true) }

    // ── Puestos de nómina (payroll/positions) ────────────────────────────

    fun savePosition(existing: PayrollPosition?, name: String, jobTitle: String, salary: String, sbc: String) {
        val daily = salary.trim().toDoubleOrNull() ?: 0.0
        val sbcDaily = sbc.trim().toDoubleOrNull()
        if (existing == null) {
            run("Puesto agregado.") { payroll.createPosition(PositionInput(name.trim(), jobTitle.trim().ifBlank { null }, daily, sbcDaily)) }
        } else {
            run("Puesto actualizado.") { payroll.updatePosition(existing.id, PositionEdit(name.trim(), jobTitle.trim().ifBlank { null }, daily, sbcDaily)) }
        }
    }

    fun togglePosition(row: PayrollPosition) =
        run(if (row.active) "Puesto desactivado; su personal quedó sin puesto." else "Puesto activado.") {
            payroll.setPositionActive(row.id, !row.active)
        }

    // ── Catálogos globales de RH (géneros y tipos de sangre) ─────────────

    fun saveGender(existing: CatalogKindRow?, name: String) {
        if (existing == null) run("Género agregado.") { api.createGender(name) }
        else run("Género actualizado.") { api.updateGender(existing.id, name = name) }
    }

    fun removeGender(row: CatalogKindRow) = run("Género dado de baja.") { api.deleteGender(row.id) }

    fun saveBloodType(existing: CatalogKindRow?, name: String) {
        if (existing == null) run("Tipo de sangre agregado.") { api.createBloodType(name) }
        else run("Tipo de sangre actualizado.") { api.updateBloodType(existing.id, name = name) }
    }

    fun removeBloodType(row: CatalogKindRow) = run("Tipo de sangre dado de baja.") { api.deleteBloodType(row.id) }
}
