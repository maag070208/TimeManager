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
import com.axzydev.checklab.core.files.MAX_UPLOAD_BYTES
import com.axzydev.checklab.core.files.PickedFile
import com.axzydev.checklab.core.files.XLSX_MIME_TYPES
import com.axzydev.checklab.core.files.humanFileSize
import com.axzydev.checklab.core.files.rememberFilePicker
import com.axzydev.checklab.core.network.ApiException
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.Pill
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.SecondaryButton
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
 * Carga masiva: sube el `.xlsx` real a `POST /users/import` (mismo endpoint y
 * formato de tres columnas que la web). El pegado de filas queda como
 * alternativa y crea una persona por fila con `POST /users`.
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

    /** Sube el archivo .xlsx y deja el resultado con creados/omitidos como la web. */
    fun importFile(file: PickedFile, onImported: () -> Unit = {}) {
        if (_state.value.busy) return
        val problem = importFileProblem(file)
        if (problem != null) {
            _state.update { it.copy(error = problem) }
            return
        }
        _state.update { it.copy(busy = true, error = null, result = null) }
        viewModelScope.launch {
            try {
                val result = api.importUsers(file)
                _state.update { it.copy(busy = false, result = result) }
                onImported()
            } catch (e: ApiException) {
                _state.update { it.copy(busy = false, error = e.message) }
            }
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
    var picked by remember { mutableStateOf<PickedFile?>(null) }
    var pickProblem by remember { mutableStateOf<String?>(null) }
    val openPicker = rememberFilePicker(XLSX_MIME_TYPES) { file ->
        picked = file
        pickProblem = importFileProblem(file)
    }

    LinkButton("‹ Volver al personal", onBack)
    state.error?.let { Notice(it) }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Carga masiva de personal")
        Text(
            "Sube la plantilla .xlsx de la web: tres columnas — Nombre del empleado, Nombre de usuario, " +
                "Contraseña (mínimo 12 caracteres). También puedes pegar las filas como texto, más abajo.",
            color = Brand.Muted,
            fontSize = 13.sp,
        )
        Text("Ejemplo:\nAna López, ana.lopez, Clave-Segura-2026\nLuis Pérez, luis.perez, Otra-Clave-2026", fontSize = 12.sp, color = Brand.Ink)
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Archivo de Excel")
        Text("Formato .xlsx, máximo ${humanFileSize(MAX_UPLOAD_BYTES.toLong())}.", color = Brand.Muted, fontSize = 12.sp)
        picked?.let { file ->
            Text("Elegido: ${file.name} · ${humanFileSize(file.sizeBytes)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        pickProblem?.let { Notice(it) }
        SecondaryButton("Elegir archivo .xlsx", openPicker)
        PrimaryButton(
            if (state.busy) "Importando…" else "Importar archivo",
            { picked?.let { vm.importFile(it) { picked = null } } },
            enabled = picked != null && pickProblem == null,
            busy = state.busy,
        )
    }
    BentoCard(Modifier.fillMaxWidth()) {
        Eyebrow("Alternativa: pegar filas")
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
