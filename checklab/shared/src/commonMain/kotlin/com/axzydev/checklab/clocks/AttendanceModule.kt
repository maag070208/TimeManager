package com.axzydev.checklab.clocks

import com.axzydev.checklab.auth.SessionRepository
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Módulo Koin de Asistencias. El Lead lo conecta en `appModules`
 * (`di/Modules.kt`) y quita las dos definiciones sueltas de `AttendanceApi` y
 * `AttendanceViewModel` que ya viven ahí.
 */
val attendanceAdminModule = module {
    single { AttendanceApi(get()) }
    viewModel { AttendanceViewModel(get(), get<SessionRepository>()::today) }
}
