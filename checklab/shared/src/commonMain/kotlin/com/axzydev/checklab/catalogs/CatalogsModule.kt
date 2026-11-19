package com.axzydev.checklab.catalogs

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Catálogos del cliente. `CatalogsApi` es propio; puestos de nómina usan el
 * `PayrollApi` ya registrado en `di/Modules.kt`.
 */
val catalogsModule = module {
    single { CatalogsApi(get()) }
    viewModel { CatalogsViewModel(get(), get()) }
}
