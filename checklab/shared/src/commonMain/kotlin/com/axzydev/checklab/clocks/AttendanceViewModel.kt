package com.axzydev.checklab.clocks

import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.approvals.ListViewModel
import com.axzydev.checklab.auth.TenantInfo
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.core.pdf.pdfLayout
import com.axzydev.checklab.core.pdf.renderPdf
import com.axzydev.checklab.core.share.FileSharePayload
import com.axzydev.checklab.core.share.SharePayload
import com.axzydev.checklab.home.Slot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Datos de la pantalla: la página ya acumulada, el resumen del periodo y los departamentos del filtro. */
data class AttendanceData(
    val rows: List<AttendanceRow>,
    val summary: AttendanceSummary,
    val departments: List<AttendanceDepartment>,
    val hasMore: Boolean,
)

/** Detalle de un día tocado en la rejilla: sus tramos (sesiones) llegan después. */
data class AttendanceDetail(
    val employeeName: String,
    val employeeNumber: String?,
    val day: AttendanceDay,
    val sessions: List<AttendanceSession> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** Contenido listo para el menú de compartir; [seq] avisa a la pantalla de cada pedido nuevo. */
data class AttendanceShareState(
    val seq: Int = 0,
    val busy: Boolean = false,
    val payload: SharePayload? = null,
    val file: FileSharePayload? = null,
    val error: String? = null,
)

/**
 * Asistencias del administrador del cliente: una fila por persona con cada día
 * del periodo, vistas rápidas y filtros, igual que la pantalla web
 * (`web/src/features/access/report`). El servidor resuelve el rango del periodo
 * en la zona del cliente y clasifica cada día contra su horario.
 */
class AttendanceViewModel(
    private val api: AttendanceApi,
    private val today: () -> LocalDate,
    private val tenant: () -> TenantInfo? = { null },
) : ListViewModel<AttendanceData>() {
    var period: String = "WEEK"
        private set
    var date: String = today().toString()
        private set
    var view: String = "ALL"
        private set
    var departmentId: String = ""
        private set
    var query: String = ""
        private set
    var includeInactive: Boolean = false
        private set

    private val _departments = MutableStateFlow<List<AttendanceDepartment>>(emptyList())
    val departments: StateFlow<List<AttendanceDepartment>> = _departments.asStateFlow()

    private val _detail = MutableStateFlow<AttendanceDetail?>(null)
    val detail: StateFlow<AttendanceDetail?> = _detail.asStateFlow()

    private val _share = MutableStateFlow(AttendanceShareState())
    val share: StateFlow<AttendanceShareState> = _share.asStateFlow()

    private var page = 1
    private var appending = false

    override suspend fun fetch(): AttendanceData {
        applyRequestedView()
        val wasAppending = appending
        try {
            return coroutineScope {
                val filters = attendanceFilters(period, date, view, departmentId, query, includeInactive)
                val rowsJob = async { api.page(page, ATTENDANCE_PAGE_SIZE, filters) }
                // Los departamentos del filtro son independientes de la página: se piden a la vez.
                val departmentsJob = if (wasAppending) {
                    null
                } else {
                    async {
                        try {
                            api.departments()
                        } catch (e: ApiException) {
                            emptyList()
                        }
                    }
                }
                val response = rowsJob.await()
                val departments = departmentsJob?.await() ?: _departments.value
                if (!wasAppending) _departments.value = departments
                val previous = if (wasAppending) (_state.value.items as? Slot.Ready<AttendanceData>)?.value?.rows.orEmpty() else emptyList()
                val rows = previous + response.data
                AttendanceData(
                    rows = rows,
                    summary = response.summary,
                    departments = departments,
                    hasMore = rows.size < response.total,
                )
            }
        } finally {
            appending = false
        }
    }

    /** Aplica (una sola vez) la vista pedida desde el inicio y limpia el intento. */
    private fun applyRequestedView() {
        val requested = AttendanceIntent.consume()?.code ?: return
        if (view == requested) return
        view = requested
        page = 1
        appending = false
    }

    fun setPeriod(value: String) {
        if (period == value) return
        period = value
        date = today().toString()
        reloadFirstPage()
    }

    fun setDate(value: String) {
        validateAttendanceDate(value)?.let { message ->
            _state.update { it.copy(error = message) }
            return
        }
        if (date == value) return
        date = value
        reloadFirstPage()
    }

    fun shift(step: Int) {
        date = shiftAttendanceDate(date, period, step)
        reloadFirstPage()
    }

    fun setView(value: String) {
        if (view == value) return
        view = value
        reloadFirstPage()
    }

    fun setDepartment(value: String) {
        if (departmentId == value) return
        departmentId = value
        reloadFirstPage()
    }

    fun setQuery(value: String) {
        val clean = value.trim()
        if (query == clean) return
        query = clean
        reloadFirstPage()
    }

    fun setIncludeInactive(value: Boolean) {
        if (includeInactive == value) return
        includeInactive = value
        reloadFirstPage()
    }

    /** Siguiente página de personas (la tabla web pagina de 25 en 25). */
    fun more() {
        if (_state.value.items !is Slot.Ready || appending) return
        page += 1
        appending = true
        load()
    }

    private fun reloadFirstPage() {
        page = 1
        appending = false
        _state.update { it.copy(items = Slot.Loading, error = null, notice = null) }
        load()
    }

    fun openDay(row: AttendanceRow, day: AttendanceDay) {
        _detail.value = AttendanceDetail(row.employeeName, row.employeeNumber, day)
        viewModelScope.launch {
            try {
                val sessions = api.daySessions(day.date, row.employeeId).data
                _detail.update { current ->
                    if (current?.employeeName != row.employeeName || current.day.date != day.date) current
                    else current.copy(sessions = sessions, loading = false)
                }
            } catch (e: ApiException) {
                _detail.update { current ->
                    if (current?.employeeName != row.employeeName || current.day.date != day.date) current
                    else current.copy(loading = false, error = e.message)
                }
            }
        }
    }

    fun closeDay() {
        _detail.value = null
    }

    fun shareCsv() = exportShare { exported ->
        SharePayload(
            subject = "Asistencias ${periodName(period)}",
            text = attendanceCsv(exported.data, exported.summary.range.timezone, period == "DAY"),
        )
    }

    fun shareSummary() = exportShare { exported ->
        SharePayload(
            subject = "Asistencias ${periodName(period)}",
            text = attendanceSummaryText(exported.summary, period, departmentName(), query),
        )
    }

    /** PDF real del periodo: arma el contenido con los filtros vigentes y lo dibuja nativo. */
    fun sharePdf() {
        if (_share.value.busy) return
        _share.value = AttendanceShareState(seq = _share.value.seq, busy = true)
        viewModelScope.launch {
            try {
                val filters = attendanceFilters(period, date, view, departmentId, query, includeInactive)
                val full = api.page(1, PDF_PEOPLE_LIMIT, filters)
                val truncated = if (full.total > full.data.size) {
                    "Mostrando ${full.data.size} de ${full.total} personas con estos filtros."
                } else {
                    null
                }
                val report = attendancePdfReport(
                    rows = full.data,
                    summary = full.summary,
                    period = period,
                    view = view,
                    client = tenant()?.name ?: "Mi empresa",
                    generatedAt = pdfGeneratedAt(full.summary.range.timezone),
                    truncatedNote = truncated,
                )
                val bytes = withContext(Dispatchers.Default) { renderPdf(pdfLayout(report)) }
                val payload = FileSharePayload(
                    fileName = attendancePdfFileName(period, date),
                    bytes = bytes,
                    mimeType = "application/pdf",
                    subject = "Asistencias ${periodName(period)}",
                )
                _share.update { it.copy(busy = false, file = payload, seq = it.seq + 1) }
            } catch (e: ApiException) {
                _share.update { it.copy(busy = false, error = e.message, seq = it.seq + 1) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _share.update {
                    it.copy(
                        busy = false,
                        error = "No se pudo generar el PDF: ${e.message ?: "intenta de nuevo."}",
                        seq = it.seq + 1,
                    )
                }
            }
        }
    }

    fun clearShare() {
        _share.value = AttendanceShareState(seq = _share.value.seq)
    }

    fun shareFailed(message: String) {
        _share.value = AttendanceShareState(seq = _share.value.seq + 1, error = message)
    }

    private fun exportShare(build: (AttendanceExport) -> SharePayload) {
        if (_share.value.busy) return
        _share.value = AttendanceShareState(seq = _share.value.seq, busy = true)
        viewModelScope.launch {
            try {
                val exported = api.export(period, date, departmentId, query, includeInactive)
                _share.update { it.copy(busy = false, payload = build(exported), seq = it.seq + 1) }
            } catch (e: ApiException) {
                _share.update { it.copy(busy = false, error = e.message, seq = it.seq + 1) }
            }
        }
    }

    private fun departmentName(): String? =
        _departments.value.firstOrNull { it.id == departmentId }?.name
}

/** Tope del API para una página de la tabla (el PDF lleva a todas las personas del filtro). */
private const val PDF_PEOPLE_LIMIT = 200
