package com.axzydev.checklab.clocks

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.DateField
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import org.koin.compose.viewmodel.koinViewModel

/** Distintivo con el color del tono (reutiliza los tonos de Asistencias). */
@Composable
internal fun ClockTonePill(text: String, tone: AttendanceTone) {
    val (color, tint) = when (tone) {
        AttendanceTone.Good -> Brand.MintInk to Brand.MintSoft
        AttendanceTone.Warn -> Brand.AmberInk to Brand.AmberSoft
        AttendanceTone.Bad -> Brand.Rose to Brand.RoseSoft
        AttendanceTone.Neutral -> Brand.Muted to Brand.Paper
    }
    Pill(text, color, tint)
}

/** Tarjeta de aviso para listas vacías. */
@Composable
internal fun ClockEmptyCard(text: String) {
    BentoCard(Modifier.fillMaxWidth()) { Text(text, color = Brand.Muted) }
}

/** Mensajes de la pantalla (aviso y error del API ya localizado). */
@Composable
internal fun ClockMessages(error: String?, notice: String?) {
    notice?.let { Notice(it, error = false) }
    error?.let { Notice(it) }
}

@Composable
internal fun ColumnScope.ClocksDashboardTab(
    canManage: Boolean,
    canSync: Boolean,
    vm: ClocksAdminViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    val timezone = vm.timezone
    var showRegister by rememberSaveable { mutableStateOf(false) }
    var editingSerial by rememberSaveable { mutableStateOf<String?>(null) }
    var retiringSerial by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsSerial by rememberSaveable { mutableStateOf<String?>(null) }
    var historySerial by rememberSaveable { mutableStateOf<String?>(null) }
    var punchesSerial by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { if (state.status == null && !state.loading) vm.load() }
    LaunchedEffect(settingsSerial) { settingsSerial?.let(vm::loadSettings) }
    LaunchedEffect(historySerial) { historySerial?.let(vm::loadHistory) }

    ClockMessages(state.error, state.notice)

    if (state.loading && state.status == null) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }

    val devices = state.status?.devices.orEmpty()
    ClockDashboardSummary(
        status = state.status,
        summary = state.summary,
        timezone = timezone,
        busy = state.busy,
        canSync = canSync,
        onSync = vm::syncNow,
        onReload = vm::load,
    )

    if (devices.isEmpty()) {
        ClockEmptyCard("Tu empresa aún no tiene relojes dados de alta. Da de alta el primero con su dirección IP.")
    }
    devices.forEach { device ->
        val summary = state.summary?.clocks?.firstOrNull { it.serial == device.clockSerial }
        val check = state.connectionChecks[device.clockSerial]
        ClockDeviceCard(
            device = device,
            summary = summary,
            timezone = timezone,
            check = check,
            canManage = canManage,
            onTest = { vm.testConnection(device.clockSerial) },
            onSettings = { settingsSerial = device.clockSerial },
            onHistory = { historySerial = device.clockSerial },
            onPunches = { punchesSerial = device.clockSerial },
            onEdit = { editingSerial = device.clockSerial },
            onRotateKey = { vm.rotateKey(device.clockSerial) },
            onRetire = { retiringSerial = device.clockSerial },
        )
        if (editingSerial == device.clockSerial) {
            EditClockForm(
                device = device,
                busy = state.busy,
                onSave = { input -> vm.updateClock(device.clockSerial, input) { editingSerial = null } },
                onCancel = { editingSerial = null },
            )
        }
    }

    if (canManage) {
        if (showRegister) {
            RegisterClockForm(busy = state.busy, onRegister = { input ->
                vm.register(input) { showRegister = false }
            }, onCancel = { showRegister = false })
        } else {
            PrimaryButton("Dar de alta un reloj", { showRegister = true }, busy = state.busy)
        }
    }

    if (canSync) {
        ImportRangeForm(busy = state.busy, onImport = vm::importRange)
    }

    state.status?.importJob?.let { import -> ClockImportCard(import, timezone) }

    state.apiKey?.let { key ->
        AlertDialog(
            onDismissRequest = vm::closeApiKey,
            title = { Text("API key del reloj") },
            text = {
                Column {
                    Text("Se muestra una sola vez: cópiala y guárdala. En la base solo queda su hash.", color = Brand.Muted, fontSize = 12.sp)
                    Text(key.apiKey, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    Text("Prefijo ${key.prefix} · ${key.clockSerial}", color = Brand.Muted, fontSize = 11.5.sp)
                }
            },
            confirmButton = { TextButton(onClick = vm::closeApiKey) { Text("Entendido", color = Brand.MintInk, fontWeight = FontWeight.Bold) } },
        )
    }

    retiringSerial?.let { serial ->
        val device = devices.firstOrNull { it.clockSerial == serial }
        AlertDialog(
            onDismissRequest = { retiringSerial = null },
            title = { Text("Dar de baja el reloj") },
            text = {
                Text(
                    "Dejará de sincronizarse, pero sus checadas y su cursor se conservan. " +
                        "¿Dar de baja «${device?.name ?: serial}»?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.retireClock(serial) { retiringSerial = null }
                }) { Text("Dar de baja", color = Brand.Rose, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { retiringSerial = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }

    settingsSerial?.let { serial ->
        ClockSettingsSheet(
            serial = serial,
            config = state.configs[serial],
            onReload = { vm.loadSettings(serial) },
            onClose = { settingsSerial = null },
        )
    }
    historySerial?.let { serial ->
        ClockHistorySheet(history = state.history, timezone = timezone, onClose = {
            historySerial = null
            vm.closeHistory()
        })
    }
    punchesSerial?.let { serial ->
        val row = state.summary?.clocks?.firstOrNull { it.serial == serial }
        ClockPunchesSheet(
            title = row?.name ?: serial,
            punches = row?.recentPunches.orEmpty(),
            timezone = timezone,
            onClose = { punchesSerial = null },
        )
    }
}

@Composable
private fun ClockDashboardSummary(
    status: TimeClockStatus?,
    summary: ClockSummary?,
    timezone: String,
    busy: Boolean,
    canSync: Boolean,
    onSync: () -> Unit,
    onReload: () -> Unit,
) {
    val roster = summary?.roster ?: RosterFacts()
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Estado de los relojes")
        Text(devicesSyncSummary(status ?: TimeClockStatus()), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            if (status?.configured == false) {
                "La API no tiene credenciales con las que conectar a los relojes."
            } else {
                "Última lectura: ${clockStamp(summary?.generatedAt, summary?.timezone ?: timezone)}"
            },
            color = if (status?.configured == false) Brand.Rose else Brand.Muted,
            fontSize = 11.5.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Checadas de hoy", "${summary?.clocks?.sumOf { it.punchesToday } ?: 0}", Modifier.weight(1f), accent = Brand.MintInk)
            Kpi("Sin vincular", "${roster.unlinked}", Modifier.weight(1f), accent = if (roster.unlinked > 0) Brand.AmberInk else Brand.Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("Bajas por confirmar", "${roster.pendingRemovals}", Modifier.weight(1f), accent = if (roster.pendingRemovals > 0) Brand.Rose else Brand.Muted)
            Kpi("Reaparecidos", "${roster.reappeared}", Modifier.weight(1f), accent = if (roster.reappeared > 0) Brand.AmberInk else Brand.Muted)
        }
        if (summary?.alerts?.isNotEmpty() == true) {
            summary.alerts.forEach { alert ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ClockTonePill(clockAlertText(alert.code), clockAlertTone(alert.severity))
                    if (alert.count > 0) Text(" ${alert.count}", color = Brand.Muted, fontSize = 12.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canSync) PrimaryButton("Sincronizar ahora", onSync, Modifier.weight(1f), busy = busy)
            SecondaryButton("Actualizar", onReload, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ClockDeviceCard(
    device: TimeClockDevice,
    summary: ClockSummaryRow?,
    timezone: String,
    check: ConnectionCheck?,
    canManage: Boolean,
    onTest: () -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onPunches: () -> Unit,
    onEdit: () -> Unit,
    onRotateKey: () -> Unit,
    onRetire: () -> Unit,
) {
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(device.name.ifBlank { device.clockSerial }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(device.clockSerial, color = Brand.Muted, fontSize = 11.5.sp)
            }
            ClockTonePill(connectionLabel(summary?.connection ?: "NOT_READ"), connectionTone(summary?.connection ?: "NOT_READ"))
        }
        ClockTonePill(deviceSyncLabel(device), deviceSyncTone(device))
        InfoRow("Dirección", device.url.ifBlank { "—" })
        InfoRow("Cuenta para asistencia", if (device.countsAttendance) "Sí" else "No")
        InfoRow("Escritura en el reloj", if (device.writeEnabled) "Habilitada" else "Deshabilitada")
        InfoRow("Usuario del reloj", device.username ?: "Del sistema")
        InfoRow("Checadas guardadas", "${device.punches}")
        InfoRow("Última checada", clockStamp(device.lastPunch, timezone))
        InfoRow("Última sincronización", clockStamp(device.syncedAt, timezone))
        if (device.model != null) InfoRow("Modelo", device.model)
        device.inProgress?.let { progress ->
            Text(
                "Sincronizando: ${progress.readCount} revisadas, ${progress.newCount} nuevas" +
                    (progress.remaining?.let { ", faltan $it" } ?: ""),
                color = Brand.Muted,
                fontSize = 12.sp,
            )
        }
        device.lastRun?.error?.let { Text("Último fallo: $it", color = Brand.Rose, fontSize = 12.sp) }
        check?.let {
            if (it.testing) Skeleton(Modifier.fillMaxWidth(0.6f), 14)
            else if (it.ok) Text("Conexión correcta${it.detail?.let { d -> " · $d" } ?: ""}.", color = Brand.MintInk, fontSize = 12.sp)
            else Notice("No se pudo conectar: ${it.detail ?: "sin detalle"}", )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LinkButton("Probar conexión", onTest)
            LinkButton("Configuración", onSettings)
            LinkButton("Historial", onHistory)
            if (device.countsAttendance) LinkButton("Checadas de hoy", onPunches)
            if (canManage) {
                LinkButton("Editar", onEdit)
                LinkButton("API key", onRotateKey)
                LinkButton("Dar de baja", onRetire)
            }
        }
    }
}

@Composable
private fun RegisterClockForm(busy: Boolean, onRegister: (RegisterClockInput) -> Unit, onCancel: () -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var countsAttendance by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    BentoCard(Modifier.fillMaxWidth(), tint = Brand.Paper) {
        Eyebrow("Alta de reloj")
        Text("Se conecta antes de guardarlo: si la dirección o la contraseña no sirven, no queda dado de alta.", color = Brand.Muted, fontSize = 12.sp)
        Field(url, { url = it }, "Dirección (IP o URL)", keyboardType = KeyboardType.Uri)
        Field(name, { name = it }, "Nombre para identificarlo")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cuenta para entradas/salidas", Modifier.weight(1f), fontSize = 14.sp)
            Switch(countsAttendance, { countsAttendance = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
        }
        Eyebrow("Credenciales del equipo (opcional)")
        Text("Write-only: se guardan cifradas y nunca se vuelven a mostrar. Sin ellas se usa el usuario del sistema.", color = Brand.Muted, fontSize = 11.5.sp)
        Field(username, { username = it }, "Usuario del reloj")
        Field(password, { password = it }, "Contraseña del reloj", password = true)
        error?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancelar", { onCancel() }, Modifier.weight(1f))
            PrimaryButton("Dar de alta", {
                val problem = validateClockUrl(url) ?: validateClockName(name) ?: validateClockPassword(username, password)
                if (problem != null) {
                    error = problem
                } else {
                    error = null
                    onRegister(
                        RegisterClockInput(
                            url = url.trim(),
                            name = name.trim().ifBlank { null },
                            countsAttendance = countsAttendance,
                            username = username.trim().ifBlank { null },
                            password = password.ifBlank { null },
                        ),
                    )
                }
            }, Modifier.weight(1f), busy = busy)
        }
    }
}

@Composable
private fun EditClockForm(device: TimeClockDevice, busy: Boolean, onSave: (UpdateClockInput) -> Unit, onCancel: () -> Unit) {
    var name by remember(device.clockSerial) { mutableStateOf(device.name) }
    var countsAttendance by remember(device.clockSerial) { mutableStateOf(device.countsAttendance) }
    var writeEnabled by remember(device.clockSerial) { mutableStateOf(device.writeEnabled) }
    var username by remember(device.clockSerial) { mutableStateOf("") }
    var password by remember(device.clockSerial) { mutableStateOf("") }
    var error by remember(device.clockSerial) { mutableStateOf<String?>(null) }

    BentoCard(Modifier.fillMaxWidth(), tint = Brand.Paper) {
        Eyebrow("Editar ${device.clockSerial}")
        Field(name, { name = it }, "Nombre")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cuenta para entradas/salidas", Modifier.weight(1f), fontSize = 14.sp)
            Switch(countsAttendance, { countsAttendance = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Permitir escritura en el reloj", fontSize = 14.sp)
                Text("Altas, bajas y huellas desde la app", color = Brand.Muted, fontSize = 11.5.sp)
            }
            Switch(writeEnabled, { writeEnabled = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.MintInk))
        }
        Eyebrow("Cambiar credenciales (opcional)")
        Field(username, { username = it }, "Nuevo usuario del reloj")
        Field(password, { password = it }, "Nueva contraseña", password = true)
        error?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancelar", onCancel, Modifier.weight(1f))
            PrimaryButton("Guardar", {
                val problem = if (name.isBlank()) "Escribe el nombre del reloj." else validateClockPassword(username, password)
                if (problem != null) {
                    error = problem
                } else {
                    error = null
                    onSave(
                        UpdateClockInput(
                            name = name.trim(),
                            countsAttendance = countsAttendance,
                            writeEnabled = writeEnabled,
                            username = username.trim().ifBlank { null },
                            password = password.ifBlank { null },
                        ),
                    )
                }
            }, Modifier.weight(1f), busy = busy)
        }
    }
}

@Composable
private fun ImportRangeForm(busy: Boolean, onImport: (String, String) -> Unit) {
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }

    if (!open) {
        SecondaryButton("Importar checadas por rango", { open = true })
        return
    }
    BentoCard(Modifier.fillMaxWidth(), tint = Brand.Paper) {
        Eyebrow("Importación por rango")
        Text("Lee de los relojes las checadas de esos días y guarda las que falten (puede tardar).", color = Brand.Muted, fontSize = 11.5.sp)
        DateField("Desde", from, { from = it })
        DateField("Hasta", to, { to = it })
        error?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancelar", { open = false }, Modifier.weight(1f))
            PrimaryButton("Importar", {
                when {
                    from.isBlank() || to.isBlank() -> error = "Elige el rango de días completo."
                    from > to -> error = "El día inicial no puede ser posterior al final."
                    else -> {
                        error = null
                        onImport(from, to)
                        open = false
                    }
                }
            }, Modifier.weight(1f), busy = busy)
        }
    }
}

@Composable
private fun ClockImportCard(import: ClockImport, timezone: String) {
    BentoCard(Modifier.fillMaxWidth(), tint = Brand.AmberSoft) {
        Eyebrow("Importación por rango", color = Brand.AmberInk)
        InfoRow("Días", "${import.from} a ${import.to}")
        InfoRow("Checadas leídas", "${import.readCount} · nuevas ${import.newCount}")
        InfoRow("Inicio", clockStamp(import.startedAt, timezone))
        if (import.finishedAt == null) Text("Sigue en curso; su avance se actualiza al recargar.", color = Brand.AmberInk, fontSize = 12.sp)
        import.error?.let { Text("Falló: $it", color = Brand.Rose, fontSize = 12.sp) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockSettingsSheet(serial: String, config: ClockConfigState?, onReload: () -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.Paper) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Configuración del reloj", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(serial, color = Brand.Muted, fontSize = 12.sp)
            if (config?.loading == true || config == null) {
                CardSkeleton(Modifier.fillMaxWidth())
            } else if (config.error != null) {
                Notice(config.error)
            } else {
                val data = config.data
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Equipo")
                    InfoRow("Nombre en el reloj", data?.device?.name ?: "—")
                    InfoRow("Modelo", data?.device?.model ?: "—")
                    InfoRow("Firmware", data?.device?.firmware ?: "—")
                    InfoRow("MAC", data?.device?.mac ?: "—")
                }
                data?.hour?.let { hour ->
                    BentoCard(Modifier.fillMaxWidth()) {
                        Eyebrow("Hora")
                        InfoRow("Hora del reloj", hour.localTime)
                        InfoRow("Sincronización horaria", hour.mode ?: "—")
                        InfoRow("Zona del equipo", hour.zone ?: "—")
                        InfoRow(
                            "Diferencia con el servidor",
                            if (hour.driftSeconds == 0) "Sin diferencia" else "${if (hour.driftSeconds > 0) "+" else ""}${hour.driftSeconds} s",
                        )
                    }
                }
                data?.people?.let { people ->
                    BentoCard(Modifier.fillMaxWidth()) {
                        Eyebrow("Personas en el equipo")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Kpi("Personas", "${people.total}", Modifier.weight(1f))
                            Kpi("Rostro", "${people.withFace}", Modifier.weight(1f), accent = Brand.MintInk)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Kpi("Huella", "${people.withFingerprint}", Modifier.weight(1f), accent = Brand.MintInk)
                            Kpi("Tarjeta", "${people.withCard}", Modifier.weight(1f), accent = Brand.MintInk)
                        }
                    }
                }
                Text("Solo lectura: no se modifica nada en el equipo.", color = Brand.Muted, fontSize = 11.5.sp)
            }
            LinkButton("Volver a leer del reloj", onReload)
            SecondaryButton("Cerrar", onClose)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockHistorySheet(history: ClockSyncHistory?, timezone: String, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.Paper) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Historial de sincronización", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (history == null) {
                CardSkeleton(Modifier.fillMaxWidth())
            } else {
                BentoCard(Modifier.fillMaxWidth()) {
                    Eyebrow("Resumen")
                    InfoRow("Intentos", "${history.summary.attempts}")
                    InfoRow("Correctos", "${history.summary.okCount}")
                    InfoRow("Fallidos", "${history.summary.failCount}")
                    if (history.summary.failuresInARow > 0) InfoRow("Fallos seguidos", "${history.summary.failuresInARow}")
                    InfoRow("Último correcto", clockStamp(history.summary.lastOkAt, timezone))
                    history.summary.lastError?.let { Text("Último error: $it", color = Brand.Rose, fontSize = 12.sp) }
                }
                if (history.events.isEmpty()) ClockEmptyCard("El reloj no tiene intentos registrados.")
                history.events.forEach { event ->
                    BentoCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(triggerLabel(event.trigger), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            ClockTonePill(if (event.ok) "Correcto" else "Falló", if (event.ok) AttendanceTone.Good else AttendanceTone.Bad)
                        }
                        InfoRow("Inicio", clockStamp(event.startedAt, timezone))
                        InfoRow("Fin", clockStamp(event.finishedAt, timezone))
                        InfoRow("Checadas revisadas", "${event.readCount} · nuevas ${event.newCount}")
                        event.lastSerialNo?.let { InfoRow("Último consecutivo", "$it") }
                        event.error?.let { Text(it, color = Brand.Rose, fontSize = 12.sp) }
                    }
                }
            }
            SecondaryButton("Cerrar", onClose)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockPunchesSheet(title: String, punches: List<ClockPunchRow>, timezone: String, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.Paper) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Checadas de hoy · $title", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (punches.isEmpty()) ClockEmptyCard("El reloj no registra checadas hoy.")
            punches.forEach { punch ->
                BentoCard(Modifier.fillMaxWidth()) {
                    Text(punch.name.ifBlank { punch.employeeNumber }, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    InfoRow("Hora", clockStamp(punch.occurredAt, timezone))
                    InfoRow("Número", punch.employeeNumber)
                    InfoRow("Identificación", punch.method.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
            SecondaryButton("Cerrar", onClose)
        }
    }
}
