package com.axzydev.checklab.people

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.axzydev.checklab.design.BentoCard
import com.axzydev.checklab.design.Brand
import com.axzydev.checklab.design.Eyebrow
import com.axzydev.checklab.design.LinkButton
import com.axzydev.checklab.design.ListRow
import com.axzydev.checklab.design.Notice
import com.axzydev.checklab.design.PrimaryButton
import com.axzydev.checklab.design.Radius
import com.axzydev.checklab.design.SecondaryButton
import com.axzydev.checklab.design.Skeleton
import com.axzydev.checklab.navigation.Avatar
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.koin.compose.koinInject

/** Selector de una opción: abre el listado en un diálogo, como los catálogos de la web. */
@Composable
fun ChoiceField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Elegir",
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == value }?.second
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.Control))
            .border(1.dp, Brand.LineStrong, RoundedCornerShape(Radius.Control))
            .then(if (enabled) Modifier.clickable(role = Role.Button) { open = true } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, color = Brand.Muted, fontSize = 12.sp)
        Text(
            shown ?: placeholder,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = if (shown == null) Brand.Muted else Brand.Ink,
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cerrar", color = Brand.MintInk, fontWeight = FontWeight.Bold) } },
            title = { Text(label, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    options.forEach { (key, name) ->
                        ListRow(
                            title = name,
                            status = if (key == value) "Elegido" else null,
                            statusColor = Brand.MintInk,
                            statusTint = Brand.MintSoft,
                            onClick = { onSelect(key); open = false },
                        )
                    }
                }
            },
        )
    }
}

/** Texto largo (motivo de baja, condiciones médicas, notas). */
@Composable
fun LongField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = enabled,
        minLines = 3,
        maxLines = 6,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.Control),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Brand.MintInk,
            focusedLabelColor = Brand.MintInk,
            unfocusedBorderColor = Brand.LineStrong,
            unfocusedContainerColor = Brand.Surface,
            focusedContainerColor = Brand.Surface,
        ),
    )
}

/** Avatar con la foto del expediente; si no hay foto (o no carga) dibuja el Blobatar. */
@OptIn(ExperimentalResourceApi::class)
@Composable
fun PersonAvatar(name: String, photoUrl: String?, size: Int) {
    val api = koinInject<PeopleApi>()
    var bitmap by remember(photoUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(photoUrl) {
        bitmap = null
        if (!photoUrl.isNullOrBlank()) {
            bitmap = runCatching { api.photo(photoUrl).decodeToImageBitmap() }.getOrNull()
        }
    }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brand.Paper),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Avatar(name, size)
        }
    }
}

/** Título de bloque con su acción a la derecha. */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Eyebrow(title) }
        if (action != null) LinkButton(action, onAction)
    }
}

/** Aviso de función pendiente por falta de selector de archivos nativo. */
@Composable
fun PendingNotice(text: String) {
    Notice(text, error = false)
}

/** Diálogo de confirmación simple (baja, borrado, avisos). */
@Composable
fun ConfirmDialog(
    open: Boolean,
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    danger: Boolean = false,
    busy: Boolean = false,
) {
    if (!open) return
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) {
                Text(confirm, color = if (danger) Brand.Rose else Brand.MintInk, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = Brand.Muted) },
    )
}

/** Diálogo de baja con motivo: mínimo 3 caracteres, como el de la web. */
@Composable
fun DeactivateDialog(open: Boolean, name: String, busy: Boolean, onConfirm: (String) -> Unit, onClose: () -> Unit) {
    if (!open) return
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason.trim()) }, enabled = !busy && reason.trim().length >= 3) {
                Text("Registrar baja", color = Brand.Rose, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar", color = Brand.Muted) } },
        title = { Text("Dar de baja a $name", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "La persona deja de poder entrar y sale de los relojes. Su historial se conserva.",
                    color = Brand.Muted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.size(10.dp))
                LongField("Motivo de la baja", reason, { reason = it }, enabled = !busy)
                if (reason.isNotEmpty() && reason.trim().length < 3) {
                    Text("Mínimo 3 caracteres.", color = Brand.Rose, fontSize = 12.sp)
                }
            }
        },
    )
}

/** Fila de dato para el expediente: etiqueta arriba y valor (o "—"). */
@Composable
fun DetailBit(label: String, value: String?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Text(label, color = Brand.Muted, fontSize = 11.sp)
        Text(value?.takeIf { it.isNotBlank() } ?: "—", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = Brand.Ink)
    }
}

/** Esqueleto de bloque con varias líneas. */
@Composable
fun LinesSkeleton(lines: Int = 3) {
    BentoCard(Modifier.fillMaxWidth()) {
        Skeleton(Modifier.fillMaxWidth(0.4f), 12)
        repeat(lines) { Skeleton(Modifier.fillMaxWidth(if (it == lines - 1) 0.6f else 1f), 18) }
    }
}

/** Bloque de error de carga con botón para reintentar. */
@Composable
fun ColumnScope.LoadError(message: String, onRetry: (() -> Unit)? = null) {
    Notice(message)
    if (onRetry != null) SecondaryButton("Reintentar", onRetry)
}

/** Enlace externo (mapa de un marcaje, documento, foto). */
@Composable
fun ExternalLinkRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        color = Brand.MintInk,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        textAlign = TextAlign.Start,
    )
}

/** Bloque de acciones al pie de una ficha. */
@Composable
fun ActionRow(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

/** Botón de texto compacto para acciones secundarias dentro de una fila. */
@Composable
fun SmallLink(text: String, color: androidx.compose.ui.graphics.Color = Brand.MintInk, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 12.5.sp,
    )
}

/** Espacio entre bloques que no usan `BentoCard`. */
@Composable
fun Gap(height: Int = 8) {
    Spacer(Modifier.width(0.dp).size(height.dp))
}

@Composable
fun PrimaryLinkAction(text: String, onClick: () -> Unit) {
    PrimaryButton(text, onClick)
}
