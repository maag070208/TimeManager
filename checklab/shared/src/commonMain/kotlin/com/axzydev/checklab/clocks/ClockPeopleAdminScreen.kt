package com.axzydev.checklab.clocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.CardSkeleton
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.Field
import com.axzydev.checklab.design.InfoRow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PillTabs
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
import org.koin.compose.viewmodel.koinViewModel

private val CLOCK_GENDERS = listOf("unknown" to "Sin especificar", "male" to "Hombre", "female" to "Mujer")

/**
 * Personas dadas de alta en el reloj físico y sus tarjetas. Cada acción escribe
 * en el equipo, así que solo se muestran con `time_clock.write`.
 */
@Composable
internal fun ColumnScope.ClockPeopleTab(canWrite: Boolean, vm: ClockPeopleViewModel = koinViewModel()) {
    val state by vm.state.collectAsState()
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renameTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var cardTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var removeTarget by rememberSaveable { mutableStateOf<String?>(null) }

    ClockMessages(state.error, state.notice)

    if (state.loading && state.people == null && state.devices.isEmpty()) {
        CardSkeleton(Modifier.fillMaxWidth())
        CardSkeleton(Modifier.fillMaxWidth())
        return
    }
    if (state.devices.isEmpty()) {
        ClockEmptyCard("No hay relojes dados de alta. Da de alta uno en la pestaña Relojes.")
        return
    }

    val index = state.devices.indexOfFirst { it.clockSerial == state.serial }.coerceAtLeast(0)
    PillTabs(
        tabs = state.devices.map { it.name.ifBlank { it.clockSerial } },
        selected = index,
        onSelect = { vm.select(state.devices[it].clockSerial) },
    )

    val people = state.people
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Personas en el reloj")
        Text(if (people == null) "—" else peopleCountText(people), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "Estas altas viven en el equipo; el vínculo con las personas del sistema se administra en Diferencias.",
            color = Brand.Muted,
            fontSize = 11.5.sp,
        )
        if (canWrite) {
            if (showCreate) {
                ClockPersonForm(
                    busy = state.busy,
                    onCreate = { input -> vm.create(input) { showCreate = false } },
                    onCancel = { showCreate = false },
                )
            } else {
                PrimaryButton("Dar de alta una persona", { showCreate = true }, busy = state.busy)
            }
        }
    }

    if (people == null) {
        CardSkeleton(Modifier.fillMaxWidth())
    } else if (people.people.isEmpty()) {
        ClockEmptyCard("El reloj no tiene personas dadas de alta.")
    } else {
        people.people.sortedBy { it.name }.forEach { person ->
            BentoCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(person.name, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Text("#${person.employeeNumber}", color = Brand.Muted, fontSize = 11.5.sp)
                    }
                    if (person.userId != null) ClockTonePill("Vinculado", AttendanceTone.Good) else ClockTonePill("Sin vincular", AttendanceTone.Warn)
                }
                if (person.cards.isEmpty()) {
                    Text("Sin tarjetas registradas.", color = Brand.Muted, fontSize = 12.sp)
                } else {
                    Text("Tarjetas: ${person.cards.joinToString(", ")}", color = Brand.Ink, fontSize = 12.5.sp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (canWrite) person.cards.forEach { card -> LinkButton("Quitar $card", { vm.removeCard(card) }) }
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canWrite) {
                        LinkButton("Renombrar", { renameTarget = person.employeeNumber })
                        LinkButton("Agregar tarjeta", { cardTarget = person.employeeNumber })
                        LinkButton("Dar de baja", { removeTarget = person.employeeNumber })
                    } else {
                        Text("Solo lectura (requiere time_clock.write).", color = Brand.Muted, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }

    state.unified?.let { unified ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("En todos los relojes")
            Text("${unified.people.size} personas vistas en ${unified.clocks.size} reloj(es).", color = Brand.Muted, fontSize = 12.sp)
            unified.clocks.filter { it.error != null }.forEach { failed ->
                Text("${failed.name}: ${failed.error}", color = Brand.Rose, fontSize = 12.sp)
            }
            unified.people.take(30).forEach { person ->
                ListRow(person.name, "#${person.employeeNumber} · ${person.presentIn.joinToString(", ")}")
            }
            if (unified.people.size > 30) Text("Mostrando 30 de ${unified.people.size}.", color = Brand.Muted, fontSize = 11.5.sp)
        }
    }

    renameTarget?.let { number ->
        val person = state.people?.people?.firstOrNull { it.employeeNumber == number }
        var name by rememberSaveable(number) { mutableStateOf(person?.name.orEmpty()) }
        var renameError by rememberSaveable(number) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Renombrar en el reloj") },
            text = {
                Column {
                    Text("Número #$number", color = Brand.Muted, fontSize = 12.sp)
                    Field(name, { name = it }, "Nombre")
                    renameError?.let { Notice(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val problem = validatePersonName(name)
                    if (problem != null) renameError = problem else vm.rename(number, name.trim()) { renameTarget = null }
                }) { Text("Guardar", color = Brand.MintInk, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }

    cardTarget?.let { number ->
        var card by rememberSaveable(number) { mutableStateOf("") }
        var cardError by rememberSaveable(number) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { cardTarget = null },
            title = { Text("Agregar tarjeta") },
            text = {
                Column {
                    Text("Persona #$number. La tarjeta se registra en el reloj.", color = Brand.Muted, fontSize = 12.sp)
                    Field(card, { card = it }, "Número de tarjeta")
                    cardError?.let { Notice(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val problem = validateCardNumber(card)
                    if (problem != null) cardError = problem else vm.addCard(number, card.trim()) { cardTarget = null }
                }) { Text("Registrar", color = Brand.MintInk, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { cardTarget = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }

    removeTarget?.let { number ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Dar de baja del reloj") },
            text = { Text("Se quitará la persona #$number del equipo. Sus checadas ya guardadas se conservan. ¿Continuar?") },
            confirmButton = {
                TextButton(onClick = { vm.remove(number) { removeTarget = null } }) {
                    Text("Dar de baja", color = Brand.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancelar", color = Brand.Muted) } },
        )
    }
}

@Composable
private fun ClockPersonForm(busy: Boolean, onCreate: (ClockPersonInput) -> Unit, onCancel: () -> Unit) {
    var number by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var gender by rememberSaveable { mutableStateOf("unknown") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    BentoCard(Modifier.fillMaxWidth(), tint = Brand.Paper) {
        Eyebrow("Alta en el reloj")
        Field(number, { number = it }, "Número de empleado en el reloj")
        Field(name, { name = it }, "Nombre completo")
        Text("Género", color = Brand.Muted, fontSize = 12.sp)
        PillTabs(
            tabs = CLOCK_GENDERS.map { it.second },
            selected = CLOCK_GENDERS.indexOfFirst { it.first == gender },
            onSelect = { gender = CLOCK_GENDERS[it].first },
        )
        error?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancelar", onCancel, Modifier.weight(1f))
            PrimaryButton("Dar de alta", {
                val problem = validateEmployeeNumber(number) ?: validatePersonName(name)
                if (problem != null) {
                    error = problem
                } else {
                    error = null
                    onCreate(ClockPersonInput(number.trim(), name.trim(), gender))
                }
            }, Modifier.weight(1f), busy = busy)
        }
    }
}
