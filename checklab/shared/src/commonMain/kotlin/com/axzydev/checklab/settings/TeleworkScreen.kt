package com.axzydev.checklab.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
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
import com.axzydev.checklab.design.Radius
import kotlinx.serialization.json.JsonObject
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val TELEWORK_TABS = listOf("Política", "Registros", "Checklists", "Comunicaciones")
private val REGISTRATION_FILTERS = listOf("Activos", "Terminados", "Todos")
private val MODE_ORDER = listOf("REMOTO", "HIBRIDO", "CAMPO")
private val CHANNEL_ORDER = listOf("CALL", "MESSAGE", "EMAIL", "OTHER")

internal val TELEWORK_MODE_LABELS = mapOf("REMOTO" to "Remoto", "HIBRIDO" to "Híbrido", "CAMPO" to "Campo")
internal val TELEWORK_STATUS_LABELS = mapOf("ACTIVE" to "Activo", "ENDED" to "Terminado")
internal val CHECKLIST_KIND_LABELS = mapOf("INITIAL" to "Inicial", "PERIODIC" to "Periódico")
internal val CONTACT_CHANNEL_LABELS = mapOf("CALL" to "Llamada", "MESSAGE" to "Mensaje", "EMAIL" to "Correo", "OTHER" to "Otro")

internal fun teleworkModeLabel(mode: String): String = TELEWORK_MODE_LABELS[mode] ?: mode
internal fun teleworkStatusLabel(status: String): String = TELEWORK_STATUS_LABELS[status] ?: status
internal fun checklistKindLabel(kind: String): String = CHECKLIST_KIND_LABELS[kind] ?: kind
internal fun contactChannelLabel(channel: String): String = CONTACT_CHANNEL_LABELS[channel] ?: channel

/** Secciones obligatorias de la política (NOM-037 5.2), como las valida el API. */
internal val TELEWORK_POLICY_SECTIONS = listOf("horario", "desconexion", "riesgos", "equipo", "lactancia", "reversibilidad")

private val TELEWORK_SECTION_LABELS = mapOf(
    "horario" to "horario",
    "desconexion" to "desconexión",
    "riesgos" to "riesgos",
    "equipo" to "equipo",
    "lactancia" to "lactancia",
    "reversibilidad" to "reversibilidad",
)

/** Sin acentos y en minúsculas, como `normalizeText` del servicio. */
internal fun normalizeTeleworkText(text: String): String =
    text.lowercase().map { if (it in "áàäâã") 'a' else if (it in "éèëê") 'e' else if (it in "íìïî") 'i' else if (it in "óòöôõ") 'o' else if (it in "úùüû") 'u' else it }
        .joinToString("")

/** Local: mismas reglas que `PUT /nom/telework/policy` para el texto de la política. */
internal fun teleworkPolicyProblem(text: String, current: String?): String? {
    val clean = text.trim()
    if (clean == current?.trim()) return null
    val normalized = normalizeTeleworkText(clean)
    val missing = TELEWORK_POLICY_SECTIONS.filter { !normalized.contains(it) }
    if (missing.isEmpty()) return null
    return "A la política le falta: ${missing.joinToString(", ") { TELEWORK_SECTION_LABELS[it] ?: it }}."
}

/** Campos de la política; el aviso de privacidad se edita en Convenios y acuerdos. */
data class TeleworkPolicyForm(
    val teleworkPolicy: String,
    val disconnectPolicy: String,
    val equipmentPolicy: String,
    val returnToOfficePolicy: String,
) {
    companion object {
        fun from(policy: TeleworkPolicy) = TeleworkPolicyForm(
            policy.teleworkPolicy.orEmpty(),
            policy.disconnectPolicy.orEmpty(),
            policy.equipmentPolicy.orEmpty(),
            policy.returnToOfficePolicy.orEmpty(),
        )
    }
}

/** Solo viaja lo que cambió; el aviso de privacidad nunca se toca desde aquí. */
internal fun policyUpdateBody(current: TeleworkPolicy, form: TeleworkPolicyForm): JsonObject {
    val changes = buildMap {
        if (form.teleworkPolicy.trim() != current.teleworkPolicy.orEmpty().trim()) put("teleworkPolicy", form.teleworkPolicy.trim())
        if (form.disconnectPolicy.trim() != current.disconnectPolicy.orEmpty().trim()) put("disconnectPolicy", form.disconnectPolicy.trim())
        if (form.equipmentPolicy.trim() != current.equipmentPolicy.orEmpty().trim()) put("equipmentPolicy", form.equipmentPolicy.trim())
        if (form.returnToOfficePolicy.trim() != current.returnToOfficePolicy.orEmpty().trim()) put("returnToOfficePolicy", form.returnToOfficePolicy.trim())
    }
    return JsonObject(changes.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) })
}

/** Teletrabajador activo al que ya le toca (o nunca tuvo) checklist del lugar de trabajo. */
data class PendingChecklist(val registration: TeleworkRegistration, val reason: String)

internal fun pendingChecklists(data: TeleworkAdminData, today: String): List<PendingChecklist> =
    data.registrations.filter { it.status == "ACTIVE" }.mapNotNull { registration ->
        val last = registration.lastChecklist
        val due = registration.nextPeriodicDueAt?.take(10)
        when {
            last == null -> PendingChecklist(registration, "Sin checklist inicial")
            due != null && due <= today -> PendingChecklist(registration, "Revisión periódica vencida el $due")
            else -> null
        }
    }

@Composable
private fun currentMe(): Me? {
    val session: SessionRepository = koinInject()
    val state by session.state.collectAsState()
    return (state as? SessionState.SignedIn)?.me
}

@Composable
fun ColumnScope.TeleworkAdminContent(vm: TeleworkAdminViewModel = koinViewModel()) {
    val me = currentMe()
    val state by vm.state.collectAsState()
    val matches by vm.matches.collectAsState()
    val peopleError by vm.peopleError.collectAsState()
    val canWrite = me?.can("time_clock.write") == true
    val today = tenantToday(me?.tenant?.timezone).toString()
    var tab by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        vm.load()
        vm.loadPeople()
    }
    PillTabs(TELEWORK_TABS, tab, { tab = it })
    ListFrame(state) { data ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("Teletrabajadores", "${data.registrations.count { it.status == "ACTIVE" }}", Modifier.weight(1f))
            Kpi("Checklists", "${data.checklists.size}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("Por revisar", "${pendingChecklists(data, today).size}", Modifier.weight(1f), accent = Brand.AmberInk, tint = Brand.AmberSoft)
            Kpi("Política", "v${data.policy.policyVersion}", Modifier.weight(1f))
        }
        peopleError?.let { Notice("No se pudo cargar el directorio de personas: $it") }
        when (tab) {
            0 -> PolicyTab(data.policy, canWrite, state.busy, vm::savePolicy)
            1 -> RegistrationsTab(data, canWrite, state.busy, matches, vm::searchPeople, vm::register, vm::end)
            2 -> ChecklistsTab(data, today)
            else -> ContactsTab(data, canWrite, state.busy, matches, vm::searchPeople, vm::registerContact)
        }
    }
}

@Composable
private fun ColumnScope.PolicyTab(policy: TeleworkPolicy, canWrite: Boolean, busy: Boolean, onSave: (JsonObject) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var form by remember(policy, editing) { mutableStateOf(TeleworkPolicyForm.from(policy)) }
    var problem by remember(policy, editing) { mutableStateOf<String?>(null) }

    if (!editing) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Política del cliente")
            InfoRow("Versión de la política", "v${policy.policyVersion}")
            InfoRow("Versión del aviso de privacidad", "v${policy.privacyNoticeVersion}")
            InfoRow("Actualizada", policy.policiesUpdatedAt?.take(10) ?: "Sin publicar")
            Text(
                "Al guardar, la versión sube y el personal teletrabajador debe aceptar los textos de nuevo.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
        val texts = listOf(
            "Política de teletrabajo" to policy.teleworkPolicy,
            "Desconexión digital" to policy.disconnectPolicy,
            "Equipo de trabajo" to policy.equipmentPolicy,
            "Regreso a presencial" to policy.returnToOfficePolicy,
        )
        texts.forEach { (label, text) ->
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow(label)
                Text(text?.takeIf { it.isNotBlank() } ?: "Sin definir. Usa Editar política para capturarlo.", color = if (text.isNullOrBlank()) Brand.Muted else Brand.Ink, fontSize = 13.sp)
            }
        }
        BentoCard(Modifier.fillMaxWidth()) {
            Text(
                "El aviso de privacidad se administra en Convenios y acuerdos › Aviso de privacidad, para que el personal lo acepte una sola vez.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
        if (canWrite) PrimaryButton("Editar política", { editing = true }) else Notice("Puedes consultar la política; editarla requiere el permiso de configuración.", error = false)
        return
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Editar política")
        MultilineField(form.teleworkPolicy, { form = form.copy(teleworkPolicy = it) }, "Política de teletrabajo (horario, desconexión, riesgos, equipo, lactancia y reversibilidad)")
        MultilineField(form.disconnectPolicy, { form = form.copy(disconnectPolicy = it) }, "Desconexión digital")
        MultilineField(form.equipmentPolicy, { form = form.copy(equipmentPolicy = it) }, "Equipo de trabajo")
        MultilineField(form.returnToOfficePolicy, { form = form.copy(returnToOfficePolicy = it) }, "Regreso a presencial")
        Text("La política debe mencionar horario, desconexión, riesgos, equipo, lactancia y reversibilidad.", color = Brand.Muted, fontSize = 12.sp)
    }
    problem?.let { Notice(it) }
    ButtonPair(
        "Guardar política",
        {
            val body = policyUpdateBody(policy, form)
            val next = when {
                body.isEmpty() -> "No cambiaste nada de la política."
                body.containsKey("teleworkPolicy") -> teleworkPolicyProblem(form.teleworkPolicy, policy.teleworkPolicy)
                else -> null
            }
            problem = next
            if (next == null) {
                editing = false
                onSave(body)
            }
        },
        "Cancelar",
        { editing = false },
        busy = busy,
    )
}

@Composable
private fun MultilineField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = false,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
        shape = RoundedCornerShape(Radius.Control),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Brand.MintInk,
            focusedLabelColor = Brand.MintInk,
            unfocusedBorderColor = Brand.LineStrong,
            unfocusedContainerColor = Brand.Surface,
            focusedContainerColor = Brand.Surface,
        ),
    )
}

@Composable
private fun ColumnScope.RegistrationsTab(
    data: TeleworkAdminData,
    canWrite: Boolean,
    busy: Boolean,
    matches: List<DirectoryPerson>,
    onSearch: (String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onEnd: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(0) }
    var registering by rememberSaveable { mutableStateOf(false) }
    var ending by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<DirectoryPerson?>(null) }
    var mode by rememberSaveable { mutableStateOf("REMOTO") }
    var address by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) { onSearch(query) }

    val shown = data.registrations.filter {
        when (filter) {
            0 -> it.status == "ACTIVE"
            1 -> it.status == "ENDED"
            else -> true
        }
    }
    PillTabs(REGISTRATION_FILTERS, filter, { filter = it })
    if (shown.isEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) { Text("Nadie en esta lista.", color = Brand.Muted) }
    }
    shown.forEach { registration ->
        BentoCard(Modifier.fillMaxWidth()) {
            ListRow(
                registration.userName ?: "Persona sin nombre",
                listOfNotNull(registration.employeeNumber?.let { "#$it" }, teleworkModeLabel(registration.mode)).joinToString(" · "),
                status = teleworkStatusLabel(registration.status),
                statusColor = if (registration.status == "ACTIVE") Brand.MintInk else Brand.Muted,
                statusTint = if (registration.status == "ACTIVE") Brand.MintSoft else Brand.Paper,
            )
            InfoRow("Desde", registration.startedAt?.take(10) ?: "—")
            registration.endedAt?.let { InfoRow("Baja", it.take(10)) }
            registration.homeAddress?.let { InfoRow("Domicilio de trabajo", it) }
            InfoRow(
                "Consentimiento",
                registration.consentAcceptedAt?.let { "Aceptado el ${it.take(10)}" } ?: "Pendiente de aceptar",
            )
            InfoRow(
                "Último checklist",
                registration.lastChecklist?.let { "${checklistKindLabel(it.kind)} · ${it.completedAt?.take(10) ?: "—"}" } ?: "Sin checklist",
            )
            InfoRow("Próxima revisión", registration.nextPeriodicDueAt?.take(10) ?: "—")
            if (canWrite && registration.status == "ACTIVE") {
                if (ending == registration.id) {
                    ButtonPair(
                        "Sí, dar de baja",
                        { ending = null; onEnd(registration.id) },
                        "Cancelar",
                        { ending = null },
                        busy = busy,
                    )
                } else {
                    LinkButton("Dar de baja", { ending = registration.id })
                }
            }
        }
    }
    if (!canWrite) return
    if (registering) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Registrar teletrabajo")
            PersonPicker(query, { query = it }, matches, selected, { selected = it })
            PillTabs(MODE_ORDER.map(::teleworkModeLabel), MODE_ORDER.indexOf(mode).coerceAtLeast(0), { mode = MODE_ORDER[it] })
            Field(address, { address = it }, "Domicilio de trabajo (opcional)")
            problem?.let { Notice(it) }
            ButtonPair(
                "Registrar",
                {
                    val person = selected
                    if (person == null) {
                        problem = "Elige a la persona."
                    } else {
                        problem = null
                        registering = false
                        onRegister(person.id, mode, address)
                    }
                },
                "Cancelar",
                { registering = false; problem = null },
                busy = busy,
            )
        }
    } else {
        PrimaryButton("Registrar teletrabajador", { registering = true })
    }
}

@Composable
private fun ColumnScope.ChecklistsTab(data: TeleworkAdminData, today: String) {
    val pending = pendingChecklists(data, today)
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Pendientes de revisión")
        Text(
            "Personas activas sin checklist inicial o con la revisión periódica vencida; se les avisa para que contesten desde Mi jornada.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        if (pending.isEmpty()) {
            Text("Nadie tiene checklist pendiente.", color = Brand.Muted, fontSize = 13.sp)
        }
        pending.forEach { item ->
            ListRow(
                item.registration.userName ?: "Persona sin nombre",
                item.reason,
                status = "Por revisar",
                statusColor = Brand.AmberInk,
                statusTint = Brand.AmberSoft,
            )
        }
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Checklists recibidos")
        if (data.checklists.isEmpty()) Text("Aún no se recibe ningún checklist.", color = Brand.Muted, fontSize = 13.sp)
        data.checklists.take(20).forEach { checklist ->
            ListRow(
                checklist.userName ?: "Persona sin nombre",
                checklist.completedAt.take(10),
                status = checklistKindLabel(checklist.kind),
                statusColor = Brand.Ink,
                statusTint = Brand.Paper,
            )
        }
    }
}

@Composable
private fun ColumnScope.ContactsTab(
    data: TeleworkAdminData,
    canWrite: Boolean,
    busy: Boolean,
    matches: List<DirectoryPerson>,
    onSearch: (String) -> Unit,
    onRegister: (String, String, String) -> Unit,
) {
    var registering by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<DirectoryPerson?>(null) }
    var channel by rememberSaveable { mutableStateOf("CALL") }
    var reason by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) { onSearch(query) }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Comunicaciones fuera de jornada")
        Text(
            "Derecho a la desconexión: cada contacto se registra con canal y motivo, y la persona recibe un aviso.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        if (data.contacts.isEmpty()) Text("Sin contactos registrados.", color = Brand.Muted, fontSize = 13.sp)
        data.contacts.take(20).forEach { contact ->
            ListRow(
                contact.userName ?: "Persona sin nombre",
                "${contact.contactedAt.take(10)} · ${contact.reason}",
                status = contactChannelLabel(contact.channel),
                statusColor = Brand.AmberInk,
                statusTint = Brand.AmberSoft,
            )
        }
    }
    if (!canWrite) return
    if (registering) {
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Registrar comunicación")
            PersonPicker(query, { query = it }, matches, selected, { selected = it })
            PillTabs(CHANNEL_ORDER.map(::contactChannelLabel), CHANNEL_ORDER.indexOf(channel).coerceAtLeast(0), { channel = CHANNEL_ORDER[it] })
            Field(reason, { reason = it }, "Motivo (mínimo 5 caracteres)")
            problem?.let { Notice(it) }
            ButtonPair(
                "Registrar",
                {
                    val person = selected
                    problem = when {
                        person == null -> "Elige a la persona."
                        reason.trim().length < 5 -> "Describe el motivo con al menos 5 caracteres."
                        else -> null
                    }
                    if (problem == null && person != null) {
                        registering = false
                        onRegister(person.id, channel, reason)
                    }
                },
                "Cancelar",
                { registering = false; problem = null },
                busy = busy,
            )
        }
    } else {
        PrimaryButton("Registrar comunicación", { registering = true })
    }
}

@Composable
private fun PersonPicker(
    query: String,
    onQuery: (String) -> Unit,
    matches: List<DirectoryPerson>,
    selected: DirectoryPerson?,
    onSelect: (DirectoryPerson?) -> Unit,
) {
    if (selected != null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Pill(selected.name, Brand.MintInk, Brand.MintSoft)
            LinkButton("Cambiar", { onSelect(null) })
        }
    } else {
        Field(query, onQuery, "Buscar a la persona por nombre o número")
        matches.forEach { person ->
            ListRow(person.name, person.employeeNumber?.let { "#$it" }, onClick = { onSelect(person); onQuery("") })
        }
    }
}
