package com.axzydev.checklab.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PrimaryButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class ImportState(
    val busy: Boolean = false,
    val error: String? = null,
    val result: ImportResult? = null,
)

/**
 * Carga masiva con el mismo formato de tres columnas de la plantilla web
 * (`Nombre del empleado, Nombre de usuario, Contraseña`). La app no puede leer
 * `.xlsx` sin selector de archivos nativo, así que el archivo se pega como
 * texto y cada fila se crea con `POST /users`.
 */
class ImportViewModel(private val api: PeopleApi) : ViewModel() {
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state.asStateFlow()

    fun import(text: String) {
        if (_state.value.busy) return
        val lines = parseImportText(text)
        if (lines.isEmpty()) {
            _state.update { it.copy(error = "Pega al menos una fila con nombre, usuario y contraseña.") }
            return
        }
        _state.update { it.copy(busy = true, error = null, result = null) }
        viewModelScope.launch {
            var created = 0
            val skipped = mutableListOf<SkippedRow>()
            for (line in lines) {
                val problem = importLineProblem(line)
                if (problem != null) {
                    skipped += SkippedRow(line.row, line.username, problem)
                    continue
                }
                try {
                    api.create(
                        CreatePerson(
                            username = line.username.lowercase(),
                            password = line.password,
                            name = line.name,
                        ),
                    )
                    created += 1
                } catch (e: ApiException) {
                    skipped += SkippedRow(line.row, line.username, importErrorMessage(e))
                }
            }
            _state.update { it.copy(busy = false, result = ImportResult(created = created, skipped = skipped)) }
        }
    }

    fun dismiss() = _state.update { it.copy(error = null) }
}

@Composable
fun ColumnScope.ImportPeopleContent(
    onBack: () -> Unit,
    onDone: (Int) -> Unit,
    vm: ImportViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsState()
    var text by remember { mutableStateOf("") }

    LinkButton("‹ Volver al personal", onBack)
    state.error?.let { Notice(it) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Carga masiva de personal")
        Text(
            "Mismo formato que la plantilla de la web: una fila por persona con tres columnas " +
                "— Nombre del empleado, Nombre de usuario, Contraseña (mínimo 12 caracteres). " +
                "La primera fila puede ser el encabezado.",
            color = Brand.Muted,
            fontSize = 13.sp,
        )
        Text("Ejemplo:\nAna López, ana.lopez, Clave-Segura-2026\nLuis Pérez, luis.perez, Otra-Clave-2026", fontSize = 12.sp, color = Brand.Ink)
        PendingNotice(
            "La web sube el archivo .xlsx; en la app se pega el contenido como texto y cada fila se crea con " +
                "POST /users. El selector de archivos nativo (para leer el .xlsx directamente) queda pendiente.",
        )
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Filas a importar")
        LongField("Pega aquí las filas", text, { text = it })
        PrimaryButton(
            if (state.busy) "Importando…" else "Importar personas",
            { vm.import(text) },
            enabled = text.isNotBlank(),
            busy = state.busy,
        )
    }
    state.result?.let { result ->
        BentoCard(Modifier.fillMaxWidth()) {
            Eyebrow("Resultado")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Creadas: ${result.created}", Brand.MintInk, Brand.MintSoft)
                if (result.skipped.isNotEmpty()) Pill("Omitidas: ${result.skipped.size}", Brand.AmberInk, Brand.AmberSoft)
            }
            if (result.skipped.isEmpty()) {
                Text("Todas las filas se crearon.", color = Brand.Muted, fontSize = 13.sp)
            } else {
                result.skipped.forEach { row ->
                    Text("Fila ${row.row} · ${row.username}: ${row.reason}", color = Brand.Muted, fontSize = 12.sp)
                }
            }
            Text(
                if (result.created == 0) "No se creó ninguna persona." else "Listo: ${result.created} persona(s) creadas.",
                fontWeight = FontWeight.SemiBold,
            )
            PrimaryButton("Volver al personal", { onDone(result.created) })
        }
    }
}
