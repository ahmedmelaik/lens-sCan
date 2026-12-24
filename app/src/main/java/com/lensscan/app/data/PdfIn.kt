package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/** A PDF file from outside, read page by page with Android's own reader. */
class PdfIn private constructor(private val file: File, private val reader: PdfRenderer) : Closeable {
    val pages = reader.pageCount

    fun page(i: Int, side: Int): Bitmap = reader.openPage(i).use { p ->
        val s = side / max(p.width, p.height).toFloat()
        val b = Bitmap.createBitmap((p.width * s).roundToInt().coerceAtLeast(1), (p.height * s).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        b
    }

    override fun close() {
        reader.close()
        file.delete()
    }

    /** The file has a password, or the one given is wrong. */
    class Locked : IOException()

    companion object {
        /** No more pages than this are taken from one file. */
        const val MOST = 200

        /** Only from Android 15 on can the system open a file with a password. */
        val canUnlock = Build.VERSION.SDK_INT >= 35

        suspend fun open(context: Context, uri: Uri, password: String? = null): PdfIn = withContext(Dispatchers.IO) {
            // The reader needs a real file; what another app hands over may be a stream.
            val f = File.createTempFile("in", ".pdf", context.cacheDir)
            try {
                (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { i -> f.outputStream().use { i.copyTo(it) } }
                val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    PdfIn(f, if (password != null && Build.VERSION.SDK_INT >= 35) PdfRenderer(fd, LoadParams.Builder().setPassword(password).build()) else PdfRenderer(fd))
                } catch (e: Exception) {
                    runCatching { fd.close() }
                    // Not every Android version says plainly that a password is missing, so the file itself is asked too.
                    throw if (e is SecurityException || encrypted(f)) Locked() else e
                }
            } catch (e: Exception) {
                f.delete()
                throw e
            }
        }

        private fun encrypted(f: File): Boolean {
            val key = "/Encrypt".toByteArray()
            var hit = 0
            f.inputStream().buffered().use { s ->
                while (true) {
                    val b = s.read()
                    if (b < 0) return false
                    hit = if (b == key[hit].toInt()) hit + 1 else if (b == key[0].toInt()) 1 else 0
                    if (hit == key.size) return true
                }
            }
        }

        fun isPdf(context: Context, uri: Uri) = context.contentResolver.getType(uri) == "application/pdf"

        fun name(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")?.trim()?.take(80)?.ifEmpty { null }
    }
}
