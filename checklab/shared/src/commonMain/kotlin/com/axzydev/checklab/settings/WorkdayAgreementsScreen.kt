package com.axzydev.checklab.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.time.tenantToday
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Radius
import com.axzydev.checklab.home.Slot
import org.koin.compose.viewmodel.koinViewModel

private val AGREEMENT_TABS = listOf("Jornada acordada", "Forma de registro", "Correcciones", "Aviso de privacidad")
private const val MIN_EVIDENCE = 20

/**
 * Acuerdos con el personal, como `/hr/jornada-acuerdos` en la web: convenios de
 * distribución (art. 58), firma patronal de los acuerdos de método, correcciones
 * de checadas y aviso de privacidad del cliente.
 */
@Composable
fun ColumnScope.AgreementsContent(me: Me, vm: AgreementsViewModel = koinViewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }
    PillTabs(AGREEMENT_TABS, tab, { tab = it })
    when (tab) {
        0 -> DistributionAgreementsTab(me, vm)
        1 -> RecordAgreementsTab(me)
        2 -> PunchCorrectionsContent(me)
        else -> PrivacyNoticeContent(me)
    }
}

// ── Jornada acordada (art. 58 LFT) ────────────────────────────────────────

@Composable
private fun ColumnScope.DistributionAgreementsTab(me: Me, vm: AgreementsViewModel) {
    val state by vm.state.collectAsState()
    val canEdit = me.can("time_clock.write")
    var creating by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Jornada acordada")
        Text(
            "Si alguien trabaja unos días más horas a cambio de otros más cortos, sin convenio esas horas de más se cuentan como tiempo extra; con convenio cuentan como jornada normal.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        Text("Tú lo registras aquí; la persona lo lee y lo acepta desde Mi jornada.", color = Brand.Ink, fontSize = 13.sp)
        if (canEdit && !creating) PrimaryButton("Registrar convenio", { creating = true })
    }
    if (!canEdit) Notice("Puedes consultar los convenios; registrarlos requiere el permiso de configuración.", error = false)
    if (creating) AgreementForm(me, vm, onClose = { creating = false })

    ListFrame(state) { list ->
        if (list.isEmpty() && !creating) {
            BentoCard(Modifier.fillMaxWidth()) {
                Text("Aún no hay convenios registrados. Si todos trabajan el mismo horario cada día, no hace falta registrar nada.", color = Brand.Muted)
            }
        }
        list.sortedBy { it.acceptedAt != null }.forEach { a ->
            BentoCard(Modifier.fillMaxWidth()) {
                ListRow(
                    a.user?.name ?: if (a.kind == "COLECTIVO") "Convenio colectivo" else "Convenio",
                    a.user?.employeeNumber?.let { "#$it" },
                    status = if (a.acceptedAt != null) "Aceptado" else "Esperando que acepte",
                    statusColor = if (a.acceptedAt != null) Brand.MintInk else Brand.AmberInk,
                    statusTint = if (a.acceptedAt != null) Brand.MintSoft else Brand.AmberSoft,
                    onClick = { open = if (open == a.id) null else a.id },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.party == "UNION") Pill("Con sindicato", Brand.MintInk, Brand.MintSoft)
                    Pill(if (a.kind == "COLECTIVO") "Colectivo" else "Individual", Brand.Ink, Brand.Paper)
                }
                Text("“${a.evidenceText}”", color = Brand.Ink, fontSize = 13.sp)
                if (open == a.id) {
                    InfoRow("Vigencia", "Desde ${a.effectiveFrom.take(10)}" + (a.effectiveTo?.let { " hasta ${it.take(10)}" } ?: " · indefinida"))
                    InfoRow("Firma", if (a.party == "UNION") "Representación sindical" else "Persona trabajadora")
                    a.acceptedAt?.let { InfoRow("Aceptado el", it.take(10)) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.AgreementForm(me: Me, vm: AgreementsViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val matches by vm.matches.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }
    var personName by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(tenantToday(me.tenant?.timezone).toString()) }
    var to by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var withUnion by rememberSaveable { mutableStateOf(false) }
    val length = text.trim().length
    val ready = personId != null && from.isNotBlank() && length >= MIN_EVIDENCE

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Nuevo convenio")
        Text("¿Con quién y qué se acordó?", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        if (personId == null) {
            Field(query, { query = it; vm.search(it) }, "Buscar persona")
            matches.forEach { p ->
                ListRow(
                    p.name,
                    listOfNotNull(p.employeeNumber?.let { "#$it" }, p.department?.name).joinToString(" · "),
                    onClick = { personId = p.id; personName = p.name },
                )
            }
        } else {
            ListRow(personName, "Persona del convenio", status = "Cambiar", statusColor = Brand.MintInk, statusTint = Brand.MintSoft, onClick = { personId = null })
        }
        DateField("Aplica desde", from, { from = it })
        DateField("Hasta (opcional; sin fecha = indefinido)", to, { to = it })
        LongField(text, { text = it }, "¿Qué se acordó? La persona leerá este texto antes de aceptar")
        Text(
            if (length < MIN_EVIDENCE) "$length/$MIN_EVIDENCE caracteres" else "Listo",
            color = if (length < MIN_EVIDENCE) Brand.Muted else Brand.MintInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        CheckRow("Se acordó con el sindicato", withUnion) { withUnion = it }
        state.error?.let { Notice(it) }
        ButtonPair(
            "Guardar y pedir aceptación",
            {
                vm.create(
                    AgreementInput(
                        userId = personId,
                        kind = if (withUnion) "COLECTIVO" else "INDIVIDUAL",
                        party = if (withUnion) "UNION" else "WORKER",
                        effectiveFrom = from,
                        effectiveTo = to.ifBlank { null },
                        evidenceText = text,
                    ),
                    onDone = onClose,
                )
            },
            "Cancelar",
            onClose,
            busy = state.busy,
        )
        if (!ready) Text("Elige a la persona, la fecha de inicio y describe el convenio con al menos $MIN_EVIDENCE caracteres.", color = Brand.Muted, fontSize = 12.sp)
    }
}

// ── Forma de registro: firma patronal (R-01/RJ-07) ────────────────────────

@Composable
private fun ColumnScope.RecordAgreementsTab(me: Me, vm: RecordAgreementsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    val canEdit = me.can("time_clock.write")
    val all = (state.items as? Slot.Ready<List<RecordAgreementAdmin>>)?.value.orEmpty()
    val pending = all.filter { it.employerAcceptedAt == null }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Cómo checa cada persona")
        Text(
            "Cada persona confirma en Mi jornada si registra sus horas con el reloj, la web o la app. Aquí la empresa firma de enterada: sin esa firma el acuerdo queda unilateral.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        when {
            pending.isNotEmpty() -> {
                Text("Te toca firmar ${pending.size} de ${all.size}.", color = Brand.AmberInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (canEdit) {
                    PrimaryButton(
                        if (pending.size == 1) "Firmar acuerdo" else "Firmar todos (${pending.size})",
                        { vm.signAll(pending.map { it.id }) },
                        busy = state.busy,
                    )
                }
            }
            all.isNotEmpty() -> Text("Nada pendiente de firma.", color = Brand.MintInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!canEdit) Notice("Puedes consultar los acuerdos; firmar como empresa requiere el permiso de configuración.", error = false)
    }

    ListFrame(state) { list ->
        if (list.isEmpty()) {
            BentoCard(Modifier.fillMaxWidth()) {
                Text("Nadie ha confirmado todavía. Cada persona aparecerá aquí cuando confirme en Mi jornada cómo checa.", color = Brand.Muted)
            }
        }
        list.sortedBy { it.employerAcceptedAt != null }.forEach { r ->
            BentoCard(Modifier.fillMaxWidth()) {
                ListRow(
                    r.user?.name ?: "Persona",
                    recordMethodsLabel(r.methods),
                    status = if (r.employerAcceptedAt != null) "Firmado" else "Falta firma",
                    statusColor = if (r.employerAcceptedAt != null) Brand.MintInk else Brand.AmberInk,
                    statusTint = if (r.employerAcceptedAt != null) Brand.MintSoft else Brand.AmberSoft,
                )
                r.user?.employeeNumber?.let { InfoRow("Número de empleado", "#$it") }
                InfoRow("Versión del acuerdo", "v${r.textVersion}")
                r.roundingPolicy?.takeIf { it.isNotBlank() }?.let { InfoRow("Redondeo", it) }
                r.correctionRules?.takeIf { it.isNotBlank() }?.let { InfoRow("Reglas de corrección", it) }
                r.acceptedAt?.let { InfoRow("La persona aceptó el", it.take(10)) }
                r.employerAcceptedAt?.let { InfoRow("La empresa firmó el", it.take(10)) }
                if (canEdit && r.employerAcceptedAt == null) PrimaryButton("Firmar como empresa", { vm.sign(r.id) }, busy = state.busy)
            }
        }
    }
}

// ── Aviso de privacidad del cliente (LFPDPPP) ─────────────────────────────

@Composable
private fun ColumnScope.PrivacyNoticeContent(me: Me, vm: PrivacyNoticeAdminViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val template by vm.template.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    val canEdit = me.can("time_clock.write")
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(template) {
        template?.let {
            draft = it
            editing = true
            vm.clearTemplate()
        }
    }

    ListFrame(state) { summary ->
        val published = !summary.notice.isNullOrBlank()
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Aviso de privacidad")
            Text(
                "La ley exige el consentimiento expreso del personal para la huella, el rostro y la ubicación al checar. Sin aviso aceptado, la checada web o app de esa persona se guarda sin ubicación.",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
            if (published) {
                InfoRow("Versión", "${summary.version}")
                InfoRow("Aceptaron", "${summary.accepted} de ${summary.accepted + summary.pending}")
                summary.updatedAt?.let { InfoRow("Publicado el", it.take(10)) }
            } else {
                Text("Aún no publicas tu aviso de privacidad.", color = Brand.AmberInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (canEdit && !editing) {
                PrimaryButton(if (published) "Editar aviso" else "Publicar aviso", {
                    draft = summary.notice.orEmpty()
                    editing = true
                })
            }
        }

        summary.notice?.takeIf { it.isNotBlank() }?.let { notice ->
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Texto vigente")
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(Radius.Control))
                        .background(Brand.Paper)
                        .border(1.dp, Brand.Line, RoundedCornerShape(Radius.Control))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                ) {
                    Text(notice, color = Brand.Ink, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }

        if (editing && canEdit) {
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow(if (published) "Editar el aviso" else "Nuevo aviso de privacidad")
                Text(
                    "La plantilla trae lo que pide la ley; llena lo que va entre [corchetes] con los datos de tu empresa. El texto y su validez legal son responsabilidad de tu empresa.",
                    color = Brand.Muted,
                    fontSize = 12.sp,
                )
                LinkButton("Usar plantilla", onClick = { vm.loadTemplate() })
                LongField(draft, { draft = it }, "Texto del aviso", minLines = 10)
                if (privacyNoticeHasPlaceholders(draft)) {
                    Text("Aún hay datos entre [corchetes] por llenar.", color = Brand.AmberInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                privacyNoticeProblem(draft, summary.notice)?.let { Text(it, color = Brand.Muted, fontSize = 12.sp) }
                state.error?.let { Notice(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Cancelar", { editing = false }, Modifier.weight(1f))
                    PrimaryButton(
                        if (published) "Guardar y volver a pedir" else "Publicar y pedir aceptación",
                        {
                            vm.save(draft, summary.notice)
                            editing = false
                        },
                        Modifier.weight(1f),
                        busy = state.busy,
                        enabled = privacyNoticeProblem(draft, summary.notice) == null,
                    )
                }
            }
        }

        if (published && summary.people.isNotEmpty()) {
            BentoCard(Modifier.fillMaxWidth()) {
                Eyebrow("Quién lo aceptó")
                summary.people.forEach { person ->
                    ListRow(
                        person.name,
                        person.employeeNumber?.let { "#$it" },
                        status = if (person.acceptedAt != null) "Aceptado" else "Falta aceptar",
                        statusColor = if (person.acceptedAt != null) Brand.MintInk else Brand.AmberInk,
                        statusTint = if (person.acceptedAt != null) Brand.MintSoft else Brand.AmberSoft,
                    )
                    Text(
                        person.acceptedAt?.let { "Aceptó el ${it.take(10)}." } ?: "Mientras no lo acepte, su checada web o app se guarda sin ubicación.",
                        color = Brand.Muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

// ── Piezas compartidas de esta pantalla ──────────────────────────────────

/** Campo de texto largo (el aviso y el convenio no caben en una línea). */
@Composable
private fun LongField(value: String, onChange: (String) -> Unit, label: String, minLines: Int = 3) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        minLines = minLines,
        modifier = Modifier.fillMaxWidth(),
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
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Brand.MintInk))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Brand.Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}
