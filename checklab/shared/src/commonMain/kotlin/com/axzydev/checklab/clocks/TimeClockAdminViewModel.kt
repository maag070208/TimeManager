package com.axzydev.checklab.clocks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

private suspend fun <T> catchingApi(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: ApiException) {
        Result.failure(e)
    }

// ── Dashboard y relojes ─────────────────────────────────────────────────────

data class ClockConfigState(val loading: Boolean = false, val data: ClockConfig? = null, val error: String? = null)

data class ConnectionCheck(val testing: Boolean = true, val ok: Boolean = false, val detail: String? = null)

data class ClocksAdminState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val status: TimeClockStatus? = null,
    val summary: ClockSummary? = null,
    val configs: Map<String, ClockConfigState> = emptyMap(),
    val connectionChecks: Map<String, ConnectionCheck> = emptyMap(),
    val history: ClockSyncHistory? = null,
    val apiKey: ClockApiKey? = null,
)

/**
 * Dashboard del reloj y alta/edición/baja de equipos. Todo lo que escribe exige
 * `time_clocks.manage` en el API; la pantalla además esconde los botones.
 */
class ClocksAdminViewModel(private val api: TimeClockAdminApi, private val zone: () -> String) : ViewModel() {
    private val _state = MutableStateFlow(ClocksAdminState())
    val state: StateFlow<ClocksAdminState> = _state.asStateFlow()

    val timezone: String get() = zone()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            coroutineScope {
                val statusJob = async { catchingApi { api.status() } }
                val summaryJob = async { catchingApi { api.summary() } }
                val status = statusJob.await()
                val summary = summaryJob.await()
                _state.update {
                    it.copy(
                        loading = false,
                        status = status.getOrNull(),
                        summary = summary.getOrNull(),
                        error = status.exceptionOrNull()?.message ?: summary.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun syncNow() = act("Sincronización de los relojes iniciada.") { api.sync() }

    fun importRange(from: String, to: String) = act("Importación de checadas iniciada; su avance aparece en el estado.") {
        api.startImport(ClockImportInput(from, to))
    }

    /** Prueba la conexión leyendo la identidad del equipo (no escribe nada). */
    fun testConnection(serial: String) {
        _state.update { it.copy(connectionChecks = it.connectionChecks + (serial to ConnectionCheck())) }
        viewModelScope.launch {
            val result = catchingApi { api.inspectOverview(serial) }
            _state.update {
                it.copy(
                    connectionChecks = it.connectionChecks + (
                        serial to result.fold(
                            onSuccess = { check -> ConnectionCheck(testing = false, ok = true, detail = check.device.model ?: check.device.serialNumber) },
                            onFailure = { e -> ConnectionCheck(testing = false, ok = false, detail = e.message) },
                        )
                        ),
                    notice = if (result.isSuccess) "El reloj respondió: conexión correcta." else it.notice,
                )
            }
        }
    }

    fun loadSettings(serial: String) {
        _state.update { it.copy(configs = it.configs + (serial to ClockConfigState(loading = true))) }
        viewModelScope.launch {
            val result = catchingApi { api.clockSettings(serial) }
            _state.update {
                it.copy(
                    configs = it.configs + (
                        serial to result.fold(
                            onSuccess = { config -> ClockConfigState(data = config) },
                            onFailure = { e -> ClockConfigState(error = e.message) },
                        )
                        ),
                )
            }
        }
    }

    fun loadHistory(serial: String) {
        _state.update { it.copy(history = null) }
        viewModelScope.launch {
            catchingApi { api.clockEvents(serial) }.onSuccess { history -> _state.update { it.copy(history = history) } }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    fun closeHistory() = _state.update { it.copy(history = null) }

    fun rotateKey(serial: String) {
        viewModelScope.launch {
            catchingApi { api.rotateApiKey(serial) }
                .onSuccess { key -> _state.update { it.copy(apiKey = key, notice = "API key generada; se muestra una sola vez.") } }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    fun closeApiKey() = _state.update { it.copy(apiKey = null) }

    fun register(input: RegisterClockInput, onRegistered: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val device = api.register(input)
                _state.update { it.copy(busy = false, notice = "Reloj dado de alta: ${device.name}.") }
                onRegistered()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun updateClock(serial: String, input: UpdateClockInput, onSaved: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.updateClock(serial, input)
                _state.update { it.copy(busy = false, notice = "Reloj actualizado.") }
                onSaved()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun retireClock(serial: String, onRetired: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.retireClock(serial)
                _state.update { it.copy(busy = false, notice = "Reloj dado de baja; sus checadas se conservan.") }
                onRetired()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun act(notice: String, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(busy = false, notice = notice) }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

// ── Personas del reloj (CRUD en el equipo) ──────────────────────────────────

data class ClockPeopleState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val devices: List<TimeClockDevice> = emptyList(),
    val serial: String = "",
    val people: ClockPeopleList? = null,
    val unified: UnifiedPeople? = null,
    val unifiedLoading: Boolean = false,
)

/** Cada alta, cambio de nombre, baja o tarjeta ESCRIBE en el reloj por la API. */
class ClockPeopleViewModel(private val api: TimeClockAdminApi, private val zone: () -> String) : ViewModel() {
    private val _state = MutableStateFlow(ClockPeopleState())
    val state: StateFlow<ClockPeopleState> = _state.asStateFlow()

    val timezone: String get() = zone()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, unifiedLoading = true, error = null) }
        viewModelScope.launch {
            coroutineScope {
                val devicesJob = async { catchingApi { api.status() } }
                val unifiedJob = async { catchingApi { api.unifiedPeople() } }
                val devices = devicesJob.await().getOrDefault(TimeClockStatus()).devices
                val serial = _state.value.serial.takeIf { current -> devices.any { it.clockSerial == current } }
                    ?: devices.firstOrNull()?.clockSerial.orEmpty()
                val people = if (serial.isBlank()) null else catchingApi { api.people(serial) }
                _state.update {
                    it.copy(
                        loading = false,
                        devices = devices,
                        serial = serial,
                        people = people?.getOrNull(),
                        unified = unifiedJob.await().getOrNull(),
                        unifiedLoading = false,
                        error = people?.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun select(serial: String) {
        _state.update { it.copy(serial = serial, loading = true, error = null) }
        viewModelScope.launch {
            val result = catchingApi { api.people(serial) }
            _state.update { it.copy(loading = false, people = result.getOrNull(), error = result.exceptionOrNull()?.message) }
        }
    }

    fun create(input: ClockPersonInput, onDone: () -> Unit) =
        write("Persona dada de alta en el reloj.") { api.createPerson(_state.value.serial, input) }.also { onDone() }

    fun rename(employeeNumber: String, name: String, onDone: () -> Unit) {
        write("Nombre actualizado en el reloj.") { api.renamePerson(_state.value.serial, employeeNumber, name) }
        onDone()
    }

    fun remove(employeeNumber: String, onDone: () -> Unit) {
        write("Persona dada de baja del reloj.") { api.removePerson(_state.value.serial, employeeNumber) }
        onDone()
    }

    fun addCard(employeeNumber: String, cardNo: String, onDone: () -> Unit) {
        write("Tarjeta registrada.") { api.addCard(_state.value.serial, employeeNumber, cardNo) }
        onDone()
    }

    fun removeCard(cardNo: String) = write("Tarjeta quitada del reloj.") { api.removeCard(_state.value.serial, cardNo) }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun write(notice: String, block: suspend () -> Unit) {
        if (_state.value.busy) return
        val serial = _state.value.serial
        if (serial.isBlank()) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                val refreshed = catchingApi { api.people(serial) }
                _state.update {
                    it.copy(busy = false, notice = notice, people = refreshed.getOrNull() ?: it.people, error = refreshed.exceptionOrNull()?.message)
                }
                catchingApi { api.unifiedPeople() }.onSuccess { unified -> _state.update { it.copy(unified = unified) } }
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

// ── Vinculación número del reloj ↔ persona del sistema ──────────────────────

data class ClockEmployeesState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val rows: List<ClockEmployee> = emptyList(),
    val total: Int = 0,
    val summary: ClockEmployeesSummary = ClockEmployeesSummary(),
    val query: String = "",
    val status: String = "",
    val users: List<ClockSystemUser> = emptyList(),
    val savingNumber: String? = null,
)

/**
 * Empleados vistos en el reloj y su vínculo con las personas del sistema.
 * La pantalla de diferencias usa la misma lista completa para conciliar.
 */
class ClockEmployeesViewModel(private val api: TimeClockAdminApi, private val zone: () -> String) : ViewModel() {
    private val _state = MutableStateFlow(ClockEmployeesState())
    val state: StateFlow<ClockEmployeesState> = _state.asStateFlow()

    val timezone: String get() = zone()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            coroutineScope {
                val filters = buildMap {
                    val query = _state.value.query.trim()
                    if (query.isNotEmpty()) put("q", JsonPrimitive(query))
                    if (_state.value.status.isNotEmpty()) put("status", JsonPrimitive(_state.value.status))
                }
                val rowsJob = async { catchingApi { api.employees(1, PAGE_SIZE, filters) } }
                val usersJob = async { catchingApi { api.systemUsers() } }
                val result = rowsJob.await()
                val users = usersJob.await().getOrDefault(_state.value.users)
                _state.update {
                    it.copy(
                        loading = false,
                        rows = result.getOrNull()?.data ?: it.rows,
                        total = result.getOrNull()?.total ?: it.total,
                        summary = result.getOrNull()?.summary ?: it.summary,
                        users = users,
                        error = result.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun setQuery(value: String) {
        if (_state.value.query == value) return
        _state.update { it.copy(query = value) }
        load()
    }

    fun setStatus(value: String) {
        if (_state.value.status == value) return
        _state.update { it.copy(status = value) }
        load()
    }

    fun link(employeeNumber: String, userId: String, onDone: () -> Unit = {}) =
        write(employeeNumber) { api.linkEmployee(employeeNumber, userId) }
            .also { onDone() }

    fun unlink(employeeNumber: String, onDone: () -> Unit = {}) =
        write(employeeNumber) { api.unlinkEmployee(employeeNumber) }
            .also { onDone() }

    fun acceptSuggestion(row: ClockEmployee) {
        val suggestion = row.suggestion ?: return
        link(row.employeeNumber, suggestion.userId)
    }

    fun linkSuggested() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val result = api.linkSuggested()
                _state.update { it.copy(busy = false, notice = "${plural(result.linkedCount, "número vinculado", "números vinculados")} automáticamente.") }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun valuesForAssignment(): Map<String, List<String>> = assignmentByUser(_state.value.rows)

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun write(employeeNumber: String, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, savingNumber = employeeNumber, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(busy = false, savingNumber = null, notice = "Vínculo actualizado.") }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, savingNumber = null, error = e.message) }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 200
    }
}

// ── Padrón ──────────────────────────────────────────────────────────────────

data class ClockRosterState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val roster: TimeClockRoster? = null,
    val categories: List<RemovalCategory> = emptyList(),
    val lastResult: RosterRunResult? = null,
)

class ClockRosterViewModel(private val api: TimeClockAdminApi, private val zone: () -> String) : ViewModel() {
    private val _state = MutableStateFlow(ClockRosterState())
    val state: StateFlow<ClockRosterState> = _state.asStateFlow()

    val timezone: String get() = zone()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            coroutineScope {
                val rosterJob = async { catchingApi { api.roster() } }
                val categoriesJob = async { catchingApi { api.removalCategories() } }
                val roster = rosterJob.await()
                val categories = categoriesJob.await()
                _state.update {
                    it.copy(
                        loading = false,
                        roster = roster.getOrNull() ?: it.roster,
                        categories = categories.getOrDefault(it.categories),
                        error = roster.exceptionOrNull()?.message ?: categories.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun runRoster() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val result = api.runRoster()
                _state.update { it.copy(busy = false, lastResult = result, notice = "Padrón revisado: ${rosterRunText(result)}.") }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun applyRemoval(employeeNumber: String, input: RosterRemovalInput, onDone: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.applyRemoval(employeeNumber, input)
                _state.update { it.copy(busy = false, notice = "Baja aplicada con su motivo.") }
                onDone()
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun dismissRemoval(employeeNumber: String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                api.dismissRemoval(employeeNumber)
                _state.update { it.copy(busy = false, notice = "Baja pendiente descartada.") }
                load()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }
}

// ── Inspección (solo lectura del equipo) ────────────────────────────────────

data class ClockInspectState(
    val loading: Boolean = true,
    val error: String? = null,
    val notice: String? = null,
    val busy: Boolean = false,
    val devices: List<TimeClockDevice> = emptyList(),
    val serial: String = "",
    val days: Int = 2,
    val overview: ClockInspectOverview? = null,
    val users: ClockInspectUsers? = null,
    val cards: ClockInspectCards? = null,
    val events: ClockInspectEvents? = null,
    val camera: ClockCamera? = null,
)

/** Todo se LEE del reloj: identidad, personas, tarjetas, eventos y cámara. */
class ClockInspectViewModel(private val api: TimeClockAdminApi, private val zone: () -> String) : ViewModel() {
    private val _state = MutableStateFlow(ClockInspectState())
    val state: StateFlow<ClockInspectState> = _state.asStateFlow()

    val timezone: String get() = zone()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null, notice = null) }
        viewModelScope.launch {
            val devices = catchingApi { api.status() }.getOrNull()?.devices.orEmpty()
            val serial = _state.value.serial.takeIf { current -> devices.any { it.clockSerial == current } }
                ?: devices.firstOrNull()?.clockSerial.orEmpty()
            _state.update { it.copy(devices = devices, serial = serial) }
            if (serial.isNotBlank()) read(serial)
        }
    }

    fun select(serial: String) {
        if (_state.value.serial == serial) return
        _state.update { it.copy(serial = serial, loading = true) }
        viewModelScope.launch { read(serial) }
    }

    fun setDays(days: Int) {
        if (_state.value.days == days) return
        _state.update { it.copy(days = days, loading = true) }
        viewModelScope.launch { read(_state.value.serial) }
    }

    private suspend fun read(serial: String) {
        if (serial.isBlank()) {
            _state.update { it.copy(loading = false) }
            return
        }
        coroutineScope {
            val days = _state.value.days
            val overviewJob = async { catchingApi { api.inspectOverview(serial) } }
            val usersJob = async { catchingApi { api.inspectUsers(serial) } }
            val cardsJob = async { catchingApi { api.inspectCards(serial) } }
            val eventsJob = async { catchingApi { api.inspectEvents(serial, days) } }
            val cameraJob = async { catchingApi { api.inspectCamera(serial) } }
            val overview = overviewJob.await()
            val users = usersJob.await()
            val cards = cardsJob.await()
            val events = eventsJob.await()
            val camera = cameraJob.await()
            _state.update {
                it.copy(
                    loading = false,
                    overview = overview.getOrNull(),
                    users = users.getOrNull() ?: it.users,
                    cards = cards.getOrNull() ?: it.cards,
                    events = events.getOrNull(),
                    camera = camera.getOrNull(),
                    error = overview.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }
}
