package com.lensscan.app.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.lensscan.app.core.Docx
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pdf
import com.lensscan.app.core.Word
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** How much the pictures in the file are squeezed. */
enum class Quality(val side: Int, val jpeg: Int) { BEST(0, 0), MEDIUM(1700, 72), SMALL(1240, 55) }

object Export {
    private const val ALBUM = "Naskh"

    const val PDF = "application/pdf"
    const val JPEG = "image/jpeg"
    const val EXCEL = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val SLIDES = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    const val WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    internal fun folder(context: Context) = File(context.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }

    fun fileName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimEnd('.').take(80).ifEmpty { "Naskh" }

    /** Null when a page could not be read. */
    suspend fun pdf(context: Context, doc: Doc, name: String, quality: Quality, size: PaperSize, card: Boolean, password: String? = null, water: String? = null): File? = withContext(Dispatchers.IO) {
        runCatching {
            coroutineScope {
                val to = File(folder(context), fileName(name) + ".pdf")
                val pics = doc.pages.map { p -> pic(Store.out(p)!!, Texts.of(p)?.words.orEmpty(), quality, water) }
                val ahead = Ahead(this, pics.map { it.jpeg })
                val now = pics.mapIndexed { i, p -> Pdf.Pic(p.w, p.h, p.words) { ahead.take(i) } }
                to.outputStream().buffered().use { Pdf.write(Pdf.lay(now, size, card), name, it, password) }
                to
            }
        }.getOrNull()
    }

    /** How many pages are worked on at once. Each needs some 30 megabytes, so a small phone does one after the other. */
    private val hands = if (Runtime.getRuntime().maxMemory() < 256_000_000) 1 else (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)

    /** Makes pictures a little ahead of the one that is written, never all of a long document. They are taken in order. */
    private class Ahead(private val scope: CoroutineScope, private val make: List<() -> ByteArray>) {
        private val work = arrayOfNulls<Deferred<ByteArray>>(make.size)

        fun take(i: Int): ByteArray {
            for (n in i until minOf(i + hands, make.size)) if (work[n] == null) work[n] = scope.async(Dispatchers.Default) { make[n]() }
            return runBlocking { work[i]!!.await() }.also { work[i] = null }
        }
    }

    private fun pic(file: File, words: List<Word>, q: Quality, water: String?): Pdf.Pic {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        check(o.outWidth > 0)
        if (q == Quality.BEST && water == null) return Pdf.Pic(o.outWidth, o.outHeight, words) { file.readBytes() }
        // Written only when its turn comes, so a long document does not fill the memory.
        val s = if (q == Quality.BEST) 1f else minOf(1f, q.side / maxOf(o.outWidth, o.outHeight).toFloat())
        val w = Math.round(o.outWidth * s).coerceAtLeast(1)
        val h = Math.round(o.outHeight * s).coerceAtLeast(1)
        return Pdf.Pic(w, h, words) {
            val full = BitmapFactory.decodeFile(file.path)
            val b = Bitmap.createScaledBitmap(full, w, h, true).also { if (it !== full) full.recycle() }.let { if (water == null) it else Photos.watermark(it, water) }
            ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, if (q == Quality.BEST) 90 else q.jpeg, it) }.toByteArray()
        }
    }

    /** The pages' words as a Word file. Null when it could not be written. */
    suspend fun word(context: Context, pages: List<Page>, name: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            File(folder(context), fileName(name) + ".docx").also { f -> f.outputStream().buffered().use { Docx.write(pages.map { Texts.of(it)?.words.orEmpty() }, name, it) } }
        }.getOrNull()
    }

    /** The pages as pictures: one for each, or with [join] all in one. Empty when something went wrong. */
    suspend fun pictures(context: Context, pages: List<Page>, name: String, quality: Quality = Quality.BEST, water: String? = null, join: Boolean = false, card: Boolean = false): List<File> = withContext(Dispatchers.IO) {
        runCatching {
            draw(folder(context), pages.map { Store.out(it)!! }, name, quality, water, join, card)
        }.getOrDefault(emptyList())
    }

    /** The same from picture files, into [dir]. */
    internal suspend fun draw(dir: File, from: List<File>, name: String, quality: Quality = Quality.BEST, water: String? = null, join: Boolean = false, card: Boolean = false): List<File> {
        if (join && from.size > 1) {
            val to = File(dir, fileName(name) + ".jpg")
            val one = if (card) sheets(from, quality) else column(from, quality)
            Photos.save(if (water == null) one else Photos.watermark(one, water), to, jpeg(quality))
            return listOf(to)
        }
        val gate = Semaphore(hands)
        return coroutineScope {
            from.mapIndexed { i, f ->
                async(Dispatchers.Default) {
                    gate.withPermit {
                        val to = File(dir, fileName(name) + (if (from.size > 1) "-${i + 1}" else "") + ".jpg")
                        if (quality == Quality.BEST && water == null) return@withPermit f.copyTo(to, true)
                        val b = Photos.read(f, if (quality == Quality.BEST) Store.PAGE else quality.side)!!
                        Photos.save(if (water == null) b else Photos.watermark(b, water), to, jpeg(quality))
                        to
                    }
                }
            }.awaitAll()
        }
    }

    private fun jpeg(q: Quality) = if (q == Quality.BEST) 90 else q.jpeg

    private fun size(f: File) = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(f.path, this) }.let { check(it.outWidth > 0); it.outWidth to it.outHeight }

    /** All pages under one another, equally wide. The longer the document, the narrower, because one picture can only be so large. */
    private fun column(files: List<File>, q: Quality): Bitmap {
        val tall = files.map { f -> size(f).let { (w, h) -> h / w.toFloat() } }
        val all = tall.sum() + files.size * 0.02f
        val wish = when (q) { Quality.BEST -> 1700f; Quality.MEDIUM -> 1200f; Quality.SMALL -> 850f }
        val w = minOf(wish, sqrt(30_000_000 / all), 60_000 / all).toInt()
        val gap = (w * 0.015f).toInt()
        val high = tall.map { (it * w).toInt() }
        val out = Bitmap.createBitmap(w, high.sum() + gap * (files.size - 1), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFD9D9D6.toInt())
        var y = 0
        files.forEachIndexed { i, f -> put(c, f, 0, y, w, high[i]); y += high[i] + gap }
        return out
    }

    /** A card's sides on A4 sheets, just as in the PDF. */
    private fun sheets(files: List<File>, q: Quality): Bitmap {
        val sheets = Pdf.lay(files.map { f -> size(f).let { (w, h) -> Pdf.Pic(w, h) { ByteArray(0) } } }, PaperSize.A4, true)
        val w = when (q) { Quality.BEST -> 1654; Quality.MEDIUM -> 1240; Quality.SMALL -> 900 }.coerceAtMost(sqrt(21_000_000f / sheets.size).toInt())
        val k = w / sheets[0].w
        val h = (sheets[0].h * k).toInt()
        val out = Bitmap.createBitmap(w, h * sheets.size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(-1)
        var n = 0
        sheets.forEachIndexed { i, s -> for (p in s.items) put(c, files[n++], (p.x * k).toInt(), (h * i + p.y * k).toInt(), (p.w * k).toInt(), (p.h * k).toInt()) }
        return out
    }

    private fun put(c: Canvas, f: File, x: Int, y: Int, w: Int, h: Int) {
        val b = Photos.read(f, maxOf(w, h))!!
        c.drawBitmap(b, null, Rect(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
        b.recycle()
    }

    /** Puts pictures into the phone's gallery, in an album of our own. */
    suspend fun gallery(context: Context, files: List<File>): Boolean = withContext(Dispatchers.IO) {
        files.isNotEmpty() && runCatching {
            for (f in files) {
                if (Build.VERSION.SDK_INT < 29) {
                    @Suppress("DEPRECATION") val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM).apply { mkdirs() }
                    var to = File(dir, f.name)
                    var n = 1
                    while (to.exists()) to = File(dir, f.nameWithoutExtension + " (${n++}).jpg")
                    f.copyTo(to)
                    MediaScannerConnection.scanFile(context, arrayOf(to.path), arrayOf("image/jpeg"), null)
                    continue
                }
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val to = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
                try {
                    context.contentResolver.openOutputStream(to)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
                    context.contentResolver.update(to, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                } catch (e: Exception) { context.contentResolver.delete(to, null, null); throw e }
            }
        }.isSuccess
    }

    fun share(context: Context, files: List<File>, mime: String, title: String) {
        if (files.isEmpty()) return
        val links = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
        val send = Intent(if (links.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (links.size == 1) send.putExtra(Intent.EXTRA_STREAM, links[0]) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, links)
        send.clipData = ClipData.newRawUri(null, links[0]).apply { links.drop(1).forEach { addItem(ClipData.Item(it)) } }
        context.startActivity(Intent.createChooser(send, title))
    }

    /** Shows a file in another app. False when the phone has none for it. */
    fun open(context: Context, file: File, mime: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(context, context.packageName + ".files", file), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        true
    } catch (_: ActivityNotFoundException) { false }

    fun shareText(context: Context, text: String, title: String) =
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))

    suspend fun copy(context: Context, file: File, to: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
    }
}
