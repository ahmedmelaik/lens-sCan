package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.lensscan.app.core.Docx
import com.lensscan.app.core.Grid
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pptx
import com.lensscan.app.core.Word
import com.lensscan.app.core.Xlsx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max

/** What can be done with a PDF file. The names are parts of addresses. */
enum class Tool(val mime: String) {
    WORD(Export.WORD), EXCEL(Export.EXCEL), SLIDES(Export.SLIDES), PICTURES(Export.JPEG), LONG(Export.JPEG),
    TEXT(Export.PDF), SIGN(Export.PDF), WATER(Export.PDF), MERGE(Export.PDF), EXTRACT(Export.PDF), ORDER(Export.PDF), LOCK(Export.PDF), UNLOCK(Export.PDF), SHRINK(Export.PDF),
}

/** PDF files being worked on: copies in the cache, so nothing here touches the file it came from. Each lies in a folder of its own, called by its id. */
object Desk {
    /** Long side of a page that becomes a picture. */
    private const val SIDE = 2000

    private fun dir(context: Context) = File(context.cacheDir, "desk")

    fun file(context: Context, id: String): File? = File(dir(context), id).listFiles()?.firstOrNull { it.extension == "pdf" }

    /** The document of ours the file was made from, if any. */
    fun doc(context: Context, id: String): String? = File(File(dir(context), id), "doc").takeIf { it.exists() }?.readText()

    private fun place(context: Context, name: String): Pair<String, File> {
        // What was left lying since yesterday goes.
        dir(context).listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.deleteRecursively() }
        val id = UUID.randomUUID().toString()
        return id to File(File(dir(context), id).apply { mkdirs() }, Export.fileName(name) + ".pdf")
    }

    /** Takes in a file from the phone and returns its id. Throws [PdfIn.Locked] when it needs a password or another one. */
    suspend fun take(context: Context, uri: Uri, password: String? = null): String = withContext(Dispatchers.IO) {
        val (id, to) = place(context, PdfIn.name(context, uri) ?: "PDF")
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { i -> to.outputStream().use { i.copyTo(it) } }
            if (password != null) {
                val open = File(to.path + ".open")
                PdfEdit.unlock(to, open, password)
                check(open.renameTo(to))
            } else if (PdfEdit.isLocked(to)) throw PdfIn.Locked()
            check(PdfEdit.count(to) > 0)
            id
        } catch (e: Exception) {
            to.parentFile?.deleteRecursively()
            throw e
        }
    }

    /** Takes in a document of ours. Null when its file could not be made. */
    suspend fun take(context: Context, doc: Doc): String? {
        Texts.ready(doc.id)
        val f = Export.pdf(context, Store.doc(doc.id) ?: return null, doc.name, Quality.BEST, PaperSize.A4, doc.card) ?: return null
        return withContext(Dispatchers.IO) {
            val (id, to) = place(context, doc.name)
            f.copyTo(to, true)
            // The two sides of a card share a sheet, so its pages are not the file's.
            if (!doc.card) File(to.parentFile, "doc").writeText(doc.id)
            id
        }
    }

    /** The words on the chosen pages: those in the file, or read from the picture of the page. */
    private suspend fun words(context: Context, id: String, pages: List<Int>, step: (Int) -> Unit): List<List<Word>> {
        val f = file(context, id)!!
        val known = doc(context, id)?.let { Store.doc(it) }?.pages
        PdfIn.of(f).use { pdf ->
            return pages.mapIndexed { n, i ->
                step(n)
                known?.takeIf { it.size == pdf.pages }?.get(i)?.let { Texts.of(it) }?.words
                    ?: pdf.words(i) ?: pdf.page(i, Store.PAGE).let { b -> Texts.scan(context, b) }
            }
        }
    }

    private suspend fun shots(context: Context, id: String, pages: List<Int>, step: (Int) -> Unit): List<File> {
        val f = file(context, id)!!
        val dir = File(f.parentFile, "shots").apply { deleteRecursively(); mkdirs() }
        PdfIn.of(f).use { pdf ->
            return pages.mapIndexed { n, i ->
                currentCoroutineContext().ensureActive()
                step(n)
                File(dir, "$n.jpg").also { to -> pdf.page(i, SIDE).let { Photos.save(it, to, 88); it.recycle() } }
            }
        }
    }

    /** [pages] are numbers from 0, in their new order; [turns] quarter turns by page number. [step] is told how many pages are done. */
    class Order(val pages: List<Int>, val turns: Map<Int, Int> = emptyMap(), val text: String = "", val quality: Quality = Quality.MEDIUM, val sheet: (Int) -> String = { "Page $it" })

    /** Does the work and returns the new files, called [name]. */
    suspend fun run(context: Context, tool: Tool, ids: List<String>, name: String, o: Order, step: (Int) -> Unit = {}): List<File> = withContext(Dispatchers.IO) {
        val from = file(context, ids[0]) ?: throw IOException()
        val out = Export.folder(context)
        fun to(end: String) = File(out, Export.fileName(name) + "." + end)
        when (tool) {
            Tool.WORD -> words(context, ids[0], o.pages, step).let { w -> to("docx").also { f -> f.outputStream().buffered().use { Docx.write(w, name, it) } } }
            Tool.EXCEL -> words(context, ids[0], o.pages, step).let { w -> to("xlsx").also { f -> f.outputStream().buffered().use { Xlsx.write(w.map(Grid::of), o.sheet, it) } } }
            Tool.SLIDES -> shots(context, ids[0], o.pages, step).let { all ->
                to("pptx").also { f ->
                    f.outputStream().buffered().use { s ->
                        Pptx.write(all.map { p ->
                            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(p.path, this) }
                            Pptx.Slide(max(1, size.outWidth), max(1, size.outHeight)) { p.readBytes() }
                        }, s)
                    }
                }
            }
            Tool.PICTURES, Tool.LONG -> return@withContext Export.draw(out, shots(context, ids[0], o.pages, step), name, join = tool == Tool.LONG)
            Tool.WATER -> to("pdf").also { f ->
                PdfEdit.over(from, f) { w, h ->
                    val k = 1500f / max(w, h)
                    Bitmap.createBitmap(max(1, (w * k).toInt()), max(1, (h * k).toInt()), Bitmap.Config.ARGB_8888).also { Photos.water(it, o.text) }
                }
            }
            Tool.MERGE -> to("pdf").also { f -> PdfEdit.merge(ids.map { file(context, it) ?: throw IOException() }, f) }
            Tool.EXTRACT, Tool.ORDER -> to("pdf").also { f -> PdfEdit.arrange(from, f, o.pages.map { PdfEdit.Leaf(it, o.turns[it] ?: 0) }) }
            Tool.LOCK -> to("pdf").also { PdfEdit.lock(from, it, o.text) }
            Tool.SHRINK -> to("pdf").also { f ->
                PdfEdit.shrink(from, f, o.quality.side, o.quality.jpeg)
                // Nothing to gain: the file itself is the smaller one.
                if (f.length() >= from.length()) from.copyTo(f, true)
            }
            Tool.UNLOCK, Tool.TEXT, Tool.SIGN -> from.copyTo(to("pdf"), true)
        }.let(::listOf)
    }
}
