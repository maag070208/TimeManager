package com.axzydev.checklab.catalogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.payroll.PayrollPosition
import com.axzydev.checklab.payroll.money
import com.axzydev.checklab.people.ConfirmDialog
import com.axzydev.checklab.people.ChoiceField
import com.axzydev.checklab.people.DepartmentRow
import com.axzydev.checklab.people.NameDialog
import com.axzydev.checklab.people.SmallLink
import com.axzydev.checklab.people.LinesSkeleton
import org.koin.compose.viewmodel.koinViewModel

private val CATALOG_TABS = listOf("Permisos", "Documentos", "Departamentos", "Puestos", "Géneros", "Sangre")

/**
 * Catálogos del cliente con las pestañas de la web (`CatalogsPage`): tipos de
 * permiso, tipos de documento, departamentos, puestos de nómina y los
 * catálogos globales de géneros y tipos de sangre (solo lectura para el
 * cliente; los administra la plataforma).
 */
@Composable
fun ColumnScope.CatalogsContent(me: Me, vm: CatalogsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }

    val canLeave = me.can("time_clock.write")
    val canDocuments = me.can("catalogs.manage")
    val canDepartments = me.can("departments.manage")
    val canPositions = me.can("payroll.close")

    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    if (state.loading) {
        LinesSkeleton(4)
        return
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Catálogos")
        Text(
            "Datos maestros del cliente. Al dar de baja un registro se conserva el historial y no se borran datos existentes.",
            color = Brand.Muted,
            fontSize = 12.5.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Permisos: ${state.leaveTypes.size}", Brand.Ink, Brand.Paper)
            Pill("Documentos: ${state.documents.size}", Brand.Ink, Brand.Paper)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Deptos: ${state.departments.size}", Brand.Ink, Brand.Paper)
            Pill("Puestos: ${state.positions.size}", Brand.Ink, Brand.Paper)
        }
    }
    PillTabs(CATALOG_TABS, tab, { tab = it })
    when (CATALOG_TABS[tab]) {
        "Permisos" -> LeaveCatalog(state, canLeave, vm)
        "Documentos" -> DocumentsCatalog(state, canDocuments, vm)
        "Departamentos" -> DepartmentsCatalog(state, canDepartments, vm)
        "Puestos" -> PositionsCatalog(state, canPositions, vm)
        "Géneros" -> KindCatalog(
            title = "Géneros",
            rows = state.genders,
            canManage = canDocuments,
            managedByPlatform = true,
            onSave = vm::saveGender,
            onRemove = vm::removeGender,
        )
        else -> KindCatalog(
            title = "Tipos de sangre",
            rows = state.bloodTypes,
            canManage = canDocuments,
            managedByPlatform = true,
            onSave = vm::saveBloodType,
            onRemove = vm::removeBloodType,
        )
    }
}

// ── Tipos de permiso ──────────────────────────────────────────────────────

@Composable
private fun ColumnScope.LeaveCatalog(state: CatalogsState, canWrite: Boolean, vm: CatalogsViewModel) {
    var editing by remember { mutableStateOf<LeaveTypeRow?>(null) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<LeaveTypeRow?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Tipos de permiso")
        if (!canWrite) {
            Text("Puedes consultarlos; administrarlos requiere permiso de configuración de jornada.", color = Brand.Muted, fontSize = 12.sp)
        } else {
            LinkButton("+ Agregar tipo de permiso", { creating = true })
        }
        if (state.leaveTypes.isEmpty()) Text("Sin tipos configurados.", color = Brand.Muted)
        state.leaveTypes.forEach { row ->
            CatalogRow(
                title = row.name,
                detail = "${row.key} · ${leaveTypeLabel(row.kind)}",
                status = if (row.active) (if (row.paid) "Con goce" else "Sin goce") else "Inactivo",
                active = row.active,
                canEdit = canWrite,
                onEdit = { editing = row },
                onDelete = { toDelete = row },
                extra = if (!row.active && canWrite) {
                    { SmallLink("Reactivar") { vm.reactivateLeaveType(row) } }
                } else null,
            )
        }
    }
    if (creating) {
        LeaveTypeDialog(
            existing = null,
            busy = state.busy,
            onSave = { key, name, paid -> vm.saveLeaveType(null, key, name, paid); creating = false },
            onClose = { creating = false },
        )
    }
    editing?.let { row ->
        LeaveTypeDialog(
            existing = row,
            busy = state.busy,
            onSave = { key, name, paid -> vm.saveLeaveType(row, key, name, paid); editing = null },
            onClose = { editing = null },
        )
    }
    toDelete?.let { row ->
        ConfirmDialog(
            open = true,
            title = "Dar de baja el tipo de permiso",
            message = "«${row.name}» dejará de estar disponible para nuevas solicitudes. El historial se conserva.",
            confirm = "Dar de baja",
            danger = true,
            onConfirm = { vm.removeLeaveType(row); toDelete = null },
            onClose = { toDelete = null },
        )
    }
}

@Composable
private fun LeaveTypeDialog(
    existing: LeaveTypeRow?,
    busy: Boolean,
    onSave: (String, String, Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var key by remember(existing?.id) { mutableStateOf(existing?.key.orEmpty()) }
    var paid by remember(existing?.id) { mutableStateOf(existing?.paid ?: false) }
    val nameError = if (name.isNotEmpty()) catalogNameProblem(name) else null
    val keyError = if (existing == null && key.isNotEmpty()) leaveKeyProblem(leaveKeyOf(key)) else null
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(
                onClick = { onSave(key, name.trim(), paid) },
                enabled = !busy && catalogNameProblem(name) == null && (existing != null || leaveKeyProblem(leaveKeyOf(key.ifBlank { name })) == null),
            ) { Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(if (existing == null) "Nuevo tipo de permiso" else "Editar tipo de permiso", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (existing == null) {
                    Field(key, { key = leaveKeyOf(it) }, "Clave (mínimo 3)")
                    keyError?.let { Text(it, color = Brand.Rose, fontSize = 12.sp) }
                }
                Field(name, { name = it }, "Nombre")
                nameError?.let { Text(it, color = Brand.Rose, fontSize = 12.sp) }
                ChoiceField(
                    label = "Goce de sueldo",
                    value = if (paid) "true" else "false",
                    options = listOf("false" to "Sin goce", "true" to "Con goce"),
                    onSelect = { paid = it == "true" },
                )
            }
        },
    )
}

// ── Tipos de documento ────────────────────────────────────────────────────

@Composable
private fun ColumnScope.DocumentsCatalog(state: CatalogsState, canWrite: Boolean, vm: CatalogsViewModel) {
    var editing by remember { mutableStateOf<DocumentTypeRow?>(null) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<DocumentTypeRow?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Tipos de documento del expediente")
        if (!canWrite) {
            Text(
                "Los catálogos de documentos los administra el equipo de CheckLab (catalogs.manage). Aquí puedes consultarlos.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        } else {
            LinkButton("+ Agregar tipo de documento", { creating = true })
        }
        if (state.documents.isEmpty()) Text("Sin tipos configurados.", color = Brand.Muted)
        state.documents.forEach { row ->
            CatalogRow(
                title = row.name,
                detail = if (row.required) "Obligatorio en el expediente" else "Opcional",
                status = if (row.active) "Activo" else "Inactivo",
                active = row.active,
                canEdit = canWrite,
                onEdit = { editing = row },
                onDelete = { toDelete = row },
                extra = if (!row.active && canWrite) {
                    { SmallLink("Reactivar") { vm.reactivateDocument(row) } }
                } else null,
            )
        }
    }
    if (creating) {
        DocumentTypeDialog(null, state.busy, { name, required -> vm.saveDocument(null, name, required); creating = false }, { creating = false })
    }
    editing?.let { row ->
        DocumentTypeDialog(row, state.busy, { name, required -> vm.saveDocument(row, name, required); editing = null }, { editing = null })
    }
    toDelete?.let { row ->
        ConfirmDialog(
            open = true,
            title = "Dar de baja el tipo de documento",
            message = "«${row.name}» dejará de pedirse en el expediente. Los documentos ya cargados se conservan.",
            confirm = "Dar de baja",
            danger = true,
            onConfirm = { vm.removeDocument(row); toDelete = null },
            onClose = { toDelete = null },
        )
    }
}

@Composable
private fun DocumentTypeDialog(
    existing: DocumentTypeRow?,
    busy: Boolean,
    onSave: (String, Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var required by remember(existing?.id) { mutableStateOf(existing?.required ?: false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), required) }, enabled = !busy && catalogNameProblem(name) == null) {
                Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(if (existing == null) "Nuevo tipo de documento" else "Editar tipo de documento", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Field(name, { name = it }, "Nombre")
                if (existing != null) {
                    ChoiceField(
                        label = "Obligatorio",
                        value = if (required) "true" else "false",
                        options = listOf("false" to "Opcional", "true" to "Obligatorio"),
                        onSelect = { required = it == "true" },
                    )
                }
            }
        },
    )
}

// ── Departamentos ─────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.DepartmentsCatalog(state: CatalogsState, canWrite: Boolean, vm: CatalogsViewModel) {
    var editing by remember { mutableStateOf<DepartmentRow?>(null) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<DepartmentRow?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Departamentos")
        if (!canWrite) {
            Text("Consultar la organización está disponible; administrarla requiere el permiso de departamentos.", color = Brand.Muted, fontSize = 12.sp)
        } else {
            LinkButton("+ Agregar departamento", { creating = true })
        }
        if (state.departments.isEmpty()) Text("Sin departamentos.", color = Brand.Muted)
        state.departments.forEach { row ->
            CatalogRow(
                title = row.name,
                detail = "${row.count?.users ?: 0} personas · ${row.subareas.size} subáreas",
                status = if (row.active) "Activo" else "Inactivo",
                active = row.active,
                canEdit = canWrite,
                onEdit = { editing = row },
                onDelete = { toDelete = row },
                extra = if (!row.active && canWrite) {
                    { SmallLink("Reactivar") { vm.reactivateDepartment(row) } }
                } else null,
            )
        }
    }
    if (creating) {
        NameDialog(
            title = "Nuevo departamento",
            label = "Nombre del departamento",
            initial = "",
            busy = state.busy,
            validate = { catalogNameProblem(it, min = 2) },
            onSave = { vm.saveDepartment(null, it); creating = false },
            onClose = { creating = false },
        )
    }
    editing?.let { row ->
        NameDialog(
            title = "Editar departamento",
            label = "Nombre del departamento",
            initial = row.name,
            busy = state.busy,
            validate = { catalogNameProblem(it, min = 2) },
            onSave = { vm.saveDepartment(row, it); editing = null },
            onClose = { editing = null },
        )
    }
    toDelete?.let { row ->
        ConfirmDialog(
            open = true,
            title = "Dar de baja el departamento",
            message = "«${row.name}» dejará de estar disponible para nuevas asignaciones. Si tiene personal activo, el API lo rechazará.",
            confirm = "Dar de baja",
            danger = true,
            onConfirm = { vm.removeDepartment(row); toDelete = null },
            onClose = { toDelete = null },
        )
    }
}

// ── Puestos de nómina ─────────────────────────────────────────────────────

@Composable
private fun ColumnScope.PositionsCatalog(state: CatalogsState, canWrite: Boolean, vm: CatalogsViewModel) {
    var editing by remember { mutableStateOf<PayrollPosition?>(null) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<PayrollPosition?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Puestos de nómina")
        if (!canWrite) {
            Text("Consultar los puestos está disponible; administrarlos requiere el permiso de pre-nómina.", color = Brand.Muted, fontSize = 12.sp)
        } else {
            LinkButton("+ Agregar puesto", { creating = true })
        }
        if (state.positions.isEmpty()) Text("Sin puestos de nómina.", color = Brand.Muted)
        state.positions.forEach { row ->
            CatalogRow(
                title = row.name,
                detail = listOfNotNull(
                    row.jobTitle,
                    "Salario ${money(row.dailySalary)}/día",
                    "${row.employees.size} persona${if (row.employees.size == 1) "" else "s"}",
                ).joinToString(" · "),
                status = if (row.active) "Activo" else "Inactivo",
                active = row.active,
                canEdit = canWrite,
                onEdit = { editing = row },
                onDelete = { toDelete = row },
                extra = if (!row.active && canWrite) {
                    { SmallLink("Reactivar") { vm.togglePosition(row) } }
                } else null,
            )
        }
    }
    if (creating) {
        PositionDialog(null, state.busy, { name, job, salary, sbc -> vm.savePosition(null, name, job, salary, sbc); creating = false }, { creating = false })
    }
    editing?.let { row ->
        PositionDialog(row, state.busy, { name, job, salary, sbc -> vm.savePosition(row, name, job, salary, sbc); editing = null }, { editing = null })
    }
    toDelete?.let { row ->
        ConfirmDialog(
            open = true,
            title = "Desactivar el puesto de nómina",
            message = "«${row.name}» dejará de estar disponible; su personal queda sin puesto de nómina. El historial se conserva.",
            confirm = "Desactivar",
            danger = true,
            onConfirm = { vm.togglePosition(row); toDelete = null },
            onClose = { toDelete = null },
        )
    }
}

@Composable
private fun PositionDialog(
    existing: PayrollPosition?,
    busy: Boolean,
    onSave: (String, String, String, String) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var jobTitle by remember(existing?.id) { mutableStateOf(existing?.jobTitle.orEmpty()) }
    var salary by remember(existing?.id) { mutableStateOf(existing?.dailySalary?.toString().orEmpty()) }
    var sbc by remember(existing?.id) { mutableStateOf(existing?.sbcDaily?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, jobTitle, salary, sbc) },
                enabled = !busy && catalogNameProblem(name, min = 2) == null && dailySalaryProblem(salary) == null,
            ) { Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(if (existing == null) "Nuevo puesto de nómina" else "Editar puesto de nómina", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field(name, { name = it }, "Nombre del puesto")
                Field(jobTitle, { jobTitle = it }, "Puesto de trabajo (opcional)")
                Field(salary, { salary = it.filter { c -> c.isDigit() || c == '.' } }, "Salario diario", keyboardType = KeyboardType.Decimal)
                if (salary.isNotEmpty()) dailySalaryProblem(salary)?.let { Text(it, color = Brand.Rose, fontSize = 12.sp) }
                Field(sbc, { sbc = it.filter { c -> c.isDigit() || c == '.' } }, "SBC diario (opcional)", keyboardType = KeyboardType.Decimal)
            }
        },
    )
}

// ── Catálogos globales (géneros / tipos de sangre) ───────────────────────

@Composable
private fun ColumnScope.KindCatalog(
    title: String,
    rows: List<CatalogKindRow>,
    canManage: Boolean,
    managedByPlatform: Boolean,
    onSave: (CatalogKindRow?, String) -> Unit,
    onRemove: (CatalogKindRow) -> Unit,
) {
    var editing by remember { mutableStateOf<CatalogKindRow?>(null) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<CatalogKindRow?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow(title)
        if (!canManage || managedByPlatform) {
            Text(
                "Catálogo global de CheckLab: se consulta desde la app del cliente. Su edición la hace el equipo de plataforma.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
        if (rows.isEmpty()) Text("Sin registros.", color = Brand.Muted)
        rows.forEach { row ->
            CatalogRow(
                title = row.name,
                detail = null,
                status = if (row.active) "Activo" else "Inactivo",
                active = row.active,
                canEdit = false,
                onEdit = { editing = row },
                onDelete = { toDelete = row },
            )
        }
    }
    if (creating) {
        NameDialog(
            title = "Nuevo registro en $title",
            label = "Nombre",
            initial = "",
            busy = false,
            validate = { catalogNameProblem(it, min = 2) },
            onSave = { onSave(null, it); creating = false },
            onClose = { creating = false },
        )
    }
    editing?.let { row ->
        NameDialog(
            title = "Editar $title",
            label = "Nombre",
            initial = row.name,
            busy = false,
            validate = { catalogNameProblem(it, min = 2) },
            onSave = { onSave(row, it); editing = null },
            onClose = { editing = null },
        )
    }
    toDelete?.let { row ->
        ConfirmDialog(
            open = true,
            title = "Dar de baja",
            message = "«${row.name}» dejará de ofrecerse en los formularios. El historial se conserva.",
            confirm = "Dar de baja",
            danger = true,
            onConfirm = { onRemove(row); toDelete = null },
            onClose = { toDelete = null },
        )
    }
}

// ── Piezas compartidas ────────────────────────────────────────────────────

@Composable
private fun CatalogRow(
    title: String,
    detail: String?,
    status: String,
    active: Boolean,
    canEdit: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (!detail.isNullOrBlank()) Text(detail, color = Brand.Muted, fontSize = 12.sp)
        }
        Pill(
            status,
            if (active) Brand.MintInk else Brand.Rose,
            if (active) Brand.MintSoft else Brand.RoseSoft,
        )
        if (canEdit) {
            Spacer(Modifier.width(4.dp))
            SmallLink("Editar", onClick = onEdit)
            SmallLink("Baja", Brand.Rose, onClick = onDelete)
        }
        extra?.invoke()
    }
}

