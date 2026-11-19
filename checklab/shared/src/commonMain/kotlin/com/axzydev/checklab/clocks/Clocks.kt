package com.axzydev.checklab.clocks

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.axzydev.checklab.auth.Me
import com.axzydev.checklab.design.PillTabs

private val CLOCK_TABS = listOf("Relojes", "Personas", "Diferencias", "Padrón", "Inspección")

/** Pestaña extra de biometría: el API la permite con `time_clocks.manage` o `time_clock.write`. */
private const val FINGERPRINT_TAB = "Huellas"

/**
 * Relojes y checadas administrativas del cliente, con la misma sub-navegación
 * que la web (`pages/access/TimeClock*`): dashboard y equipos, personas del
 * reloj, vinculación número↔persona, padrón de bajas e inspección de solo
 * lectura. Cada pestaña esconde sus acciones según los permisos de la sesión.
 */
@Composable
fun ColumnScope.ClocksContent(me: Me) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val canManage = me.can("time_clocks.manage")
    val canSync = me.can("time_clock.sync")
    val canWrite = me.can("time_clock.write")
    val canLink = me.can("time_clock.link")
    val canRemove = me.can("users.edit") || me.can("hr.records")
    val tabs = if (canManage || canWrite) CLOCK_TABS + FINGERPRINT_TAB else CLOCK_TABS
    PillTabs(tabs, tab.coerceIn(0, tabs.lastIndex), { tab = it })
    when (tab) {
        0 -> ClocksDashboardTab(canManage = canManage, canSync = canSync)
        1 -> ClockPeopleTab(canWrite = canWrite)
        2 -> ClockEmployeesTab(canLink = canLink)
        3 -> ClockRosterTab(canRemove = canRemove, canLink = canLink, canSync = canSync)
        4 -> ClockInspectTab()
        else -> ClockFingerprintTab(canWrite = canWrite)
    }
}
