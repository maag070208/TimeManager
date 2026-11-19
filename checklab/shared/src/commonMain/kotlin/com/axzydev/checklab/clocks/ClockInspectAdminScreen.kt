package com.axzydev.checklab.clocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import org.koin.compose.viewmodel.koinViewModel

/**
 * Lo que el propio equipo tiene guardado: identidad, hora, personas, tarjetas,
 * eventos y cámara. TODO es solo lectura, como en la web.
 */
@Composable
internal fun ColumnScope.ClockInspectTab(vm: ClockInspectViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()

    ClockMessages(state.error, state.notice)

    if (state.devices.isEmpty() && state.loading) {
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    if (state.devices.isEmpty()) {
        ClockEmptyCard("No hay relojes dados de alta para inspeccionar.")
        return
    }

    val index = state.devices.indexOfFirst { it.clockSerial == state.serial }.coerceAtLeast(0)
    PillTabs(
        tabs = state.devices.map { it.name.ifBlank { it.clockSerial } },
        selected = index,
        onSelect = { vm.select(state.devices[it].clockSerial) },
    )
    PillTabs(
        tabs = CLOCK_DIAGNOSTIC_DAYS.map(::diagnosticDaysLabel),
        selected = CLOCK_DIAGNOSTIC_DAYS.indexOf(state.days).coerceAtLeast(0),
        onSelect = { vm.setDays(CLOCK_DIAGNOSTIC_DAYS[it]) },
    )
    SecondaryButton("Volver a leer del reloj", { vm.load() }, Modifier.fillMaxWidth())

    if (state.loading) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }

    state.overview?.let { overview ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Identidad del equipo")
            InfoRow("Serie", overview.device.serialNumber.ifBlank { overview.clock.serialNumber })
            InfoRow("Nombre", overview.device.deviceName ?: overview.clock.name ?: "—")
            InfoRow("Modelo", overview.device.model ?: "—")
            InfoRow("Firmware", overview.device.firmwareVersion ?: "—")
            InfoRow("MAC", overview.device.macAddress ?: "—")
            InfoRow("Dirección", overview.clock.url)
        }
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Hora del equipo")
            InfoRow("Hora local", overview.time.localTime)
            InfoRow("Modo", overview.time.timeMode ?: "—")
            InfoRow("Zona", overview.time.timeZone ?: "—")
            Text("Leída ahora; no se modifica el reloj.", color = Brand.Muted, fontSize = 11.5.sp)
        }
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Personas en el equipo")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Total", "${overview.counts.userNumber}", Modifier.weight(1f))
                Kpi("Rostro", "${overview.counts.bindFaceUserNumber}", Modifier.weight(1f), accent = Brand.MintInk)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Huella", "${overview.counts.bindFingerprintUserNumber}", Modifier.weight(1f), accent = Brand.MintInk)
                Kpi("Tarjeta", "${overview.counts.bindCardUserNumber}", Modifier.weight(1f), accent = Brand.MintInk)
            }
        }
    }

    InspectUsersCard(state.users)
    InspectCardsCard(state.cards)

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Eventos del equipo · ${diagnosticDaysLabel(state.days)}")
        val events = state.events
        if (events == null) {
            Skeleton(Modifier.fillMaxWidth(0.6f), 14)
        } else {
            Text("${events.shown} de ${events.total} eventos; los más recientes primero.", color = Brand.Muted, fontSize = 11.5.sp)
            if (events.events.isEmpty()) Text("El equipo no tiene eventos en este rango.", color = Brand.Muted)
            events.events.take(60).forEach { event ->
                BentoCard(Modifier.fillMaxWidth(), tint = Brand.Surface) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            event.name ?: event.employeeNumber ?: "Evento #${event.serialNo}",
                            Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                        )
                        ClockTonePill(minorLabel(event.minor), AttendanceTone.Neutral)
                    }
                    Text("${event.time} · consecutivo ${event.serialNo}", color = Brand.Muted, fontSize = 11.5.sp)
                }
            }
            if (events.events.size > 60) Text("Mostrando 60 eventos de ${events.shown}.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }

    state.camera?.let { camera ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Cámara de la terminal")
            when {
                camera.playback.mode == "http" && camera.playback.url != null ->
                    Text("El equipo publica un video de prueba: ${camera.playback.url}", color = Brand.Ink, fontSize = 12.5.sp)
                camera.playback.reason == "rtsp" ->
                    Text(
                        "El stream es RTSP y no se reproduce en la app. Ruta: ${camera.playback.rtspPath ?: "—"}",
                        color = Brand.Muted,
                        fontSize = 12.sp,
                    )
                else -> Text("El equipo no informa una cámara disponible.", color = Brand.Muted)
            }
            InfoRow("Canales de entrada", "${camera.inputs.size}")
            InfoRow("Streams", "${camera.streams.size}")
            Text("Solo lectura: no se modifica el equipo.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun InspectUsersCard(users: ClockInspectUsers?) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Personas en el reloj")
        if (users == null) {
            Skeleton(Modifier.fillMaxWidth(0.5f), 14)
        } else {
            Text("${users.shown} de ${users.total} personas.", color = Brand.Muted, fontSize = 11.5.sp)
            if (users.people.isEmpty()) Text("El equipo no devolvió personas.", color = Brand.Muted)
            users.people.take(50).forEach { person -> InfoRow(person.name.ifBlank { "#${person.employeeNumber}" }, "#${person.employeeNumber}") }
            if (users.people.size > 50) Text("Mostrando 50 de ${users.shown}.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun InspectCardsCard(cards: ClockInspectCards?) {
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Tarjetas en el reloj")
        if (cards == null) {
            Skeleton(Modifier.fillMaxWidth(0.5f), 14)
        } else {
            Text("${cards.shown} de ${cards.total} tarjetas.", color = Brand.Muted, fontSize = 11.5.sp)
            if (cards.cards.isEmpty()) Text("El equipo no devolvió tarjetas.", color = Brand.Muted)
            cards.cards.take(50).forEach { card -> InfoRow(card.cardNo, "#${card.employeeNumber}${card.cardType?.let { " · $it" } ?: ""}") }
            if (cards.cards.size > 50) Text("Mostrando 50 de ${cards.shown}.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }
}
