package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class PreparedAttachment(
    val displayName: String,
    val mimeType: String,
    val inlineParts: List<Pair<String, String>>, // mime to base64
    val textContent: String = ""
)

/**
 * Converts zero-permission Photo Picker & Storage Access Framework URIs
 * (images, PDFs up to 3 pages, text/CSV/Markdown) into multimodal Gemini payloads.
 */
object AttachmentProcessor {

    suspend fun prepare(context: Context, uri: Uri): Result<PreparedAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            val name = queryDisplayName(context, uri) ?: "Attachment"

            when {
                mime.startsWith("image/") -> {
                    val b64 = resolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream) ?: error("Could not decode image.")
                        bitmapToJpegBase64(raw, maxWidth = 1024, quality = 78)
                    } ?: error("Cannot read selected image.")
                    PreparedAttachment(name, mime, listOf("image/jpeg" to b64))
                }
                mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true) -> {
                    val pages = renderPdfPages(context, uri, maxPages = 3)
                    require(pages.isNotEmpty()) { "PDF contains no readable pages." }
                    PreparedAttachment(name, "application/pdf", pages.map { "image/jpeg" to it })
                }
                mime.startsWith("text/") || name.endsWith(".md", true) || name.endsWith(".csv", true) || name.endsWith(".json", true) -> {
                    val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(24_000) }
                        ?: error("Cannot read document text.")
                    PreparedAttachment(name, mime, emptyList(), textContent = text)
                }
                else -> error("Unsupported file type: $mime")
            }
        }
    }

    private fun renderPdfPages(context: Context, uri: Uri, maxPages: Int): List<String> {
        val out = mutableListOf<String>()
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return out
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = minOf(renderer.pageCount, maxPages)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val targetW = minOf(1024, page.width * 2).coerceAtLeast(320)
                        val scale = targetW.toFloat() / page.width.coerceAtLeast(1)
                        val targetH = (page.height * scale).toInt().coerceAtLeast(320)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out.add(bitmapToJpegBase64(bmp, maxWidth = 1024, quality = 76))
                    }
                }
            }
        }
        return out
    }

    private fun bitmapToJpegBase64(raw: Bitmap, maxWidth: Int, quality: Int): String {
        val scale = if (raw.width > maxWidth) maxWidth.toFloat() / raw.width else 1f
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                raw,
                maxWidth,
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== raw) raw.recycle() }
        } else raw
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
