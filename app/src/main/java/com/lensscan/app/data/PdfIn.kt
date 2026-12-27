package com.lensscan.app.data

import com.lensscan.app.core.Word
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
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
class PdfIn private constructor(private val file: File, private val reader: PdfRenderer, private val own: Boolean = true) : Closeable {
    val pages = reader.pageCount

    fun page(i: Int, side: Int): Bitmap = reader.openPage(i).use { p ->
        val s = side / max(p.width, p.height).toFloat()
        val b = Bitmap.createBitmap((p.width * s).roundToInt().coerceAtLeast(1), (p.height * s).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        b
    }

    /** What the file itself says on page [i]. Null when that cannot be used, as on a scanned page. */
    fun words(i: Int): List<Word>? = runCatching { PdfEdit.open(file) { PdfEdit.words(it, i) } }.getOrNull()

    override fun close() {
        reader.close()
        if (own) file.delete()
    }

    /** The file has a password, or the one given is wrong. */
    class Locked : IOException()

    companion object {
        /** No more pages than this are taken from one file. */
        const val MOST = 200

        /** Reads a file of ours, which stays. */
        fun of(file: File) = PdfIn(file, PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)), false)

        suspend fun open(context: Context, uri: Uri, password: String? = null): PdfIn = withContext(Dispatchers.IO) {
            // The reader needs a real file; what another app hands over may be a stream.
            val f = File.createTempFile("import", ".pdf", context.cacheDir)
            try {
                (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { i -> f.outputStream().use { i.copyTo(it) } }
                if (password != null) {
                    val open = File.createTempFile("import", ".pdf", context.cacheDir)
                    try { PdfEdit.unlock(f, open, password); open.copyTo(f, true) } finally { open.delete() }
                }
                val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                try { PdfIn(f, PdfRenderer(fd)) } catch (e: Exception) {
                    runCatching { fd.close() }
                    // The file itself is asked too, in case the reader gives another reason.
                    throw if (e is SecurityException || PdfEdit.isLocked(f)) Locked() else e
                }
            } catch (e: Exception) {
                f.delete()
                throw e
            }
        }

        fun isPdf(context: Context, uri: Uri) = context.contentResolver.getType(uri) == "application/pdf"

        fun name(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")?.trim()?.take(80)?.ifEmpty { null }
    }
}
