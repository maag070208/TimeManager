package com.axzydev.checklab.people

import com.axzydev.checklab.core.files.MAX_DOCUMENT_BYTES
import com.axzydev.checklab.core.files.MAX_UPLOAD_BYTES
import com.axzydev.checklab.core.files.PickedFile
import com.axzydev.checklab.core.files.fileExtension
import com.axzydev.checklab.core.files.humanFileSize
import com.axzydev.checklab.core.files.mimeForFile
import com.axzydev.checklab.testing.MockApi
import com.axzydev.checklab.testing.fail
import com.axzydev.checklab.testing.ok
import com.axzydev.checklab.testing.route
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private fun file(
    name: String,
    mime: String,
    bytes: ByteArray = "contenido".encodeToByteArray(),
    sizeBytes: Long = bytes.size.toLong(),
) = PickedFile(name, mime, bytes, sizeBytes)

/**
 * Subidas de la app: validaciones puras (tipo/tamaño) y el multipart real que
 * viaja a `users/import`, `hr/:id/photo` y `hr/:id/documents`.
 */
class UploadsTest {
    // ── Validaciones ─────────────────────────────────────────────────────

    @Test
    fun elArchivoDeImportacionDebeSerXlsxYNoPesarMasDe10Mb() {
        assertNull(importFileProblem(file("plantilla.xlsx", XLSX_MIME)))
        assertNull(importFileProblem(file("PLANTILLA.XLSX", XLSX_MIME)))
        assertNotNull(importFileProblem(null))
        assertNotNull(importFileProblem(file("personas.csv", "text/csv")))
        assertNotNull(importFileProblem(file("plantilla.pdf", "application/pdf")))
        assertNotNull(importFileProblem(file("vacio.xlsx", XLSX_MIME, bytes = ByteArray(0), sizeBytes = 0)))
        val grande = file("enorme.xlsx", XLSX_MIME, bytes = ByteArray(0), sizeBytes = MAX_UPLOAD_BYTES + 1)
        val error = assertNotNull(importFileProblem(grande))
        assertTrue(error.contains("10 MB"), error)
    }

    @Test
    fun laFotoAceptaImagenesDentroDelLimite() {
        assertNull(photoUploadProblem(file("foto.jpg", "image/jpeg")))
        assertNull(photoUploadProblem(file("foto.png", "image/png")))
        assertNull(photoUploadProblem(file("foto.HEIC", "image/heic")))
        assertNotNull(photoUploadProblem(file("curriculum.pdf", "application/pdf")))
        assertNotNull(photoUploadProblem(file("foto.jpg", "image/jpeg", sizeBytes = MAX_UPLOAD_BYTES + 5)))
    }

    @Test
    fun elDocumentoAceptaPdfOImagenHasta15Mb() {
        assertNull(documentUploadProblem(file("ine.pdf", "application/pdf")))
        assertNull(documentUploadProblem(file("ine.jpg", "image/jpeg")))
        assertNotNull(documentUploadProblem(file("datos.xlsx", XLSX_MIME)))
        assertNotNull(documentUploadProblem(file("ine.pdf", "application/pdf", sizeBytes = MAX_DOCUMENT_BYTES + 1)))
        // Justo en el tope sí pasa (el API acepta 15 MB).
        assertNull(documentUploadProblem(file("ine.pdf", "application/pdf", sizeBytes = MAX_DOCUMENT_BYTES)))
    }

    @Test
    fun laExtensionYElMimeSeNormalizan() {
        assertEquals("xlsx", fileExtension("Plantilla.XLSX"))
        assertEquals("", fileExtension("archivo"))
        assertEquals(XLSX_MIME, mimeForFile("plantilla.xlsx"))
        assertEquals("application/pdf", mimeForFile("ine.PDF"))
        assertEquals("image/jpeg", mimeForFile("foto.jpeg"))
        assertEquals("application/octet-stream", mimeForFile("raro.bin"))
        assertEquals("2 MB", humanFileSize(2L * 1024L * 1024L))
        assertEquals("850 KB", humanFileSize(850L * 1024L))
        assertEquals("12 B", humanFileSize(12))
    }

    // ── Multipart ────────────────────────────────────────────────────────

    private class Captured {
        var body = ""
        var contentType = ""
        var route = ""
        var method: HttpMethod? = null
    }

    private fun containsField(body: String, name: String): Boolean =
        body.contains("name=$name") || body.contains("name=\"$name\"")

    @Test
    fun elArchivoXlsxVaEnMultipartAlEndpointDeImportacion() = runTest {
        val captured = Captured()
        val api = MockApi { request ->
            captured.body = request.body.toByteArray().decodeToString()
            captured.contentType = request.body.contentType?.toString().orEmpty()
            captured.route = request.route
            captured.method = request.method
            ok("""{"created":2,"skipped":[{"row":3,"username":"repetido","reason":"El usuario ya existe"}]}""")
        }
        val result = PeopleApi(api.client).importUsers(file("plantilla.xlsx", XLSX_MIME, "PK-datos".encodeToByteArray()))
        assertEquals("users/import", captured.route)
        assertEquals(HttpMethod.Post, captured.method)
        assertTrue(captured.contentType.startsWith("multipart/form-data"), captured.contentType)
        assertTrue(containsField(captured.body, "file"), captured.body.take(400))
        assertTrue(captured.body.contains("plantilla.xlsx"), captured.body.take(400))
        assertTrue(captured.body.contains(XLSX_MIME), captured.body.take(400))
        assertTrue(captured.body.contains("PK-datos"), captured.body.take(400))
        assertEquals(2, result.created)
        assertEquals("repetido", result.skipped.single().username)
        assertEquals(3, result.skipped.single().row)
    }

    @Test
    fun laFotoVaEnMultipartAlEndpointDeLaFicha() = runTest {
        val captured = Captured()
        val api = MockApi { request ->
            captured.body = request.body.toByteArray().decodeToString()
            captured.contentType = request.body.contentType?.toString().orEmpty()
            captured.route = request.route
            captured.method = request.method
            ok("""{"photoUrl":"/hr/u1/photo/raw?token=nuevo"}""")
        }
        val response = PeopleApi(api.client).uploadPhoto("u1", file("foto.jpg", "image/jpeg", "JPEG".encodeToByteArray()))
        assertEquals("hr/u1/photo", captured.route)
        assertEquals(HttpMethod.Post, captured.method)
        assertTrue(captured.contentType.startsWith("multipart/form-data"), captured.contentType)
        assertTrue(containsField(captured.body, "file"), captured.body.take(400))
        assertTrue(captured.body.contains("foto.jpg"), captured.body.take(400))
        assertTrue(captured.body.contains("image/jpeg"), captured.body.take(400))
        assertEquals("/hr/u1/photo/raw?token=nuevo", response.photoUrl)
    }

    @Test
    fun elDocumentoMandaSuTipoYElArchivoEnElMismoMultipart() = runTest {
        val captured = Captured()
        val api = MockApi { request ->
            captured.body = request.body.toByteArray().decodeToString()
            captured.contentType = request.body.contentType?.toString().orEmpty()
            captured.route = request.route
            captured.method = request.method
            ok(
                """{"id":"doc9","documentTypeId":"t1","documentType":{"id":"t1","name":"INE"},
                "originalName":"ine.pdf","mimeType":"application/pdf","sizeBytes":3,
                "url":"https://s3.test/ine.pdf","uploadedById":"admin","createdAt":"2026-11-19T10:00:00.000Z"}""",
            )
        }
        val document = PeopleApi(api.client).uploadDocument("u1", "t1", file("ine.pdf", "application/pdf", "PDF".encodeToByteArray()))
        assertEquals("hr/u1/documents", captured.route)
        assertEquals(HttpMethod.Post, captured.method)
        assertTrue(captured.contentType.startsWith("multipart/form-data"), captured.contentType)
        assertTrue(containsField(captured.body, "documentTypeId"), captured.body.take(500))
        assertTrue(captured.body.contains("t1"), captured.body.take(500))
        assertTrue(containsField(captured.body, "file"), captured.body.take(500))
        assertTrue(captured.body.contains("ine.pdf"), captured.body.take(500))
        assertEquals("doc9", document.id)
        assertEquals("INE", document.documentType?.name)
    }

    @Test
    fun elErrorDelImportLlegaComoMensajeMostrable() = runTest {
        val api = MockApi { fail(400, "EXCEL_FILE_REQUIRED", "Adjunta el archivo de Excel.") }
        val error = runCatching { PeopleApi(api.client).importUsers(file("plantilla.xlsx", XLSX_MIME)) }.exceptionOrNull()
        assertNotNull(error)
        assertEquals("Adjunta el archivo de Excel.", error.message)
    }
}
