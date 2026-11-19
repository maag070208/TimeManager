package com.axzydev.checklab.people

import com.axzydev.checklab.core.files.MAX_DOCUMENT_BYTES
import com.axzydev.checklab.core.files.MAX_UPLOAD_BYTES
import com.axzydev.checklab.core.files.PickedFile
import com.axzydev.checklab.core.files.fileExtension
import com.axzydev.checklab.core.files.humanFileSize

/** Extensiones del formato de importación (la plantilla de la web es .xlsx). */
val IMPORT_FILE_EXTENSIONS = listOf("xlsx")

/** Foto del expediente: imágenes que el API acepta como `image/...`. */
val PHOTO_FILE_EXTENSIONS = listOf("jpg", "jpeg", "png", "webp", "heic")

/** Documentos del expediente: PDF o imagen (lo mismo que ofrece la web). */
val DOCUMENT_FILE_EXTENSIONS = listOf("pdf", "jpg", "jpeg", "png", "webp")

fun importFileProblem(file: PickedFile?): String? = uploadProblem(
    file = file,
    extensions = IMPORT_FILE_EXTENSIONS,
    maxBytes = MAX_UPLOAD_BYTES,
    expected = "un archivo de Excel (.xlsx)",
)

fun photoUploadProblem(file: PickedFile?): String? = uploadProblem(
    file = file,
    extensions = PHOTO_FILE_EXTENSIONS,
    maxBytes = MAX_UPLOAD_BYTES,
    expected = "una imagen (JPG, PNG, WEBP o HEIC)",
)

fun documentUploadProblem(file: PickedFile?): String? = uploadProblem(
    file = file,
    extensions = DOCUMENT_FILE_EXTENSIONS,
    maxBytes = MAX_DOCUMENT_BYTES,
    expected = "un PDF o una imagen (JPG, PNG o WEBP)",
)

private fun uploadProblem(file: PickedFile?, extensions: List<String>, maxBytes: Long, expected: String): String? = when {
    file == null -> "No se pudo leer el archivo. Intenta elegirlo otra vez."
    file.bytes.isEmpty() && file.sizeBytes <= 0 -> "El archivo está vacío."
    fileExtension(file.name) !in extensions -> "Elige $expected."
    maxOf(file.sizeBytes, file.bytes.size.toLong()) > maxBytes ->
        "El archivo pesa ${humanFileSize(maxOf(file.sizeBytes, file.bytes.size.toLong()))} y el máximo es ${humanFileSize(maxBytes)}."
    else -> null
}
