package com.axzydev.checklab.nom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.core.device.DeviceKeyException
import com.axzydev.checklab.core.location.LocationProvider
import com.axzydev.checklab.core.location.LocationResult
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.storage.SecureStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Instant

data class MyWorkdayState(
    val loading: Boolean = true,
    /** Marcajes de hoy, del más viejo al más reciente. */
    val today: List<MyPunch> = emptyList(),
    /** Últimos 14 días, del más reciente al más viejo. */
    val history: List<MyPunch> = emptyList(),
    val pending: List<PunchRequest> = emptyList(),
    /** La persona no elige: la ubicación la decide la empresa (`geoEnabled`); esto solo existe para pruebas. */
    val shareLocation: Boolean = true,
    /** El cliente puede apagar la ubicación: entonces ni se pide ni se muestra. */
    val geoEnabled: Boolean = true,
    /** El cliente puede apagar la comida: entonces solo hay entrada y salida. */
    val lunchEnabled: Boolean = true,
    /** Falso si la persona checa solo en el reloj o el cliente apagó la checada desde la app. */
    val canPunch: Boolean = true,
    /** Canales de checada del cliente (`WEB`/`APP`/`CLOCK`); vacío si el API no los manda. */
    val punchChannels: List<String> = emptyList(),
    /** Falta aceptar el acuerdo de método de registro: el botón acepta y checa en un toque. */
    val agreementPending: Boolean = false,
    val agreementProposal: RecordProposal? = null,
    /** Aviso de privacidad del cliente; `null` mientras no llega o si el API no lo trae. */
    val privacy: MyPrivacyNotice? = null,
    /** Horario de hoy y si la entrada fue a tiempo; `null` sin red o si el API no lo trae. */
    val dayStatus: MyToday? = null,
    /** Correcciones que la persona pidió, de la más reciente a la más vieja. */
    val corrections: List<MyCorrection> = emptyList(),
    /** Teléfono registrado de la persona; `null` si aún no se sabe. */
    val device: DeviceRegistration? = null,
    /** Lo que se ve viene de la última vez que hubo red. */
    val offline: Boolean = false,
    val busy: Boolean = false,
    /** Checadas que la persona ya reportó en esta sesión: muestran "Enviada" en lugar de "Corregir". */
    val reported: Set<String> = emptySet(),
    val notice: String? = null,
    val error: String? = null,
) {
    /** Tipos de hoy, contando lo que espera en la cola: el siguiente paso no se repite sin red. */
    val todayTypes: List<PunchType>
        get() = today.filter { it.source == "REMOTE" }.mapNotNull { it.type } + pending.map { it.type }

    val next: List<PunchType> get() = nextPunchTypes(todayTypes, lunchEnabled)

    fun timeOf(type: PunchType): MyPunch? = today.lastOrNull { it.source == "REMOTE" && it.type == type }

    /** Falta aceptar el aviso vigente: la checada sigue, pero sin ubicación. */
    val privacyPending: Boolean get() = privacy?.pending == true

    /** RH exige checar desde el teléfono registrado y algo lo impide aquí. */
    val deviceBlock: DeviceBlock? get() = blockOfDevice(device)

    /** Solo se pide la ubicación si el cliente la usa, la persona la comparte y ya aceptó el aviso. */
    val asksLocation: Boolean get() = geoEnabled && shareLocation && !privacyPending

    val lastLocated: MyPunch? get() = history.firstOrNull { it.latitude != null && it.longitude != null }

    /** Qué decir cuando la app no puede checar: dónde sí puede y que aquí solo consulta. */
    val readOnlyNotice: PunchReadOnlyNotice get() = punchReadOnlyNotice(punchChannels)
}

/** Aviso de solo lectura del panel de checada (canal APP apagado por el cliente). */
data class PunchReadOnlyNotice(val title: String, val detail: String)

/**
 * Si la app puede checar según los canales que ya trae la sesión (`/auth/me`),
 * para no mostrar el botón mientras llega `/nom/me/telework`. `null` si la
 * sesión no trae canales (API anterior): no se puede deducir.
 */
fun canPunchAppFromChannels(channels: List<String>): Boolean? =
    if (channels.isEmpty()) null else "APP" in channels

/**
 * Aviso cuando la app no puede checar, según los canales del cliente: si hay
 * reloj se le remite a él (como antes); si solo hay web, a la web; si el
 * cliente apagó la checada remota, se le dice tal cual.
 */
fun punchReadOnlyNotice(channels: List<String>): PunchReadOnlyNotice = when {
    channels.isEmpty() || "CLOCK" in channels -> PunchReadOnlyNotice(
        title = "Checas en el reloj",
        detail = "Tu empresa registra tu jornada con el reloj checador. Aquí ves tus marcajes y puedes reportar si algo no coincide.",
    )
    "WEB" in channels -> PunchReadOnlyNotice(
        title = "Checas desde la web",
        detail = "Tu empresa no permite checar desde la app móvil. Registra tu checada desde la web; aquí ves tus marcajes y puedes reportar si algo no coincide.",
    )
    else -> PunchReadOnlyNotice(
        title = "Checada remota deshabilitada",
        detail = "Tu empresa no permite checar desde la app en este momento. Aquí ves tus marcajes y puedes reportar si algo no coincide.",
    )
}

/**
 * Portal del trabajador: checar con o sin red, con la ubicación del momento,
 * y ver sus marcajes. Las reglas viven en el API; aquí solo se muestran.
 */
class MyWorkdayViewModel(
    private val api: NomApi,
    private val store: SecureStore,
    private val worker: WorkerApi,
    private val devices: DeviceBinding,
) : ViewModel() {
    private val _state = MutableStateFlow(MyWorkdayState())
    val state: StateFlow<MyWorkdayState> = _state.asStateFlow()

    private var queue: PunchQueue? = null
    private var snapshot: WorkdayCache? = null
    private var refreshing: Job? = null
    private var retrying: Job? = null
    private var timezone = TimeZone.of("America/Mexico_City")
    private var userId: String? = null

    fun start(me: Me) {
        timezone = me.tenant?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: timezone
        userId = me.id
        _state.update { it.copy(device = devices.cached(me.id)) }
        queue = PunchQueue(store, api, me.id)
        snapshot = WorkdayCache(store, me.id)
        // La sesión ya trae los canales del cliente: si no hay APP, se oculta la
        // checada desde el inicio, sin esperar a `/nom/me/telework`.
        val tenantChannels = me.tenant?.punchChannels.orEmpty()
        val tenantCanPunch = canPunchAppFromChannels(tenantChannels)
        if (tenantCanPunch != null) {
            _state.update { it.copy(punchChannels = tenantChannels, canPunch = it.canPunch && tenantCanPunch) }
        }
        refresh()
    }

    /**
     * Manda la cola y vuelve a leer el día. Sin red se queda con lo último que
     * se leyó (guardado cifrado), para que el siguiente paso no se repita al
     * abrir la app sin señal. Una lectura a la vez: el regreso a la app y el
     * reintento no se encimen.
     */
    fun refresh() {
        val q = queue ?: return
        if (refreshing?.isActive == true) return
        refreshing = viewModelScope.launch {
            if (_state.value.history.isEmpty()) snapshot?.load()?.let { cached -> applySnapshot(cached) }
            _state.update { it.copy(loading = it.history.isEmpty() && !it.offline, pending = q.pending()) }
            val rejected = q.flush()
            try {
                // Las lecturas van en su propio ámbito: sin red, la falla llega al catch y no tumba la recarga.
                coroutineScope {
                    val todayKey = Clock.System.todayIn(timezone)
                    val from = todayKey.minus(DatePeriod(days = 13))
                    val historyCall = async { api.myPunches(from = from.toString(), to = todayKey.toString(), limit = 300) }
                    val settingsCall = async { runCatching { api.punchSettings() }.getOrNull() }
                    val privacyCall = async { runCatching { worker.myPrivacy() }.getOrNull() }
                    val todayCall = async { runCatching { api.today() }.getOrNull() }
                    val correctionsCall = async { runCatching { api.myCorrections() }.getOrNull() }
                    val deviceCall = async { userId?.let { id -> runCatching { devices.register(id) }.getOrNull() } }
                    val history = historyCall.await().sortedByDescending { it.occurredAt }
                    val settings = settingsCall.await()
                    val privacy = privacyCall.await()
                    val agreementPending = settings?.remoteAgreementPending == true
                    val proposal = if (agreementPending) runCatching { worker.recordProposal() }.getOrNull() else null
                    _state.update {
                        it.copy(
                            loading = false,
                            offline = false,
                            today = todayOf(history),
                            history = history,
                            geoEnabled = settings?.remoteGeolocationEnabled ?: it.geoEnabled,
                            lunchEnabled = settings?.lunchPunchEnabled ?: it.lunchEnabled,
                            canPunch = settings?.canPunchFromApp ?: it.canPunch,
                            agreementPending = settings?.remoteAgreementPending ?: it.agreementPending,
                            agreementProposal = proposal ?: it.agreementProposal,
                            privacy = privacy ?: it.privacy,
                            punchChannels = settings?.punchChannels?.takeIf { channels -> channels.isNotEmpty() } ?: it.punchChannels,
                            dayStatus = todayCall.await() ?: it.dayStatus,
                            corrections = correctionsCall.await() ?: it.corrections,
                            device = deviceCall.await() ?: it.device,
                            pending = q.pending(),
                            error = rejected.firstOrNull()?.let { e -> "Una checada guardada sin red no se aceptó: ${e.message}" },
                        )
                    }
                    saveSnapshot()
                }
            } catch (e: ApiException) {
                _state.update {
                    it.copy(
                        loading = false,
                        offline = e.isNetwork,
                        today = todayOf(it.history),
                        pending = q.pending(),
                        error = rejected.firstOrNull()?.let { r -> "Una checada guardada sin red no se aceptó: ${r.message}" } ?: if (e.isNetwork) null else e.message,
                    )
                }
            }
            if (needsRetry()) keepRetrying()
        }
    }

    private fun todayOf(history: List<MyPunch>): List<MyPunch> {
        val key = Clock.System.todayIn(timezone).toString()
        return history.filter { dayOf(it.occurredAt) == key }.sortedBy { it.occurredAt }
    }

    private fun applySnapshot(cached: WorkdaySnapshot) = _state.update {
        it.copy(
            offline = true,
            loading = false,
            history = cached.history,
            today = todayOf(cached.history),
            geoEnabled = cached.geoEnabled,
            lunchEnabled = cached.lunchEnabled,
            canPunch = it.canPunch && cached.canPunch,
            punchChannels = cached.punchChannels.ifEmpty { it.punchChannels },
            corrections = cached.corrections,
        )
    }

    private fun saveSnapshot() {
        val s = _state.value
        snapshot?.save(WorkdaySnapshot(s.history, s.geoEnabled, s.lunchEnabled, s.canPunch, s.punchChannels, s.corrections))
    }

    private fun needsRetry() = _state.value.pending.isNotEmpty() || _state.value.offline

    /** Mientras haya checadas sin enviar o no haya red se reintenta solo; con todo enviado el ciclo termina. */
    private fun keepRetrying() {
        if (retrying?.isActive == true) return
        retrying = viewModelScope.launch {
            while (needsRetry()) {
                delay(RETRY_MS)
                if (needsRetry()) refresh()
            }
        }
    }

    fun dismiss() = _state.update { it.copy(notice = null, error = null) }

    /** Acepta la versión del aviso que la persona leyó; si cambió mientras tanto, recarga el texto nuevo. */
    fun acceptPrivacy() {
        val s = _state.value
        val privacy = s.privacy ?: return
        if (s.busy || !privacy.pending) return
        _state.update { it.copy(busy = true, notice = null, error = null) }
        viewModelScope.launch {
            try {
                val updated = worker.acceptPrivacy(privacy.version)
                _state.update { it.copy(privacy = updated, notice = "Aceptaste el aviso de privacidad.") }
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
                if (!e.isNetwork) refresh()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Un toque: acepta el acuerdo de método y registra el siguiente paso. */
    fun acceptAgreementAndPunch(location: LocationProvider) {
        val s = _state.value
        val proposal = s.agreementProposal ?: return
        if (s.busy) return
        _state.update { it.copy(busy = true, notice = null, error = null) }
        viewModelScope.launch {
            try {
                worker.acceptRecordAgreement(proposal)
                _state.update { it.copy(busy = false, agreementPending = false) }
                _state.value.next.firstOrNull()?.let { punch(it, location) }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun punch(type: PunchType, location: LocationProvider) {
        val q = queue ?: return
        val s = _state.value
        if (s.busy || type !in s.next) return
        // El canal APP está apagado: ni se pide ubicación ni se encola nada.
        if (!s.canPunch) {
            _state.update { it.copy(error = "La checada desde la app no está habilitada para tu empresa.") }
            return
        }
        if (s.agreementPending) {
            _state.update { it.copy(error = "Antes de checar, acepta el acuerdo de método de registro.") }
            return
        }
        s.deviceBlock?.let { block ->
            _state.update { it.copy(error = block.message) }
            return
        }
        _state.update { it.copy(busy = true, notice = null, error = null) }
        viewModelScope.launch {
            try {
                var locationNote: String? = null
                if (s.geoEnabled && s.shareLocation && s.privacyPending) {
                    locationNote = "sin ubicación (falta aceptar el aviso de privacidad)"
                }
                val fix = if (s.asksLocation) {
                    when (val r = location.current()) {
                        is LocationResult.Found -> r.fix
                        LocationResult.Denied -> null.also { locationNote = "sin ubicación (no diste permiso)" }
                        LocationResult.Unavailable -> null.also { locationNote = "sin ubicación (no hubo señal)" }
                    }
                } else {
                    null
                }
                val unsigned = PunchRequest(
                    type = type,
                    clientEventId = newEventId(),
                    latitude = fix?.latitude,
                    longitude = fix?.longitude,
                    gpsAccuracyMeters = fix?.accuracyMeters,
                )
                // Lo guardado puede ser viejo (RH acaba de exigir el teléfono): se pregunta
                // al API justo antes de checar; sin red se usa lo último que dijo.
                val id = userId
                val device = id?.let { runCatching { devices.register(it) }.getOrNull() } ?: s.device
                _state.update { it.copy(device = device) }
                blockOfDevice(device)?.let { block ->
                    _state.update { it.copy(error = block.message) }
                    return@launch
                }
                // RH exige el teléfono registrado: la checada se firma con huella o Face ID
                // antes de mandarla o guardarla sin red.
                val request = if (device?.required == true && id != null) devices.sign(id, device, unsigned) else unsigned
                val notice = when (val outcome = q.punch(request)) {
                    is PunchOutcome.Sent -> {
                        keepSent(outcome.punch)
                        "${type.label} registrada a las ${timeOf(outcome.punch.occurredAt)}"
                    }
                    is PunchOutcome.Queued -> "${type.label} guardada sin conexión; se enviará sola (${outcome.pending} pendiente${if (outcome.pending > 1) "s" else ""})"
                }
                _state.update { it.copy(notice = listOfNotNull(notice, locationNote).joinToString(" · ")) }
                refresh()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
                if (e.code.startsWith("DEVICE_")) refreshDevice()
            } catch (e: DeviceKeyException) {
                val message = if (e is DeviceKeyException.Invalidated) "${e.message} RH debe aprobar de nuevo tu teléfono para checar." else e.message
                _state.update { it.copy(error = message) }
                if (e is DeviceKeyException.Invalidated) refreshDevice()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Relee solo el teléfono registrado: recargar todo el día borraría el aviso del error. */
    private suspend fun refreshDevice() {
        val id = userId ?: return
        runCatching { devices.register(id) }.getOrNull()?.let { device -> _state.update { it.copy(device = device) } }
    }

    /** La checada aceptada se pinta ya y se guarda: si la red cae antes de releer, el siguiente paso no se repite. */
    private fun keepSent(punch: RemotePunch) {
        _state.update { s ->
            if (s.history.any { it.id == punch.id }) return@update s
            val history = (listOf(MyPunch(punch.id, "REMOTE", punch.type, punch.occurredAt)) + s.history).sortedByDescending { it.occurredAt }
            s.copy(history = history, today = todayOf(history))
        }
        saveSnapshot()
    }

    /** Checada olvidada: la persona dice qué paso, qué día y a qué hora; RH la revisa. */
    fun reportMissingPunch(type: PunchType, dateKey: String, time: String, reason: String, onDone: () -> Unit) {
        if (reason.trim().length < 5) {
            _state.update { it.copy(error = "Explica el motivo con al menos 5 caracteres.") }
            return
        }
        val at = runCatching {
            val (h, m) = time.split(":").map { it.toInt() }
            LocalDateTime(LocalDate.parse(dateKey), LocalTime(h, m)).toInstant(timezone)
        }.getOrNull()
        if (at == null || at > Clock.System.now()) {
            _state.update { it.copy(error = "Elige un día y una hora que ya hayan pasado.") }
            return
        }
        viewModelScope.launch {
            try {
                api.reportMissingPunch(type, at.toString(), reason.trim())
                _state.update { it.copy(notice = "Listo: RH revisará tu corrección.", error = null) }
                onDone()
                refresh()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    fun todayKey(): String = Clock.System.todayIn(timezone).toString()

    /** `HH:mm` propuesto por la persona → instante ISO del mismo día del marcaje, en la zona del cliente. */
    fun expectedInstant(punchIso: String, time: String): String? {
        val match = Regex("""^(\d{1,2}):(\d{2})$""").find(time.trim()) ?: return null
        val hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].toInt()
        if (hour > 23 || minute > 59) return null
        return runCatching {
            val day = Instant.parse(punchIso).toLocalDateTime(timezone).date
            LocalDateTime(day, LocalTime(hour, minute)).toInstant(timezone).toString()
        }.getOrNull()
    }

    fun reportDiscrepancy(punchId: String, reason: String, expectedOccurredAt: String? = null, onDone: () -> Unit) {
        if (reason.trim().length < 5) {
            _state.update { it.copy(error = "Explica el motivo con al menos 5 caracteres.") }
            return
        }
        viewModelScope.launch {
            try {
                api.reportDiscrepancy(punchId, reason.trim(), expectedOccurredAt)
                _state.update { it.copy(notice = "Listo: RH revisará tu corrección.", error = null, reported = it.reported + punchId) }
                onDone()
                refresh()
            } catch (e: ApiException) {
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    /** Minutos desde la medianoche (zona del cliente) de un instante ISO. */
    fun minutesOf(iso: String): Int = runCatching {
        val t = Instant.parse(iso).toLocalDateTime(timezone)
        t.hour * 60 + t.minute
    }.getOrDefault(0)

    fun timeOf(iso: String): String = runCatching {
        val t = Instant.parse(iso).toLocalDateTime(timezone)
        "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }.getOrDefault("—")

    fun dayOf(iso: String): String = runCatching { Instant.parse(iso).toLocalDateTime(timezone).date.toString() }.getOrDefault("")

    /** "Hoy", "Ayer" o "vie 6 nov", en la zona del cliente. */
    fun dayLabel(dateKey: String): String = runCatching {
        val date = LocalDate.parse(dateKey)
        val today = Clock.System.todayIn(timezone)
        when (date) {
            today -> "Hoy"
            today.minus(DatePeriod(days = 1)) -> "Ayer"
            else -> "${WEEKDAYS[date.dayOfWeek.ordinal]} ${date.day} ${MONTHS[date.month.ordinal]}"
        }
    }.getOrDefault(dateKey)

    /** "martes 17 de noviembre", en la zona del cliente. */
    fun todayLong(): String {
        val date = Clock.System.todayIn(timezone)
        return "${LONG_WEEKDAYS[date.dayOfWeek.ordinal]} ${date.day} de ${LONG_MONTHS[date.month.ordinal]}"
    }

    private companion object {
        const val RETRY_MS = 30_000L
        val LONG_WEEKDAYS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
        val LONG_MONTHS = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
        val WEEKDAYS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
        val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    }
}
