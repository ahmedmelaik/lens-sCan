package com.lensscan.app.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pdf
import com.lensscan.app.core.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** How much the pictures in the file are squeezed. */
enum class Quality(val side: Int, val jpeg: Int) { BEST(0, 0), MEDIUM(1700, 72), SMALL(1240, 55) }

object Export {
    private fun folder(context: Context) = File(context.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }

    fun fileName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimEnd('.').take(80).ifEmpty { "MKT Paper Scan" }

    /** Null when a page could not be read. */
    suspend fun pdf(context: Context, doc: Doc, name: String, quality: Quality, size: PaperSize, card: Boolean, password: String? = null): File? = withContext(Dispatchers.IO) {
        runCatching {
            val to = File(folder(context), fileName(name) + ".pdf")
            val pics = doc.pages.map { p -> pic(Store.out(p)!!, Texts.of(p)?.words.orEmpty(), quality) }
            to.outputStream().buffered().use { Pdf.write(Pdf.lay(pics, size, card), name, it, password) }
            to
        }.getOrNull()
    }

    private fun pic(file: File, words: List<Word>, q: Quality): Pdf.Pic {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        check(o.outWidth > 0)
        if (q == Quality.BEST) return Pdf.Pic(o.outWidth, o.outHeight, words) { file.readBytes() }
        // Written only when its turn comes, so a long document does not fill the memory.
        val s = minOf(1f, q.side / maxOf(o.outWidth, o.outHeight).toFloat())
        val w = Math.round(o.outWidth * s).coerceAtLeast(1)
        val h = Math.round(o.outHeight * s).coerceAtLeast(1)
        return Pdf.Pic(w, h, words) {
            val b = android.graphics.Bitmap.createScaledBitmap(BitmapFactory.decodeFile(file.path), w, h, true)
            ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, q.jpeg, it) }.toByteArray()
        }
    }

    suspend fun pictures(context: Context, pages: List<Page>, name: String): List<File> = withContext(Dispatchers.IO) {
        val dir = folder(context)
        pages.mapIndexedNotNull { i, p ->
            runCatching { Store.out(p)!!.copyTo(File(dir, fileName(name) + (if (pages.size > 1) "-${i + 1}" else "") + ".jpg"), true) }.getOrNull()
        }
    }

    fun share(context: Context, files: List<File>, mime: String, title: String) {
        if (files.isEmpty()) return
        val links = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
        val send = Intent(if (links.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (links.size == 1) send.putExtra(Intent.EXTRA_STREAM, links[0]) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, links)
        send.clipData = ClipData.newRawUri(null, links[0]).apply { links.drop(1).forEach { addItem(ClipData.Item(it)) } }
        context.startActivity(Intent.createChooser(send, title))
    }

    fun shareText(context: Context, text: String, title: String) =
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))

    suspend fun copy(context: Context, file: File, to: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
    }
}
