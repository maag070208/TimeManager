package com.axzydev.checklab.nom

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.location.rememberLocationProvider
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.Icon
import com.axzydev.checklab.design.Lucide
import com.axzydev.checklab.design.LucideIcon
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PrimaryButton
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import org.koin.compose.viewmodel.koinViewModel

/** Paso del día: ícono, color de texto, fondo suave (hecho) y color sólido del botón. */
private data class Step(val type: PunchType, val short: String, val icon: LucideIcon, val color: Color, val tint: Color, val solid: Color)

private val STEPS = listOf(
    Step(PunchType.ENTRY, "Entrada", Lucide.LogIn, Brand.MintInk, Brand.MintSoft, Color(0xFF059669)),
    Step(PunchType.LUNCH_START, "Comida", Lucide.Utensils, Brand.AmberInk, Brand.AmberSoft, Color(0xFFD97706)),
    Step(PunchType.LUNCH_END, "Regreso", Lucide.Coffee, Color(0xFF2F6FDB), Color(0x1F2F6FDB), Color(0xFF0284C7)),
    Step(PunchType.EXIT, "Salida", Lucide.LogOut, Brand.Muted, Brand.Paper, Color(0xFF1E293B)),
)

private fun iconOf(type: PunchType) = STEPS.first { it.type == type }.icon

/** Hora local `HH:mm`, viva: se actualiza cada 15 s mientras la pantalla está abierta. */
@Composable
private fun liveClock(timezone: String): String {
    val zone = remember(timezone) { runCatching { TimeZone.of(timezone) }.getOrDefault(TimeZone.currentSystemDefault()) }
    val now by produceState(Clock.System.now()) {
        while (true) {
            value = Clock.System.now()
            delay(15_000)
        }
    }
    val t = now.toLocalDateTime(zone)
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

/**
 * La checada: las cuatro marcas del día, el botón del siguiente paso y las
 * opciones (modalidad, nota, ubicación del momento). Se usa en Mi jornada y
 * arriba del inicio, para que checar sea lo primero que ve la persona.
 */
@Composable
fun ColumnScope.CheckPanel(me: Me, viewModel: MyWorkdayViewModel, compact: Boolean = false) {
    val state by viewModel.state.collectAsState()
    val location = rememberLocationProvider()
    val clock = liveClock(me.tenant?.timezone ?: "America/Mexico_City")
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    if (state.loading) {
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }

    if (state.privacyPending) PrivacyNoticeCard(state, viewModel)

    val last = state.todayTypes.lastOrNull()
    val status = when (last) {
        null -> "Sin checar" to Brand.Muted
        PunchType.ENTRY, PunchType.LUNCH_END -> "En jornada" to Brand.MintInk
        PunchType.LUNCH_START -> "En comida" to Brand.AmberInk
        PunchType.EXIT -> "Jornada terminada" to Brand.Muted
    }

    val steps = STEPS.filter { state.lunchEnabled || (it.type != PunchType.LUNCH_START && it.type != PunchType.LUNCH_END) }
    val done = steps.count { state.timeOf(it.type) != null }

    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Hoy", color = Brand.Muted)
                Text(viewModel.todayLong(), color = Brand.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                state.dayStatus?.entryStatus()?.let { (caption, warn) ->
                    Text(caption, color = if (warn) Brand.AmberInk else Brand.MintInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Pill(status.first, status.second, if (status.second == Brand.Muted) Brand.Paper else status.second.copy(alpha = 0.12f))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(clock, modifier = Modifier.weight(1f), color = Brand.Ink, fontSize = 48.sp, fontWeight = FontWeight.Black, lineHeight = 48.sp)
            Text("$done de ${steps.size} checadas", color = Brand.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(Brand.LineStrong)) {
            Box(Modifier.fillMaxWidth(if (steps.isEmpty()) 0f else done.toFloat() / steps.size).height(8.dp).clip(RoundedCornerShape(999.dp)).background(Brand.Mint))
        }

        val primary = state.next.firstOrNull()
        if (!state.canPunch) {
            val readOnly = state.readOnlyNotice
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.Paper)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.Clock, Brand.Muted, size = 22.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(readOnly.title, color = Brand.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(readOnly.detail, color = Brand.Muted, fontSize = 13.sp)
                }
            }
        } else if (state.deviceBlock != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.AmberSoft)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.Fingerprint, Brand.AmberInk, size = 22.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Checas desde tu teléfono registrado", color = Brand.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(state.deviceBlock!!.message, color = Brand.Muted, fontSize = 13.sp)
                }
            }
        } else if (state.agreementPending) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.AmberSoft)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("UN PASO ANTES DE CHECAR", color = Brand.AmberInk, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("Así se registra tu jornada", color = Brand.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                state.agreementProposal?.let { Text(it.text, color = Brand.Ink, fontSize = 13.sp) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brand.Navy)
                        .clickable(enabled = !state.busy && state.agreementProposal != null, role = Role.Button) {
                            viewModel.acceptAgreementAndPunch(location)
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            state.busy -> "Guardando tu aceptación…"
                            primary != null -> "Acepto y registro mi ${primary.label.lowercase()}"
                            else -> "Entendido, acepto"
                        },
                        modifier = Modifier.weight(1f),
                        color = Brand.Paper,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(clock, color = Brand.Paper, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
            }
        } else if (primary == null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.Paper)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.CalendarCheck, Brand.MintInk, size = 22.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Jornada completa", color = Brand.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Ya registraste tus checadas de hoy. Mañana podrás volver a checar.", color = Brand.Muted, fontSize = 13.sp)
                }
            }
        } else {
            val tone = STEPS.first { it.type == primary }.solid
            val pulse by rememberInfiniteTransition(label = "cta").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1800)),
                label = "halo",
            )
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                if (!state.busy) Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { scaleX = 1f + pulse * 0.05f; scaleY = 1f + pulse * 0.18f; alpha = 1f - pulse }
                        .clip(RoundedCornerShape(20.dp))
                        .background(tone.copy(alpha = 0.35f)),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(tone)
                        .clickable(enabled = !state.busy, role = Role.Button) { viewModel.punch(primary, location) }
                        .semantics { contentDescription = "${primary.action} a las $clock" }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        if (state.busy) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(iconOf(primary), Color.White, size = 24.dp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("SIGUIENTE PASO", color = Color.White.copy(alpha = 0.8f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(if (state.busy) "Registrando…" else primary.action, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (!state.busy) Row(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Lucide.Hand, tone, size = 14.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("Toca", color = tone, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (state.canPunch && !state.agreementPending && state.deviceBlock == null) state.next.drop(1).forEach { other ->
            Text(
                if (primary == PunchType.LUNCH_START) "¿No sales a comer? ${other.action}" else other.action,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !state.busy, role = Role.Button) { viewModel.punch(other, location) }
                    .padding(vertical = 8.dp),
                color = Brand.Muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.Underline,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }

        // Los pasos del día: hechos con palomita, el siguiente resaltado.
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEach { step ->
                val punch = state.timeOf(step.type)
                val queued = punch == null && state.pending.any { it.type == step.type }
                val current = punch == null && !queued && step.type == primary
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (punch != null || queued) step.tint else if (current) Brand.Surface else Brand.Paper)
                        .border(1.dp, if (current) Brand.LineStrong else Color.Transparent, RoundedCornerShape(12.dp))
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (punch != null) Lucide.Check else step.icon, if (punch != null || current) step.color else Brand.Muted, size = 16.dp)
                    Text(step.short, color = Brand.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        punch?.let { viewModel.timeOf(it.occurredAt) } ?: if (queued) "Sin red" else "—",
                        color = if (punch != null) Brand.Ink else Brand.Muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        state.notice?.let { Notice(it, error = false) }
        state.error?.let { Notice(it) }
        if (state.pending.isNotEmpty() || state.offline) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.AmberSoft).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.CloudOff, Brand.AmberInk, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    offlineMessage(state.pending.size, state.offline),
                    color = Brand.AmberInk,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (state.canPunch && state.geoEnabled) Row(verticalAlignment = Alignment.Top) {
            // El ícono se alinea con la primera línea del texto (12 sp ≈ 16 dp de alto de línea).
            Icon(Lucide.MapPin, Brand.Muted, size = 13.dp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(6.dp))
            Text("Tu empresa guarda tu ubicación solo al momento de checar; no hay rastreo continuo.", color = Brand.Muted, fontSize = 12.sp)
        }
    }
}

/** Qué decir sin red: cuántas checadas esperan y que se mandan solas. */
fun offlineMessage(pending: Int, offline: Boolean): String {
    val queued = if (pending > 0) "$pending checada${if (pending > 1) "s" else ""} sin enviar. Se mandan solas al volver la conexión." else null
    return when {
        offline && queued != null -> "Sin conexión. $queued"
        offline -> "Sin conexión: ves tus checadas de la última vez. Si checas, se guarda y se manda sola."
        else -> queued.orEmpty()
    }
}

private val Lavender = Color(0xFF6D28D9)
private val LavenderSoft = Color(0x147C3AED)

@Composable
private fun PrivacyNoticeCard(state: MyWorkdayState, viewModel: MyWorkdayViewModel) {
    val privacy = state.privacy ?: return
    var read by remember(privacy.version) { mutableStateOf(false) }
    BentoCard(Modifier.fillMaxWidth(), tint = LavenderSoft) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.ShieldCheck, Lavender, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Eyebrow("Aviso de privacidad de tu empresa", color = Lavender)
        }
        Text(
            "Antes de checar, lee cómo usa tu empresa tus datos: tus checadas y, si aplica, tu huella o rostro y la ubicación al checar.",
            color = Brand.Ink,
            fontSize = 14.sp,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brand.Surface)
                .border(1.dp, Color(0xFFE9D5FF), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
                .semantics { contentDescription = "Texto del aviso de privacidad" },
        ) {
            Text(privacy.notice.orEmpty(), color = Brand.Ink, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Text("Versión ${privacy.version}", color = Brand.Muted, fontSize = 11.sp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .toggleable(value = read, role = Role.Checkbox, onValueChange = { read = it }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = read, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Lavender))
            Spacer(Modifier.width(4.dp))
            Text(
                "Leí el aviso y doy mi consentimiento para el uso de mis datos personales, incluidos los sensibles.",
                color = Brand.Ink,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
        }
        PrimaryButton("Aceptar aviso", viewModel::acceptPrivacy, busy = state.busy, enabled = read)
        Text("Si no lo aceptas puedes checar igual, pero tu ubicación no se guarda.", color = Brand.Muted, fontSize = 12.sp)
    }
}

/** Mi jornada completa: la checada, la ubicación de la última checada y los marcajes de 14 días. */
@Composable
fun ColumnScope.MyWorkdayContent(me: Me, viewModel: MyWorkdayViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(me.id) { viewModel.start(me) }
    CheckPanel(me, viewModel)
    if (state.loading) return

    if (state.geoEnabled) state.lastLocated?.let { punch -> LastLocationCard(punch, viewModel) }
    History(state, viewModel)
}

@Composable
private fun LastLocationCard(punch: MyPunch, viewModel: MyWorkdayViewModel) {
    val uri = LocalUriHandler.current
    val lat = punch.latitude ?: return
    val lng = punch.longitude ?: return
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.MapPin, Brand.Rose, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text("Ubicación de tu última checada", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        Text(
            "${punch.type?.label ?: "Registro"} · ${viewModel.dayLabel(viewModel.dayOf(punch.occurredAt))} a las ${viewModel.timeOf(punch.occurredAt)}",
            color = Brand.Muted,
            fontSize = 13.sp,
        )
        Text("${lat.toString().take(9)}, ${lng.toString().take(10)}", fontSize = 13.sp, color = Brand.Ink)
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) { uri.openUri("https://www.google.com/maps/search/?api=1&query=$lat,$lng") }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Lucide.ExternalLink, Brand.MintInk, size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text("Ver en el mapa", color = Brand.MintInk, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun History(state: MyWorkdayState, viewModel: MyWorkdayViewModel) {
    var reporting by remember { mutableStateOf<MyPunch?>(null) }
    var missing by remember { mutableStateOf(false) }
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Eyebrow("Mis marcajes · 14 días") }
            Text(
                "Me faltó checar",
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brand.AmberSoft)
                    .clickable(role = Role.Button, enabled = !state.offline) { missing = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                color = if (state.offline) Brand.Muted else Brand.AmberInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (state.history.isEmpty()) {
            Text("Aún no tienes marcajes en estos días.", color = Brand.Muted)
        }
        state.history.groupBy { viewModel.dayOf(it.occurredAt) }.forEach { (day, rows) ->
            Text(viewModel.dayLabel(day), color = Brand.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            rows.forEach { punch -> PunchRow(punch, viewModel, punch.id in state.reported) { reporting = punch } }
        }
        CorrectionHint()
    }
    if (state.corrections.isNotEmpty()) CorrectionsCard(state.corrections, viewModel)
    reporting?.let { punch -> DiscrepancyDialog(punch, viewModel) { reporting = null } }
    if (missing) MissingPunchDialog(state.lunchEnabled, viewModel) { missing = false }
}

/** Las correcciones que la persona pidió y qué decidió RH. */
@Composable
private fun CorrectionsCard(rows: List<MyCorrection>, viewModel: MyWorkdayViewModel) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Mis correcciones")
        rows.take(5).forEach { row ->
            val (label, ink, tint) = when (row.status) {
                "APPROVED" -> Triple("Aprobada", Brand.MintInk, Brand.MintSoft)
                "REJECTED" -> Triple("Rechazada", Brand.Rose, Brand.RoseSoft)
                else -> Triple("RH la está revisando", Brand.AmberInk, Brand.AmberSoft)
            }
            val after = row.after
            val title = row.missingType?.let { type ->
                "Faltó: ${type.label} ${after?.let { "${viewModel.dayLabel(viewModel.dayOf(it))} · ${viewModel.timeOf(it)}" }.orEmpty()}"
            } ?: run {
                val before = row.before
                val was = before?.let { "${viewModel.dayLabel(viewModel.dayOf(it))} · ${viewModel.timeOf(it)}" } ?: "—"
                "$was · ${if (after != null && after != before) "propuse ${viewModel.timeOf(after)}" else "sin hora propuesta"}"
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Brand.Line, RoundedCornerShape(14.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, modifier = Modifier.weight(1f), color = Brand.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Pill(label, ink, tint)
                }
                Text(row.reason, color = Brand.Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                row.decisionNote?.let { Text("Nota de RH: $it", color = Brand.Ink, fontSize = 12.sp) }
            }
        }
    }
}

/** Checada olvidada: qué paso faltó, qué día y a qué hora. RH la revisa antes de registrarla. */
@Composable
private fun MissingPunchDialog(lunchEnabled: Boolean, viewModel: MyWorkdayViewModel, onClose: () -> Unit) {
    val types = PunchType.entries.filter { lunchEnabled || (it != PunchType.LUNCH_START && it != PunchType.LUNCH_END) }
    var type by remember { mutableStateOf(PunchType.EXIT) }
    var dateKey by remember { mutableStateOf(viewModel.todayKey()) }
    var minutes by remember { mutableStateOf(18 * 60) }
    var reason by remember { mutableStateOf("") }
    val ready = dateKey.isNotBlank() && reason.trim().length >= 5
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Me faltó checar", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("RH la revisa; si la aprueba, se refleja en tus marcajes.", color = Brand.Muted, fontSize = 13.sp)
                Text("¿Qué checada te faltó?", color = Brand.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                types.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { option ->
                            val selected = option == type
                            Text(
                                option.label,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) Brand.MintSoft else Brand.Paper)
                                    .border(1.dp, if (selected) Brand.MintInk else Color.Transparent, RoundedCornerShape(12.dp))
                                    .clickable(role = Role.RadioButton) { type = option }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                color = Brand.Ink,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
                DateField("Día", dateKey, { dateKey = it })
                Text("¿A qué hora fue?", color = Brand.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeStep("-15") { minutes = shiftMinutes(minutes, -15) }
                    TimeStep("-1") { minutes = shiftMinutes(minutes, -1) }
                    Text(formatMinutes(minutes), modifier = Modifier.weight(1f), color = Brand.Ink, fontSize = 30.sp, fontWeight = FontWeight.Black, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TimeStep("+1") { minutes = shiftMinutes(minutes, 1) }
                    TimeStep("+15") { minutes = shiftMinutes(minutes, 15) }
                }
                Field(reason, { reason = it }, "Ej.: Salí a las 18:00 y se me olvidó checar la salida.")
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.reportMissingPunch(type, dateKey, formatMinutes(minutes), reason, onClose) }, enabled = ready) {
                Text("Enviar a RH", color = if (ready) Brand.MintInk else Brand.LineStrong, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar", color = Brand.Muted) } },
        containerColor = Color.White,
    )
}

/**
 * Las checadas de hoy en el inicio del personal: qué quedó registrado y, en
 * cada una, el botón para pedir una corrección si algo no cuadra.
 */
@Composable
fun TodayPunchesCard(viewModel: MyWorkdayViewModel, onSeeAll: () -> Unit) {
    val state by viewModel.state.collectAsState()
    if (state.loading) return
    var reporting by remember { mutableStateOf<MyPunch?>(null) }
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Tus checadas de hoy", color = Brand.Muted)
                Text(
                    if (state.today.isEmpty()) "Aún no checas hoy" else "${state.today.size} registrada${if (state.today.size == 1) "" else "s"}",
                    color = Brand.Ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Text(
                "Ver todas",
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable(role = Role.Button, onClick = onSeeAll).padding(horizontal = 10.dp, vertical = 6.dp),
                color = Brand.MintInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        state.today.asReversed().forEach { punch -> PunchRow(punch, viewModel, punch.id in state.reported) { reporting = punch } }
        if (state.today.isNotEmpty()) CorrectionHint()
    }
    reporting?.let { punch -> DiscrepancyDialog(punch, viewModel) { reporting = null } }
}

@Composable
private fun CorrectionHint() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.Paper).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Lucide.Pencil, Brand.Muted, size = 14.dp)
        Spacer(Modifier.width(8.dp))
        Text("¿Una hora no cuadra? Toca Corregir y RH lo revisa. Tu checada original no se borra.", color = Brand.Muted, fontSize = 12.sp)
    }
}

/** Una checada: hora, tipo, origen y el botón Corregir (o "Enviada" si ya se reportó). */
@Composable
private fun PunchRow(punch: MyPunch, viewModel: MyWorkdayViewModel, reported: Boolean, onCorrect: () -> Unit) {
    val step = punch.type?.let { type -> STEPS.first { it.type == type } }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Brand.Line, RoundedCornerShape(14.dp))
            .background(Brand.Surface)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(step?.tint ?: Brand.Paper), contentAlignment = Alignment.Center) {
            Icon(step?.icon ?: Lucide.Fingerprint, step?.color ?: Brand.Muted, size = 17.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(punch.type?.label ?: "Checada en reloj", color = Brand.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sourceLabel(punch.source), color = Brand.Muted, fontSize = 12.sp)
                if (punch.latitude != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Lucide.MapPin, Brand.Muted, size = 12.dp, description = "Con ubicación")
                }
            }
        }
        Text(viewModel.timeOf(punch.occurredAt), color = Brand.Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(8.dp))
        if (reported) {
            Row(
                Modifier.clip(RoundedCornerShape(999.dp)).background(Brand.MintSoft).padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.CircleCheck, Brand.MintInk, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text("Enviada", color = Brand.MintInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brand.Paper)
                    .clickable(role = Role.Button, onClick = onCorrect)
                    .semantics { contentDescription = "Corregir ${punch.type?.label ?: "checada"} de las ${viewModel.timeOf(punch.occurredAt)}" }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Lucide.Pencil, Brand.Ink, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text("Corregir", color = Brand.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Pedir una corrección: elegir qué pasó, ajustar la hora con botones y enviar. */
@Composable
private fun DiscrepancyDialog(punch: MyPunch, viewModel: MyWorkdayViewModel, onClose: () -> Unit) {
    val original = remember(punch.id) { viewModel.minutesOf(punch.occurredAt) }
    var reason by remember { mutableStateOf(CorrectionReason.WRONG_TIME) }
    var minutes by remember { mutableStateOf(original) }
    var detail by remember { mutableStateOf("") }
    val hhmm = formatMinutes(minutes)
    val timeChanged = reason.asksTime && minutes != original
    val ready = correctionReady(reason, original, minutes, detail)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Pedir corrección", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${punch.type?.label ?: "Checada"} de ${viewModel.dayLabel(viewModel.dayOf(punch.occurredAt)).lowercase()} a las ${viewModel.timeOf(punch.occurredAt)}",
                    color = Brand.Muted,
                    fontSize = 13.sp,
                )
                Text("¿Qué pasó?", color = Brand.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                CorrectionReason.entries.forEach { option ->
                    val selected = option == reason
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Brand.MintSoft else Brand.Paper)
                            .border(1.dp, if (selected) Brand.MintInk else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) { reason = option }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(option.label, modifier = Modifier.weight(1f), color = Brand.Ink, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (selected) Icon(Lucide.Check, Brand.MintInk, size = 16.dp)
                    }
                }
                if (reason.asksTime) {
                    Text("¿A qué hora fue en realidad?", color = Brand.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TimeStep("-15") { minutes = shiftMinutes(minutes, -15) }
                        TimeStep("-1") { minutes = shiftMinutes(minutes, -1) }
                        Text(hhmm, modifier = Modifier.weight(1f), color = if (timeChanged) Brand.Ink else Brand.Muted, fontSize = 30.sp, fontWeight = FontWeight.Black, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        TimeStep("+1") { minutes = shiftMinutes(minutes, 1) }
                        TimeStep("+15") { minutes = shiftMinutes(minutes, 15) }
                    }
                    if (!timeChanged) Text("Ajusta la hora con los botones.", color = Brand.Muted, fontSize = 12.sp)
                }
                Field(detail, { detail = it }, if (reason == CorrectionReason.OTHER) "Cuéntanos qué pasó" else "Comentario (opcional)")
                Text("Tu checada original no se borra: RH revisa y, si procede, registra el ajuste.", color = Brand.Muted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.reportDiscrepancy(punch.id, correctionMessage(reason, detail), if (timeChanged) viewModel.expectedInstant(punch.occurredAt, hhmm) else null, onClose)
                },
                enabled = ready,
            ) {
                Text("Enviar a RH", color = if (ready) Brand.MintInk else Brand.LineStrong, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar", color = Brand.Muted) } },
        containerColor = Color.White,
    )
}

@Composable
private fun TimeStep(label: String, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Brand.Paper)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        color = Brand.Ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
    )
}
