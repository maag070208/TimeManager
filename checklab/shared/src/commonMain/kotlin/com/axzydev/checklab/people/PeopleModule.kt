package com.axzydev.checklab.people

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin del bloque de personal: solo los view models nuevos. `PeopleApi`, la
 * lista (`PeopleViewModel`), la ficha (`EmployeeViewModel`) y el tablero
 * (`RecordsViewModel`) siguen registrados en `di/Modules.kt`.
 */
val peopleAdminModule = module {
    viewModel { PersonFormViewModel(get()) }
    viewModel { HistoryViewModel(get()) }
    viewModel { ImportViewModel(get()) }
}
