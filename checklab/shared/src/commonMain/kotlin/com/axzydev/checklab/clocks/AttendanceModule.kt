package com.axzydev.checklab.clocks

import com.axzydev.checklab.auth.SessionRepository
import com.axzydev.checklab.auth.SessionState
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Módulo Koin de Asistencias, conectado por el Lead en `appModules` (`di/Modules.kt`). */
val attendanceAdminModule = module {
    single { AttendanceApi(get()) }
    viewModel { AttendanceViewModel(get(), get<SessionRepository>()::today, get<SessionRepository>()::tenantInfo) }
}

/** Empresa de la sesión (nombre y zona) para el encabezado del PDF. */
internal fun SessionRepository.tenantInfo(): com.axzydev.checklab.auth.TenantInfo? =
    (state.value as? SessionState.SignedIn)?.me?.tenant
