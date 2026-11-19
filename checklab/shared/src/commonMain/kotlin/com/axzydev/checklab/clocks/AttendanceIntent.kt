package com.axzydev.checklab.clocks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** Vistas rápidas de Asistencias (`PeopleAttendanceView` del API). */
enum class AttendanceView(val code: String) {
    All("ALL"),
    OnTime("ON_TIME"),
    Late("LATE"),
    Absent("ABSENT"),
    Incidents("INCIDENTS"),
    OnSite("ON_SITE"),
    WithoutRecords("WITHOUT_RECORDS"),
}

/**
 * Intento de abrir Asistencias ya filtrada desde otro punto de la app (los
 * recuadros del inicio). El inicio lo fija justo antes de navegar; el
 * ViewModel lo consume una sola vez al cargar y lo limpia, para que el filtro
 * no se vuelva a aplicar al recargar ni al cambiar de pestaña.
 */
object AttendanceIntent {
    private val _view = MutableStateFlow<AttendanceView?>(null)
    val view: StateFlow<AttendanceView?> = _view.asStateFlow()

    fun open(view: AttendanceView) {
        _view.value = view
    }

    fun peek(): AttendanceView? = _view.value

    /** Devuelve la vista pedida y la limpia (una sola aplicación). */
    fun consume(): AttendanceView? = _view.getAndUpdate { null }

    fun clear() {
        _view.value = null
    }
}
