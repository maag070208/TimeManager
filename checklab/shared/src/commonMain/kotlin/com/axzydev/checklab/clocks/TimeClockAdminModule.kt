package com.axzydev.checklab.clocks

import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Módulo Koin de Relojes y checadas administrativas (bloque E). El Lead lo
 * conecta en `appModules` (`di/Modules.kt`); no registra nada que ya exista.
 */
val relojesAdminModule = module {
    single { TimeClockAdminApi(get()) }
    viewModel { ClocksAdminViewModel(get(), get<SessionRepository>()::tenantTimezone) }
    viewModel { ClockPeopleViewModel(get(), get<SessionRepository>()::tenantTimezone) }
    viewModel { ClockEmployeesViewModel(get(), get<SessionRepository>()::tenantTimezone) }
    viewModel { ClockRosterViewModel(get(), get<SessionRepository>()::tenantTimezone) }
    viewModel { ClockInspectViewModel(get(), get<SessionRepository>()::tenantTimezone) }
    viewModel { ClockFingerprintViewModel(get()) }
}

/** Zona del cliente de la sesión para pintar fechas (la misma que usan los reportes). */
internal fun SessionRepository.tenantTimezone(): String =
    (state.value as? SessionState.SignedIn)?.me?.tenant?.timezone ?: "America/Mexico_City"
