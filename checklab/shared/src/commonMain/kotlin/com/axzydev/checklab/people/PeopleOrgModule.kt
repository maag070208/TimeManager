package com.axzydev.checklab.people

import org.koin.dsl.module

/**
 * APIs de organización y actas. Los view models de estas dos secciones ya
 * están registrados en `di/Modules.kt`; ahora resuelven estas APIs en vez de
 * `PeopleApi`, así que basta con sumar este módulo.
 */
val peopleOrgModule = module {
    single { DepartmentsApi(get()) }
    single { ActasApi(get()) }
}
