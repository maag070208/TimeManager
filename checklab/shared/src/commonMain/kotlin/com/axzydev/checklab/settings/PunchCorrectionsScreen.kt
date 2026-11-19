package com.axzydev.checklab.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.approvals.ListFrame
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.time.dateTimeInZone
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.ButtonPair
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.home.Slot
import org.koin.compose.viewmodel.koinViewModel

private val CORRECTION_STATUSES = listOf("PENDING", "APPROVED", "REJECTED")
private val CORRECTION_TABS = mapOf("PENDING" to "Pendientes", "APPROVED" to "Aprobadas", "REJECTED" to "Rechazadas")
private const val MIN_REJECT_NOTE = 5

/**
 * Correcciones de checadas para RH: lo que reportó el personal, aprobar o
 * rechazar con motivo y el historial de cada checada (original inmutable y
 * valor vigente). La checada nunca se edita: la corrección es un registro aparte.
 */
@Composable
fun ColumnScope.PunchCorrectionsContent(me: Me, vm: PunchCorrectionsViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    val timezone = me.tenant?.timezone ?: "America/Mexico_City"
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.load() }
    val canDecide = me.can("time_clock.write")
    val all = (state.items as? Slot.Ready<List<PunchAdjustment>>)?.value.orEmpty()
    val counts = CORRECTION_STATUSES.map { status -> all.count { it.status == status } }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Checadas por corregir")
        Text(
            "Cuando alguien avisa que una checada salió mal, aquí la revisas. La original nunca se modifica: una corrección aprobada cambia la hora que cuenta para la jornada y queda registrado quién la pidió, quién la aprobó y por qué.",
            color = Brand.Muted,
            fontSize = 12.sp,
        )
        when {
            counts[0] > 0 -> Text("Te toca revisar ${counts[0]}.", color = Brand.AmberInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            all.isNotEmpty() -> Text("Nada por revisar.", color = Brand.MintInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!canDecide) Notice("Puedes consultar las correcciones; aprobarlas o rechazarlas requiere el permiso de configuración.", error = false)
    }

    PillTabs(
        CORRECTION_STATUSES.mapIndexed { i, status -> "${CORRECTION_TABS[status] ?: status} (${counts[i]})" },
        tab,
        { tab = it },
    )

    ListFrame(state) { list ->
        val shown = list.filter { it.status == CORRECTION_STATUSES[tab] }
        if (shown.isEmpty()) {
            BentoCard(Modifier.fillMaxWidth()) {
                Text("No hay correcciones en esta vista. Cuando alguien reporte que una checada no coincide, aparecerá aquí.", color = Brand.Muted)
            }
        }
        shown.forEach { row -> CorrectionCard(row, timezone, canDecide, state.busy, vm) }
    }
}

@Composable
private fun ColumnScope.CorrectionCard(
    row: PunchAdjustment,
    timezone: String,
    canDecide: Boolean,
    busy: Boolean,
    vm: PunchCorrectionsViewModel,
) {
    var rejecting by remember(row.id) { mutableStateOf(false) }
    var note by remember(row.id) { mutableStateOf("") }
    val openHistory by vm.historyOf.collectAsState()
    fun whenText(iso: String?): String = iso?.let { dateTimeInZone(it, timezone) ?: it.take(16) } ?: "—"

    BentoCard(Modifier.fillMaxWidth()) {
        ListRow(
            title = row.requestedByName ?: "Persona",
            detail = row.reason,
            status = ADJUSTMENT_STATUS_LABEL[row.status] ?: row.status,
            statusColor = when (row.status) {
                "APPROVED" -> Brand.MintInk
                "REJECTED" -> Brand.Rose
                else -> Brand.AmberInk
            },
            statusTint = when (row.status) {
                "APPROVED" -> Brand.MintSoft
                "REJECTED" -> Brand.RoseSoft
                else -> Brand.AmberSoft
            },
        )
        if (row.isMissing) {
            Text(
                "Faltó checar: ${punchTypeLabel(row.proposedType) ?: "checada"} · ${whenText(row.proposedAt)} · pedida el ${whenText(row.createdAt)}" +
                    if (row.status == "PENDING") " · al aprobarla se agrega la checada" else "",
                color = Brand.AmberInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            val before = row.originalAt
            val after = row.proposedAt
            Text(
                "Checada: ${whenText(before)}" + if (after != null && after != before) " → propone ${whenText(after)}" else " · sin hora propuesta",
                color = Brand.Muted,
                fontSize = 12.sp,
            )
            Text("Origen: ${ADJUSTMENT_TARGET_LABEL[row.targetType] ?: row.targetType}", color = Brand.Muted, fontSize = 12.sp)
        }
        if (row.decidedAt != null) {
            Text(
                "${row.decidedByName ?: "—"} · ${whenText(row.decidedAt)}" + (row.decisionNote?.let { " · $it" } ?: ""),
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
        if (canDecide && row.status == "PENDING") {
            if (rejecting) {
                Field(note, { note = it }, "Motivo del rechazo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Cancelar", { rejecting = false }, Modifier.weight(1f))
                    PrimaryButton(
                        "Confirmar rechazo",
                        {
                            vm.decide(row, approve = false, note = note)
                            rejecting = false
                        },
                        Modifier.weight(1f),
                        busy = busy,
                        enabled = note.trim().length >= MIN_REJECT_NOTE,
                    )
                }
            } else {
                ButtonPair("Aprobar", { vm.decide(row, approve = true) }, "Rechazar", { rejecting = true; note = "" }, busy = busy)
            }
        }
        row.punchId?.let { punchId ->
            LinkButton(if (openHistory == punchId) "Ocultar historial" else "Ver historial", onClick = { vm.history(punchId) })
            if (openHistory == punchId) {
                val h = vm.history.collectAsState().value
                if (h == null) {
                    CardSkeleton(Modifier.fillMaxWidth())
                } else {
                    Eyebrow("Historial de la checada")
                    Text("${h.punch.name} · ${h.punch.employeeNumber.ifBlank { "sin número" }}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    InfoRow("Original (no se modifica)", whenText(h.punch.occurredAt))
                    InfoRow("Vigente para la jornada", whenText(h.effective.occurredAt))
                    if (h.audit.isEmpty()) {
                        Text("Sin movimientos registrados.", color = Brand.Muted, fontSize = 12.sp)
                    } else {
                        h.audit.forEach { entry ->
                            Text(
                                "${auditLabel(entry.action)} · ${entry.userName ?: "sistema"} · ${whenText(entry.createdAt)}",
                                color = Brand.Ink,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
