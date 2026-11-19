package com.axzydev.checklab.clocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.Kpi
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

// ── Reglas de la biometría (puras, para pruebas) ───────────────────────────

internal const val FINGERPRINT_DEFAULT_MAX = 10

/** Nombre del alcance de la estación efectiva. */
internal fun fingerprintStationSource(source: String): String = when (source) {
    "tenant" -> "estación del cliente"
    "platform" -> "estación central de CheckLab"
    "env" -> "estación de desarrollo"
    else -> "sin estación"
}

/** Texto informativo de la estación de huellas (solo lectura en la app del cliente). */
internal fun fingerprintStationText(info: FingerprintStationInfo?): String = when {
    info == null -> "No se pudo consultar la estación de huellas."
    !info.configured -> "La estación de huellas no está configurada. Pide a soporte que configure una antes de capturar huellas."
    else -> buildString {
        append("Estación configurada (${fingerprintStationSource(info.source)})")
        info.url?.let { append(": $it") }
        info.username?.let { append(" · usuario $it") }
    }
}

/** Dedo disponibles (1..max) del estado de huellas de una persona. */
internal fun fingerprintFreeFingers(status: FingerprintStatus): List<Int> =
    (1..status.max.coerceAtLeast(1)).filter { it !in status.fingerIds }

internal fun fingerprintCountLabel(status: FingerprintStatus): String =
    "${status.fingerprints} / ${status.max.coerceAtLeast(1)} huellas"

/** ¿Se puede capturar? Permiso de escritura, estación configurada y al menos un dedo libre. */
internal fun canCaptureFingerprint(status: FingerprintStatus?, canWrite: Boolean, stationConfigured: Boolean): Boolean =
    canWrite && stationConfigured && status != null && fingerprintFreeFingers(status).isNotEmpty()

/** Texto de calidad de una captura: la calidad y el mínimo que exige el API. */
internal fun fingerprintQualityText(capture: FingerprintCapture): String =
    "Calidad ${capture.quality} / 100 (mínimo ${capture.minQuality})"

internal fun fingerprintQualityLow(capture: FingerprintCapture): Boolean = !capture.acceptable || capture.quality < capture.minQuality

/** Dedo sugerido: el primero libre y, si no hay, el 1. */
internal fun suggestedFinger(status: FingerprintStatus?): Int = status?.let { fingerprintFreeFingers(it).firstOrNull() } ?: 1

// ── Estado y ViewModel ─────────────────────────────────────────────────────

data class ClockFingerprintState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val devices: List<TimeClockDevice> = emptyList(),
    val serial: String = "",
    val station: FingerprintStationInfo? = null,
    val stationError: String? = null,
    val people: List<ClockPerson> = emptyList(),
    val peopleLoading: Boolean = true,
    val selectedUserId: String? = null,
    val selectedName: String = "",
    val selectedNumber: String = "",
    val status: FingerprintStatus? = null,
    val statusLoading: Boolean = false,
    val statusError: String? = null,
    val fingerNo: Int? = null,
    val capturing: Boolean = false,
    val capture: FingerprintCapture? = null,
    val applying: Boolean = false,
) {
    val stationConfigured: Boolean get() = station?.configured == true
}

/**
 * Huellas de una persona en el reloj: estado por dedo, captura con la estación y
 * alta en el equipo. La captura y el alta exigen `time_clock.write` (el API lo
 * valida; la pantalla además esconde los botones) y el alta pasa por el candado
 * de escritura del reloj, que el API reporta como `TIME_CLOCK_READ_ONLY`.
 */
class ClockFingerprintViewModel(private val api: TimeClockAdminApi) : ViewModel() {
    private val _state = MutableStateFlow(ClockFingerprintState())
    val state: StateFlow<ClockFingerprintState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null, notice = null, peopleLoading = true) }
        viewModelScope.launch {
            coroutineScope {
                val devicesJob = async { catching { api.status() } }
                val stationJob = async { catching { api.fingerprintStationInfo() } }
                val devices = devicesJob.await().getOrDefault(TimeClockStatus()).devices
                val serial = _state.value.serial.takeIf { current -> devices.any { it.clockSerial == current } }
                    ?: devices.firstOrNull()?.clockSerial.orEmpty()
                val peopleJob = if (serial.isBlank()) null else async { catching { api.people(serial) } }
                val station = stationJob.await()
                val people = peopleJob?.await()
                _state.update {
                    it.copy(
                        loading = false,
                        devices = devices,
                        serial = serial,
                        station = station.getOrNull(),
                        stationError = station.exceptionOrNull()?.message,
                        people = people?.getOrNull()?.people.orEmpty(),
                        peopleLoading = false,
                        error = people?.exceptionOrNull()?.message ?: station.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun selectClock(serial: String) {
        if (serial == _state.value.serial && _state.value.people.isNotEmpty()) return
        resetPerson(_state.value.copy(serial = serial, peopleLoading = true, people = emptyList(), error = null, notice = null))
        viewModelScope.launch {
            val result = catching { api.people(serial) }
            _state.update {
                it.copy(peopleLoading = false, people = result.getOrNull()?.people.orEmpty(), error = result.exceptionOrNull()?.message)
            }
        }
    }

    fun selectPerson(person: ClockPerson) {
        val userId = person.userId ?: return
        _state.update {
            it.copy(
                selectedUserId = userId,
                selectedName = person.name,
                selectedNumber = person.employeeNumber,
                status = null,
                statusError = null,
                capture = null,
                fingerNo = null,
                error = null,
                notice = null,
            )
        }
        loadStatus()
    }

    fun closePerson() {
        _state.update { it.copy(selectedUserId = null, selectedName = "", selectedNumber = "", status = null, statusError = null, capture = null, fingerNo = null) }
    }

    fun loadStatus() {
        val current = _state.value
        val userId = current.selectedUserId ?: return
        if (current.serial.isBlank()) return
        _state.update { it.copy(statusLoading = true, statusError = null) }
        viewModelScope.launch {
            try {
                val status = api.fingerprintStatus(userId, current.serial)
                _state.update {
                    it.copy(
                        statusLoading = false,
                        status = status,
                        fingerNo = it.fingerNo?.takeIf { finger -> finger !in status.fingerIds } ?: suggestedFinger(status),
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(statusLoading = false, statusError = e.message) }
            }
        }
    }

    fun chooseFinger(fingerNo: Int) {
        val current = _state.value
        val status = current.status ?: return
        if (fingerNo in status.fingerIds || fingerNo < 1 || fingerNo > status.max) return
        _state.update { it.copy(fingerNo = fingerNo, capture = null, error = null) }
    }

    fun capture() {
        val current = _state.value
        val userId = current.selectedUserId ?: return
        val fingerNo = current.fingerNo ?: return
        val status = current.status ?: return
        if (current.capturing || current.applying) return
        if (!current.stationConfigured) {
            _state.update { it.copy(error = "La estación de huellas no está configurada. Pide a soporte que la configure.") }
            return
        }
        if (fingerNo in status.fingerIds) {
            _state.update { it.copy(error = "El dedo $fingerNo ya tiene una huella registrada.") }
            return
        }
        if (status.fingerprints >= status.max) {
            _state.update { it.copy(error = "La persona ya tiene el máximo de ${status.max} huellas.") }
            return
        }
        _state.update { it.copy(capturing = true, capture = null, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val capture = api.fingerprintCapture(userId, current.serial, fingerNo)
                _state.update { it.copy(capturing = false, capture = capture) }
            } catch (e: ApiException) {
                _state.update { it.copy(capturing = false, error = e.message) }
            }
        }
    }

    fun apply() {
        val current = _state.value
        val userId = current.selectedUserId ?: return
        val capture = current.capture ?: return
        if (current.applying || current.capturing) return
        if (fingerprintQualityLow(capture)) {
            _state.update { it.copy(error = "${fingerprintQualityText(capture)}: coloca de nuevo el dedo y captura otra vez.") }
            return
        }
        _state.update { it.copy(applying = true, error = null) }
        viewModelScope.launch {
            try {
                val result = api.fingerprintApply(userId, current.serial, capture.captureId)
                _state.update {
                    it.copy(
                        applying = false,
                        capture = null,
                        fingerNo = null,
                        notice = "Huella del dedo ${result.fingerNo} registrada en el reloj (${result.fingerprints}/${it.status?.max ?: FINGERPRINT_DEFAULT_MAX}).",
                    )
                }
                loadStatus()
            } catch (e: ApiException) {
                _state.update { it.copy(applying = false, error = e.message) }
            }
        }
    }

    fun cancelCapture() {
        _state.update { it.copy(capture = null, fingerNo = null, error = null) }
    }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun resetPerson(next: ClockFingerprintState) {
        _state.value = next.copy(
            selectedUserId = null,
            selectedName = "",
            selectedNumber = "",
            status = null,
            statusError = null,
            capture = null,
            fingerNo = null,
        )
    }

    private suspend fun <T> catching(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ApiException) {
            Result.failure(e)
        }
}

// ── Pantalla ───────────────────────────────────────────────────────────────

/** Huellas de las personas vinculadas a un reloj: estado por dedo, captura y alta. */
@Composable
internal fun ColumnScope.ClockFingerprintTab(canWrite: Boolean, vm: ClockFingerprintViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }

    ClockMessages(state.error, state.notice)

    if (state.loading && state.devices.isEmpty()) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    if (state.devices.isEmpty()) {
        ClockEmptyCard("No hay relojes dados de alta. Da de alta uno en la pestaña Relojes.")
        return
    }

    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Estación de huellas")
        Text(fingerprintStationText(state.station), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        state.stationError?.let { Notice(it) }
        Text(
            "La configuración y la prueba de la estación se administran desde la consola de plataforma; aquí solo se consulta.",
            color = Brand.Muted,
            fontSize = 11.5.sp,
        )
    }

    val clockIndex = state.devices.indexOfFirst { it.clockSerial == state.serial }.coerceAtLeast(0)
    PillTabs(
        tabs = state.devices.map { it.name.ifBlank { it.clockSerial } },
        selected = clockIndex,
        onSelect = { vm.selectClock(state.devices[it].clockSerial) },
    )

    val linked = state.people.filter { it.userId != null }
    val term = search.trim().lowercase()
    val visible = linked.filter { person ->
        term.isEmpty() || person.name.lowercase().contains(term) || person.employeeNumber.lowercase().contains(term)
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Personas vinculadas a este reloj")
        if (linked.isEmpty() && !state.peopleLoading) {
            Text("No hay personas vinculadas en este reloj. Vincúlalas en la pestaña Diferencias.", color = Brand.Muted)
        }
        Field(search, { search = it }, "Buscar persona", imeAction = ImeAction.Search)
        if (state.peopleLoading) {
            CardSkeleton(Modifier.fillMaxWidth())
        } else {
            visible.take(50).forEach { person ->
                ListRow(
                    title = person.name,
                    detail = "#${person.employeeNumber}${if (person.employeeNumber == state.selectedNumber) " · elegida" else ""}",
                    status = if (person.employeeNumber == state.selectedNumber) "Elegida" else null,
                    statusColor = Brand.MintInk,
                    statusTint = Brand.MintSoft,
                    onClick = { vm.selectPerson(person) },
                )
            }
            if (visible.size > 50) Text("Mostrando 50 de ${visible.size}; usa la búsqueda para acotar.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }

    val userId = state.selectedUserId
    if (userId != null) {
        FingerprintPersonPanel(state, canWrite, vm)
    } else {
        Text(
            "Elige una persona para ver y capturar sus huellas.",
            color = Brand.Muted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun ColumnScope.FingerprintPersonPanel(state: ClockFingerprintState, canWrite: Boolean, vm: ClockFingerprintViewModel) {
    val status = state.status
    BentoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.selectedName, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (status != null) Kpi("Huellas", fingerprintCountLabel(status), accent = Brand.MintInk, tint = Brand.MintSoft)
        }
        Text("#${state.selectedNumber} · reloj ${state.serial}", color = Brand.Muted, fontSize = 12.sp)
        LinkButton("Cambiar de persona", vm::closePerson)
        if (state.statusLoading) {
            CardSkeleton(Modifier.fillMaxWidth())
            return@BentoCard
        }
        state.statusError?.let { Notice(it) }
        if (status == null) {
            if (!state.statusLoading && state.statusError == null) Notice("No se pudo leer el estado de huellas de la persona.", error = true)
            return@BentoCard
        }
        Text("Toca un dedo libre para capturarlo. Los dedos con palomita ya tienen huella registrada.", color = Brand.Muted, fontSize = 11.5.sp)
        for (rowStart in listOf(1, 6)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (rowStart until rowStart + 5).forEach { finger ->
                    val taken = finger in status.fingerIds
                    val free = finger <= status.max && !taken
                    FingerChip(
                        finger = finger,
                        taken = taken,
                        selected = state.fingerNo == finger,
                        enabled = canWrite && free && state.capture == null && !state.capturing && !state.applying,
                        onClick = { vm.chooseFinger(finger) },
                    )
                }
            }
        }
        val capture = state.capture
        if (state.capturing) {
            CaptureWaiting(state)
        } else if (capture != null) {
            CaptureReview(capture, state.applying, canWrite, onApply = vm::apply, onRetry = vm::capture)
        } else if (canCaptureFingerprint(status, canWrite, state.stationConfigured)) {
            PrimaryButton("Capturar huella del dedo ${state.fingerNo ?: "—"}", vm::capture, enabled = state.fingerNo != null)
            if (state.fingerNo == null) Text("Elige primero un dedo libre.", color = Brand.Muted, fontSize = 12.sp)
        } else if (!canWrite) {
            Text("Puedes consultar las huellas; capturarlas requiere el permiso de escritura de reloj.", color = Brand.Muted, fontSize = 12.sp)
        } else if (!state.stationConfigured) {
            Text("Sin estación configurada no se pueden capturar huellas; el resto de la ficha sigue funcionando normal.", color = Brand.Muted, fontSize = 12.sp)
        } else {
            Text("La persona ya tiene el máximo de ${status.max} huellas.", color = Brand.Muted, fontSize = 12.sp)
        }
        Text(
            "El API no permite borrar una huella individual: para quitarla, da de baja a la persona del reloj en la pestaña Personas.",
            color = Brand.Muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun RowScope.FingerChip(finger: Int, taken: Boolean, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val tint = when {
        taken -> Brand.MintSoft
        selected -> Brand.Navy
        else -> Brand.Surface
    }
    val color = when {
        taken -> Brand.MintInk
        selected -> Brand.Paper
        else -> Brand.Muted
    }
    Box(
        Modifier
            .weight(1f)
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint)
            .border(1.dp, if (selected || taken) tint else Brand.Line, RoundedCornerShape(10.dp))
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (taken) "✓ $finger" else "$finger", color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun CaptureWaiting(state: ClockFingerprintState) {
    var seconds by remember { mutableStateOf(0) }
    LaunchedEffect(state.capturing) {
        seconds = 0
        while (true) {
            delay(1000)
            seconds += 1
        }
    }
    Notice("Acerque el dedo a la estación de huellas. Lleva $seconds s esperando la captura…", error = false)
    Text(
        "Coloca el dedo firme sobre el lector y retíralo cuando la estación lo indique. Si la estación no responde, aquí aparecerá el motivo.",
        color = Brand.Muted,
        fontSize = 12.sp,
    )
}

@Composable
private fun CaptureReview(
    capture: FingerprintCapture,
    applying: Boolean,
    canWrite: Boolean,
    onApply: () -> Unit,
    onRetry: () -> Unit,
) {
    InfoRow("Calidad de la captura", fingerprintQualityText(capture))
    if (fingerprintQualityLow(capture)) {
        Notice("La huella salió incompleta para la estación. Coloca de nuevo el dedo, sin moverlo, y captura otra vez.", error = true)
        LinkButton(if (applying) "Capturando…" else "Capturar de nuevo", onRetry)
    } else {
        Notice("Captura correcta: la huella del dedo ${capture.fingerNo} está lista para darse de alta.", error = false)
        if (canWrite) {
            PrimaryButton("Dar de alta la huella en el reloj", onApply, busy = applying)
            LinkButton("Capturar de nuevo", onRetry)
        } else {
            Text("Puedes consultar las huellas; darlas de alta requiere el permiso de escritura de reloj.", color = Brand.Muted, fontSize = 12.sp)
        }
    }
}
