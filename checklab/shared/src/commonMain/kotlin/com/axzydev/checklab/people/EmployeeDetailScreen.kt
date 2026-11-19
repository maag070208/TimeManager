package com.axzydev.checklab.people

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.files.DOCUMENT_MIME_TYPES
import com.axzydev.checklab.core.files.IMAGE_MIME_TYPES
import com.axzydev.checklab.core.files.rememberFilePicker
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.time.dateTimeInZone
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.core.time.timeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.CardSkeleton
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
import com.axzydev.checklab.design.Skeleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** Permiso con respaldo cuando la pantalla no tiene la sesión a mano (expediente embebido). */
internal fun allowed(me: Me?, permission: String, fallback: Boolean = false): Boolean =
    me?.can(permission) ?: fallback

private fun firstNameOf(person: Person): String {
    var value = person.name.trim()
    for (part in listOf(person.maternalSurname, person.paternalSurname, person.middleName)) {
        val piece = part?.trim().orEmpty()
        if (piece.isEmpty()) continue
        val suffix = " $piece"
        if (value.endsWith(suffix, ignoreCase = true)) value = value.dropLast(suffix.length).trim()
    }
    return value.ifBlank { person.name }
}

private fun formatDateOnly(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val parts = value.take(10).split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else value
}

data class EmployeeState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val profile: Person? = null,
    val documents: List<EmployeeDocument> = emptyList(),
    val documentTypes: List<DocumentType> = emptyList(),
    val genders: List<CatalogItem> = emptyList(),
    val bloodTypes: List<CatalogItem> = emptyList(),
    val departments: List<Department> = emptyList(),
    val overview: EmployeeOverview? = null,
    val punches: PunchHistory? = null,
    val punchDays: Int = 14,
    val punchLoading: Boolean = false,
)

/** Ficha del empleado: expediente, actividad, checadas y alta/baja. */
class EmployeeViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(EmployeeState())
    val state: StateFlow<EmployeeState> = _state.asStateFlow()

    private var id = ""
    private var timezone = "America/Mexico_City"

    fun setTimezone(tz: String) {
        if (tz.isNotBlank()) timezone = tz
    }

    fun open(newId: String) {
        if (id == newId && _state.value.profile != null) return
        id = newId
        refresh()
    }

    fun refresh() {
        if (id.isBlank()) return
        _state.update { it.copy(loading = it.profile == null, error = null) }
        viewModelScope.launch {
            try {
                val profile = api.profile(id)
                val documents = runCatching { api.documents(id) }.getOrDefault(emptyList())
                val types = runCatching { api.documentTypes() }.getOrDefault(emptyList())
                val genders = runCatching { api.genders() }.getOrDefault(emptyList())
                val bloods = runCatching { api.bloodTypes() }.getOrDefault(emptyList())
                val departments = runCatching { api.departments() }.getOrDefault(emptyList())
                val overview = runCatching { api.overview(id) }.getOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        profile = profile,
                        documents = documents,
                        documentTypes = types,
                        genders = genders,
                        bloodTypes = bloods,
                        departments = departments,
                        overview = overview,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun loadPunches(days: Int) {
        if (id.isBlank() || _state.value.punchLoading) return
        _state.update { it.copy(punchDays = days, punchLoading = true) }
        viewModelScope.launch {
            try {
                val to = tenantToday(timezone).toString()
                val from = shiftDateKey(to, -(days - 1))
                val history = api.punches(id, from, to)
                _state.update { it.copy(punchLoading = false, punches = history) }
            } catch (e: ApiException) {
                _state.update { it.copy(punchLoading = false, error = e.message) }
            }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null, notice = null) }

    fun removeDocument(docId: String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.removeDocument(id, docId)
                _state.update {
                    it.copy(busy = false, notice = "Documento eliminado.", documents = it.documents.filter { doc -> doc.id != docId })
                }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    /** Sube la foto del expediente y recarga la ficha para mostrar la nueva. */
    fun uploadPhoto(file: com.axzydev.checklab.core.files.PickedFile) {
        if (id.isBlank() || _state.value.busy) return
        val problem = photoUploadProblem(file)
        if (problem != null) {
            _state.update { it.copy(error = problem) }
            return
        }
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.uploadPhoto(id, file)
                val profile = api.profile(id)
                _state.update { it.copy(busy = false, profile = profile, notice = "Foto actualizada.") }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    /** Sube un documento al tipo elegido del expediente. */
    fun uploadDocument(documentTypeId: String, file: com.axzydev.checklab.core.files.PickedFile) {
        if (id.isBlank() || _state.value.busy) return
        val problem = documentUploadProblem(file)
        if (problem != null) {
            _state.update { it.copy(error = problem) }
            return
        }
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val document = api.uploadDocument(id, documentTypeId, file)
                _state.update {
                    it.copy(busy = false, notice = "Documento subido.", documents = listOf(document) + it.documents)
                }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun saveProfile(input: ProfileUpdate, discounts: List<EmployeeDiscount>, onSaved: () -> Unit) {
        if (id.isBlank() || _state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.updateProfile(id, input)
                val updated = api.setDiscounts(id, discounts)
                _state.update { it.copy(busy = false, profile = updated, notice = "Expediente actualizado.") }
                onSaved()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun deactivate(reason: String, onDone: () -> Unit = {}) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.deactivate(id, reason)
                _state.update { it.copy(busy = false, notice = "Baja registrada.", profile = it.profile?.copy(active = false, deactivationReason = reason)) }
                onDone()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun reactivate() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.reactivate(id)
                _state.update { it.copy(busy = false, notice = "Persona reactivada.", profile = it.profile?.copy(active = true, deactivationReason = null)) }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

// ── Ficha del empleado con pestañas ───────────────────────────────────────

@Composable
fun ColumnScope.EmployeeDetailContent(
    id: String,
    me: Me?,
    timezone: String,
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onAccount: () -> Unit,
    onHistory: () -> Unit,
    vm: EmployeeViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable(id) { mutableStateOf(0) }
    var askDeactivate by rememberSaveable { mutableStateOf(false) }
    var photoProblem by remember { mutableStateOf<String?>(null) }
    val openPhotoPicker = rememberFilePicker(IMAGE_MIME_TYPES) { file ->
        if (file != null) {
            val problem = photoUploadProblem(file)
            photoProblem = problem
            if (problem == null) vm.uploadPhoto(file)
        }
    }
    LaunchedEffect(id) { vm.setTimezone(timezone); vm.open(id) }

    LinkButton("‹ Volver al personal", onBack)
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    photoProblem?.let { Notice(it) }
    if (state.error != null && state.profile == null) SecondaryButton("Reintentar", vm::refresh)
    if (state.loading && state.profile == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    val profile = state.profile
    if (profile == null) {
        Notice("No se pudo leer el expediente.")
        return
    }

    val canEdit = allowed(me, "hr.records", fallback = true)
    val canAccount = allowed(me, "users.edit")
    val canHistory = allowed(me, "users.view")
    val canPunch = allowed(me, "time_clock.view")
    val canDeactivate = allowed(me, "hr.records", fallback = true) || allowed(me, "users.edit")

    EmployeeHeader(profile, canEdit, canAccount, canHistory, onEditProfile, onAccount, onHistory, onChangePhoto = { photoProblem = null; openPhotoPicker() })
    state.overview?.let { o ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Documentos", "${o.summary.documents}", Modifier.weight(1f))
            Kpi("Faltan", "${o.summary.missingRequiredDocuments}", Modifier.weight(1f), accent = if (o.summary.missingRequiredDocuments > 0) Brand.Rose else Brand.MintInk)
            Kpi("Checadas 30 d", "${o.summary.punchesLast30Days}", Modifier.weight(1f))
        }
    }
    if (canDeactivate) {
        if (profile.active) {
            SecondaryButton("Dar de baja a ${profile.name}", { askDeactivate = true })
        } else {
            profile.deactivationReason?.let { Text("Motivo de la baja: $it", color = Brand.Muted, fontSize = 13.sp) }
            PrimaryButton("Reactivar a la persona", vm::reactivate, busy = state.busy)
        }
    }

    val tabs = buildList {
        add("Actividad")
        add("Documentos")
        if (canPunch) add("Reloj")
        add("Datos")
    }
    if (tab >= tabs.size) tab = 0
    PillTabs(tabs, tab, { tab = it })
    when (tabs.getOrNull(tab)) {
        "Actividad" -> ActivityTab(state, vm, timezone, onOpenClock = { tab = tabs.indexOf("Reloj").coerceAtLeast(0); vm.loadPunches(state.punchDays) })
        "Documentos" -> DocumentsTab(state, vm)
        "Reloj" -> ClockTab(state, vm, timezone)
        "Datos" -> DataTab(state, canEdit, onEditProfile)
        else -> Unit
    }
    DeactivateDialog(askDeactivate, profile.name, state.busy, { reason ->
        askDeactivate = false
        vm.deactivate(reason)
    }, { askDeactivate = false })
}

@Composable
private fun ColumnScope.EmployeeHeader(
    profile: Person,
    canEdit: Boolean,
    canAccount: Boolean,
    canHistory: Boolean,
    onEditProfile: () -> Unit,
    onAccount: () -> Unit,
    onHistory: () -> Unit,
    onChangePhoto: () -> Unit,
) {
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(profile.name, profile.photoUrl, 64)
            Column(Modifier.weight(1f)) {
                Text(profile.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(profile.jobTitle, profile.department?.name, profile.employeeNumber?.let { "#$it" }).joinToString(" · ").ifBlank { "Sin puesto ni área" },
                    color = Brand.Muted,
                    fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(
                        if (profile.active) "Activo" else "De baja",
                        if (profile.active) Brand.MintInk else Brand.Rose,
                        if (profile.active) Brand.MintSoft else Brand.RoseSoft,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canEdit) SmallLink("Cambiar foto", onClick = onChangePhoto)
            if (canEdit) SmallLink("Editar datos", onClick = onEditProfile)
            if (canAccount) SmallLink("Cuenta", onClick = onAccount)
            if (canHistory) SmallLink("Historial", onClick = onHistory)
        }
        Text("Foto: JPG, PNG o WEBP, máximo 10 MB.", color = Brand.Muted, fontSize = 11.5.sp)
    }
}

@Composable
private fun ColumnScope.ActivityTab(state: EmployeeState, vm: EmployeeViewModel, timezone: String, onOpenClock: () -> Unit) {
    val overview = state.overview
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Actividad")
        if (overview == null) {
            Skeleton(Modifier.fillMaxWidth(), 40)
            Skeleton(Modifier.fillMaxWidth(0.7f), 40)
        } else {
            InfoRow("Horario vigente", overview.schedule?.name ?: "Sin horario")
            InfoRow("Checadas (30 días)", "${overview.summary.punchesLast30Days}")
            InfoRow("Actas (último año)", "${overview.summary.disciplinaryReportsLastYear}")
            InfoRow("Documentos", "${overview.summary.documents} · faltan ${overview.summary.missingRequiredDocuments} obligatorios")
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Checadas recientes")
        val punches = overview?.punches.orEmpty()
        if (punches.isEmpty()) Text("Sin checadas recientes.", color = Brand.Muted)
        punches.take(6).forEach { punch ->
            ListRow(
                title = "${
                    if (punch.source == "WEB" || punch.source == "APP") punchSourceLabel(punch.source.orEmpty()) else punchMethodLabel(punch.method)
                } · ${dateTimeInZone(punch.occurredAt, timezone) ?: punch.occurredAt.take(16)}",
                detail = punch.clock,
                status = if (punch.source == "WEB" || punch.source == "APP") null else "Reloj",
                statusColor = Brand.Muted,
                statusTint = Brand.Paper,
            )
        }
        if (punches.isNotEmpty()) LinkButton("Ver todo el historial de checadas", onOpenClock)
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Documentos recientes")
        val docs = overview?.documents.orEmpty()
        if (docs.isEmpty()) Text("Sin documentos cargados.", color = Brand.Muted)
        docs.forEach { d ->
            ListRow(title = d.type ?: d.name, detail = "${d.name} · ${d.uploadedAt?.take(10).orEmpty()}")
        }
    }
}

@Composable
private fun ColumnScope.DocumentsTab(state: EmployeeState, vm: EmployeeViewModel) {
    val uri = LocalUriHandler.current
    val delivered = state.documents.groupBy { it.documentTypeId }
    var uploadType by remember { mutableStateOf<DocumentType?>(null) }
    var documentProblem by remember { mutableStateOf<String?>(null) }
    val openDocumentPicker = rememberFilePicker(DOCUMENT_MIME_TYPES) { file ->
        val type = uploadType
        uploadType = null
        if (file != null && type != null) {
            val problem = documentUploadProblem(file)
            documentProblem = problem
            if (problem == null) vm.uploadDocument(type.id, file)
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Documentos del expediente")
        if (state.documentTypes.isEmpty()) Text("El catálogo de documentos está vacío.", color = Brand.Muted)
        state.documentTypes.forEach { type ->
            val files = delivered[type.id].orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(type.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (files.isEmpty()) "Pendiente" else "${files.size} archivo(s)",
                        color = if (files.isEmpty() && type.required) Brand.Rose else Brand.Muted,
                        fontSize = 12.sp,
                    )
                }
                if (type.required) Pill("Obligatorio", Brand.Rose, Brand.RoseSoft)
                SmallLink("Subir") { uploadType = type; documentProblem = null; openDocumentPicker() }
            }
            files.forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(file.originalName, fontSize = 13.sp)
                        Text(file.createdAt?.take(10).orEmpty(), color = Brand.Muted, fontSize = 11.sp)
                    }
                    if (file.url.isNotBlank()) SmallLink("Ver") { uri.openUri(file.url) }
                    SmallLink("Borrar", Brand.Rose) { vm.removeDocument(file.id) }
                }
            }
        }
        documentProblem?.let { Notice(it) }
        Text("Puedes subir PDF o imagen (JPG, PNG, WEBP), máximo 15 MB.", color = Brand.Muted, fontSize = 11.5.sp)
    }
}

@Composable
private fun ColumnScope.ClockTab(state: EmployeeState, vm: EmployeeViewModel, timezone: String) {
    val uri = LocalUriHandler.current
    var openPunch by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (state.punches == null) vm.loadPunches(state.punchDays) }
    PillTabs(listOf("7 días", "14 días", "30 días", "90 días"), listOf(7, 14, 30, 90).indexOf(state.punchDays).coerceAtLeast(0), {
        vm.loadPunches(listOf(7, 14, 30, 90)[it])
    })
    if (state.punchLoading && state.punches == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    val punches = state.punches?.punches.orEmpty().sortedByDescending { it.occurredAt }
    if (punches.isEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) { Text("Sin checadas en el rango.", color = Brand.Muted) }
        return
    }
    punches.groupBy { dateKeyInZone(it.occurredAt, timezone) ?: it.occurredAt.take(10) }.forEach { (day, rows) ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow(day)
            rows.sortedBy { it.occurredAt }.forEach { punch ->
                val opened = openPunch == punch.id
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { openPunch = if (opened) null else punch.id }
                            .padding(vertical = 6.dp),
                    ) {
                        Text(
                            "${timeInZone(punch.occurredAt, timezone) ?: "--:--"} · ${punchTypeLabel(punch.type)}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Text(
                            listOfNotNull(
                                punchSourceLabel(punch.source),
                                punch.method?.let { punchMethodLabel(it) },
                                punch.clock,
                                punchWorkModeLabel(punch.workMode).ifBlank { null },
                            ).joinToString(" · "),
                            color = Brand.Muted,
                            fontSize = 12.sp,
                        )
                    }
                    if (punch.location != null) SmallLink("Mapa") {
                        uri.openUri("https://www.google.com/maps/search/?api=1&query=${punch.location.latitude},${punch.location.longitude}")
                    }
                }
                if (opened) {
                    Column(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp)) {
                        punch.location?.let {
                            Text("Ubicación: ${it.latitude.toString().take(8)}, ${it.longitude.toString().take(9)}", color = Brand.Muted, fontSize = 12.sp)
                        }
                        punch.clientReportedAt?.let {
                            Text("Hora del dispositivo: ${timeInZone(it, timezone) ?: it.take(16)}", color = Brand.Muted, fontSize = 12.sp)
                        }
                        punch.note?.let { Text("Nota: $it", color = Brand.Muted, fontSize = 12.sp) }
                        punch.adjustments.forEach { adjustment ->
                            Text(
                                "${adjustmentStatusLabel(adjustment.status)} · ${adjustment.reason}",
                                color = if (adjustment.status == "APPROVED") Brand.MintInk else Brand.AmberInk,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DataTab(state: EmployeeState, canEdit: Boolean, onEditProfile: () -> Unit) {
    val profile = state.profile ?: return
    val groups = listOf(
        "Identidad" to listOf(
            "Segundo nombre" to profile.middleName,
            "Apellido paterno" to profile.paternalSurname,
            "Apellido materno" to profile.maternalSurname,
            "Fecha de nacimiento" to formatDateOnly(profile.birthDate),
            "Género" to profile.gender?.name,
        ),
        "Contacto" to listOf(
            "Teléfono personal" to profile.personalPhone,
            "Teléfono de la empresa" to profile.workPhone,
            "Correo" to profile.email,
            "Contacto de emergencia" to profile.emergencyContactName,
            "Teléfono de emergencia" to profile.emergencyContactPhone,
            "Parentesco" to profile.emergencyContactRelationship,
        ),
        "Domicilio" to listOf(
            "Calle" to profile.streetAddress,
            "Colonia" to profile.neighborhood,
            "Código postal" to profile.postalCode,
            "Ciudad" to profile.city,
            "Estado" to profile.addressState,
            "País" to profile.country,
        ),
        "Datos fiscales" to listOf(
            "RFC" to profile.rfc,
            "CURP" to profile.curp,
            "NSS" to profile.nss,
        ),
        "Datos médicos" to listOf(
            "Tipo de sangre" to profile.bloodType?.name,
            "Condiciones médicas" to profile.medicalConditions,
            "Alergias" to profile.allergies,
        ),
        "Datos laborales" to listOf(
            "Número de empleado" to profile.employeeNumber,
            "Puesto" to profile.jobTitle,
            "Departamento" to profile.department?.name,
            "Subárea" to profile.subarea?.name,
            "Fecha de ingreso" to formatDateOnly(profile.hireDate),
            "Modo de checada" to checkinModeLabel(profile.checkinMode),
        ),
    )
    val all = groups.flatMap { it.second }
    val filled = all.count { !it.second.isNullOrBlank() }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Expediente")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Datos completos", "$filled/${all.size}", Modifier.weight(1f), accent = Brand.MintInk)
            Kpi("Descuentos", "${profile.discounts.size}", Modifier.weight(1f))
        }
        if (canEdit) LinkButton("Editar los datos del expediente", onEditProfile)
    }
    groups.forEach { (title, items) ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow(title)
            items.forEach { (label, value) -> DetailBit(label, value) }
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Descuentos")
        if (profile.discounts.isEmpty()) Text("Sin descuentos configurados.", color = Brand.Muted)
        profile.discounts.forEach { d -> InfoRow(discountLabel(d.type), d.note?.ifBlank { "Configurado" } ?: "Configurado") }
    }
}

// ── Edición del expediente ────────────────────────────────────────────────

private data class EditForm(
    val name: String = "",
    val middleName: String = "",
    val paternalSurname: String = "",
    val maternalSurname: String = "",
    val email: String = "",
    val employeeNumber: String = "",
    val jobTitle: String = "",
    val checkinMode: String = "HYBRID",
    val departmentId: String = "",
    val subareaId: String = "",
    val genderId: String = "",
    val bloodTypeId: String = "",
    val birthDate: String = "",
    val hireDate: String = "",
    val rfc: String = "",
    val curp: String = "",
    val nss: String = "",
    val streetAddress: String = "",
    val neighborhood: String = "",
    val postalCode: String = "",
    val city: String = "",
    val addressState: String = "",
    val country: String = "México",
    val personalPhone: String = "",
    val workPhone: String = "",
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val emergencyContactRelationship: String = "",
    val medicalConditions: String = "",
    val allergies: String = "",
)

private fun editFormOf(p: Person): EditForm = EditForm(
    name = firstNameOf(p),
    middleName = p.middleName.orEmpty(),
    paternalSurname = p.paternalSurname.orEmpty(),
    maternalSurname = p.maternalSurname.orEmpty(),
    email = p.email.orEmpty(),
    employeeNumber = p.employeeNumber.orEmpty(),
    jobTitle = p.jobTitle.orEmpty(),
    checkinMode = p.checkinMode ?: "HYBRID",
    departmentId = p.department?.id.orEmpty(),
    subareaId = p.subarea?.id.orEmpty(),
    genderId = p.gender?.id.orEmpty(),
    bloodTypeId = p.bloodType?.id.orEmpty(),
    birthDate = p.birthDate.orEmpty(),
    hireDate = p.hireDate.orEmpty(),
    rfc = p.rfc.orEmpty(),
    curp = p.curp.orEmpty(),
    nss = p.nss.orEmpty(),
    streetAddress = p.streetAddress.orEmpty(),
    neighborhood = p.neighborhood.orEmpty(),
    postalCode = p.postalCode.orEmpty(),
    city = p.city.orEmpty(),
    addressState = p.addressState.orEmpty(),
    country = p.country ?: "México",
    personalPhone = p.personalPhone.orEmpty(),
    workPhone = p.workPhone.orEmpty(),
    emergencyContactName = p.emergencyContactName.orEmpty(),
    emergencyContactPhone = p.emergencyContactPhone.orEmpty(),
    emergencyContactRelationship = p.emergencyContactRelationship.orEmpty(),
    medicalConditions = p.medicalConditions.orEmpty(),
    allergies = p.allergies.orEmpty(),
)

@Composable
fun ColumnScope.EmployeeProfileEditContent(
    id: String,
    me: Me?,
    timezone: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: EmployeeViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(id) { vm.setTimezone(timezone); vm.open(id) }
    var form by remember { mutableStateOf<EditForm?>(null) }
    var discounts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(state.profile?.id) {
        state.profile?.let { p ->
            form = editFormOf(p)
            discounts = p.discounts.associate { it.type to (it.note ?: "") }
        }
    }
    LinkButton("‹ Cancelar", onBack)
    state.notice?.let { Notice(it, error = false) }
    state.error?.let { Notice(it) }
    val current = form
    if (current == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    val hasClock = me?.tenant?.punchChannels?.contains("CLOCK") ?: true
    val department = state.departments.firstOrNull { it.id == current.departmentId }
    val subareas = department?.subareas.orEmpty()
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var local by remember { mutableStateOf(current) }
    LaunchedEffect(current) { local = current }

    fun set(update: EditForm) {
        local = update
        form = update
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Identidad")
        Field(local.name, { set(local.copy(name = it)) }, "Nombre")
        Field(local.middleName, { set(local.copy(middleName = it)) }, "Segundo nombre")
        Field(local.paternalSurname, { set(local.copy(paternalSurname = it)) }, "Apellido paterno")
        Field(local.maternalSurname, { set(local.copy(maternalSurname = it)) }, "Apellido materno")
        ChoiceField(
            "Género",
            current.genderId,
            options = listOf("" to "Sin especificar") + state.genders.map { it.id to it.name },
            onSelect = { set(local.copy(genderId = it)) },
        )
        ChoiceField(
            "Tipo de sangre",
            current.bloodTypeId,
            options = listOf("" to "Sin especificar") + state.bloodTypes.map { it.id to it.name },
            onSelect = { set(local.copy(bloodTypeId = it)) },
        )
        DateField("Fecha de nacimiento", current.birthDate, { set(local.copy(birthDate = it)) })
        LongField("Condiciones médicas", current.medicalConditions, { set(local.copy(medicalConditions = it)) })
        LongField("Alergias", current.allergies, { set(local.copy(allergies = it)) })
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Datos laborales")
        Field(local.employeeNumber, { set(local.copy(employeeNumber = it.trim())) }, "Número de empleado")
        Field(local.jobTitle, { set(local.copy(jobTitle = it)) }, "Puesto")
        ChoiceField(
            "Departamento",
            current.departmentId,
            options = listOf("" to "Sin asignar") + state.departments.filter { it.active }.map { it.id to it.name },
            onSelect = { set(local.copy(departmentId = it, subareaId = "")) },
        )
        ChoiceField(
            "Subárea",
            current.subareaId,
            options = listOf("" to "Sin asignar") + subareas.map { it.id to it.name },
            onSelect = { set(local.copy(subareaId = it)) },
            enabled = subareas.isNotEmpty(),
        )
        if (hasClock) {
            ChoiceField(
                "Modo de checada",
                current.checkinMode,
                options = listOf("WEB" to "Solo checada web", "CLOCK" to "Solo reloj físico", "HYBRID" to "Híbrido: web y reloj"),
                onSelect = { set(local.copy(checkinMode = it)) },
            )
        }
        DateField("Fecha de ingreso", current.hireDate, { set(local.copy(hireDate = it)) })
        Field(local.rfc, { set(local.copy(rfc = it.uppercase())) }, "RFC")
        Field(local.curp, { set(local.copy(curp = it.uppercase())) }, "CURP")
        Field(local.nss, { set(local.copy(nss = it)) }, "NSS")
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Contacto y domicilio")
        Field(local.personalPhone, { set(local.copy(personalPhone = it)) }, "Teléfono personal", keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
        Field(local.workPhone, { set(local.copy(workPhone = it)) }, "Teléfono de la empresa", keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
        Field(local.email, { set(local.copy(email = it.trim())) }, "Correo electrónico", keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        Field(local.streetAddress, { set(local.copy(streetAddress = it)) }, "Calle")
        Field(local.neighborhood, { set(local.copy(neighborhood = it)) }, "Colonia")
        Field(local.postalCode, { set(local.copy(postalCode = it)) }, "Código postal", keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
        Field(local.city, { set(local.copy(city = it)) }, "Ciudad")
        Field(local.addressState, { set(local.copy(addressState = it)) }, "Estado")
        Field(local.country, { set(local.copy(country = it)) }, "País")
        Field(local.emergencyContactName, { set(local.copy(emergencyContactName = it)) }, "Contacto de emergencia")
        Field(local.emergencyContactPhone, { set(local.copy(emergencyContactPhone = it)) }, "Teléfono de emergencia", keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
        Field(local.emergencyContactRelationship, { set(local.copy(emergencyContactRelationship = it)) }, "Parentesco")
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Descuentos")
        listOf("INFONAVIT", "IMSS", "CHILD_SUPPORT").forEach { type ->
            val note = discounts[type]
            if (note == null) {
                SecondaryButton("Agregar ${discountLabel(type)}", { discounts = discounts + (type to "") })
            } else {
                Field(note, { discounts = discounts + (type to it) }, discountLabel(type))
                SmallLink("Quitar", Brand.Rose) { discounts = discounts - type }
            }
        }
    }
    errors.values.firstOrNull()?.let { Notice(it) }
    ButtonPair(
        primary = if (state.busy) "Guardando…" else "Guardar cambios",
        onPrimary = {
            val e = buildMap {
                nameProblem(local.name)?.let { put("name", it) }
                emailProblem(local.email)?.let { put("email", it) }
                employeeNumberProblem(local.employeeNumber, required = false)?.let { put("employeeNumber", it) }
                jobTitleProblem(local.jobTitle)?.let { put("jobTitle", it) }
                rfcProblem(local.rfc)?.let { put("rfc", it) }
                curpProblem(local.curp)?.let { put("curp", it) }
                nssProblem(local.nss)?.let { put("nss", it) }
                postalProblem(local.postalCode)?.let { put("postalCode", it) }
                phoneProblem(local.personalPhone)?.let { put("personalPhone", it) }
                phoneProblem(local.workPhone)?.let { put("workPhone", it) }
                phoneProblem(local.emergencyContactPhone)?.let { put("emergencyContactPhone", it) }
            }
            errors = e
            if (e.isEmpty()) {
                vm.saveProfile(
                    ProfileUpdate(
                        name = local.name.trim(),
                        middleName = local.middleName.trim().ifBlank { null },
                        paternalSurname = local.paternalSurname.trim().ifBlank { null },
                        maternalSurname = local.maternalSurname.trim().ifBlank { null },
                        email = local.email.trim().ifBlank { null },
                        employeeNumber = local.employeeNumber.trim().ifBlank { null },
                        jobTitle = local.jobTitle.trim().ifBlank { null },
                        checkinMode = if (hasClock) local.checkinMode else null,
                        departmentId = local.departmentId.ifBlank { null },
                        subareaId = local.subareaId.ifBlank { null },
                        genderId = local.genderId.ifBlank { null },
                        bloodTypeId = local.bloodTypeId.ifBlank { null },
                        medicalConditions = local.medicalConditions.trim().ifBlank { null },
                        allergies = local.allergies.trim().ifBlank { null },
                        birthDate = local.birthDate.ifBlank { null },
                        hireDate = local.hireDate.ifBlank { null },
                        rfc = local.rfc.trim().ifBlank { null },
                        curp = local.curp.trim().ifBlank { null },
                        nss = local.nss.trim().ifBlank { null },
                        streetAddress = local.streetAddress.trim().ifBlank { null },
                        neighborhood = local.neighborhood.trim().ifBlank { null },
                        postalCode = local.postalCode.trim().ifBlank { null },
                        city = local.city.trim().ifBlank { null },
                        addressState = local.addressState.trim().ifBlank { null },
                        country = local.country.trim().ifBlank { null },
                        personalPhone = local.personalPhone.trim().ifBlank { null },
                        workPhone = local.workPhone.trim().ifBlank { null },
                        emergencyContactName = local.emergencyContactName.trim().ifBlank { null },
                        emergencyContactPhone = local.emergencyContactPhone.trim().ifBlank { null },
                        emergencyContactRelationship = local.emergencyContactRelationship.trim().ifBlank { null },
                    ),
                    discounts.filterValues { it.isNotBlank() }.map { (type, note) -> EmployeeDiscount(type, note.trim()) },
                    onSaved,
                )
            }
        },
        secondary = "Cancelar",
        onSecondary = onBack,
        busy = state.busy,
    )
}
