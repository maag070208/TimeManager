package com.axzydev.checklab.platform

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Consola de plataforma de la app interna (CheckLab Admin): clientes, planes y
 * "operar cliente". Depende del cliente HTTP de la sesión y de `TenantContext`
 * (registrados en `di/Modules.kt`); aquí no se registra ninguno de los dos.
 */
val platformModule = module {
    single { TenantsApi(get()) }
    single { PlansApi(get()) }
    viewModel { PlatformHomeViewModel(get(), get()) }
    viewModel { ClientsViewModel(get(), get()) }
    viewModel { PlansViewModel(get()) }
    viewModel { OperateClientViewModel(get(), get()) }
}
