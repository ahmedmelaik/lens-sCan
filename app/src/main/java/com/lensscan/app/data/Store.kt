package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Warp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * A signature or stamp lying on a page. [file] is its picture, [x] and [y] its middle (0..1 over the finished page),
 * [size] its width compared with the page's long side, [angle] in degrees clockwise.
 */
data class Mark(val file: String, val x: Float, val y: Float, val size: Float, val angle: Float = 0f) {
    /** Where it goes when the page makes a quarter turn. */
    fun turned() = copy(x = 1 - y, y = x, angle = (angle + 90) % 360)
}

/** One scanned page. [out] is the finished picture's file name and [made] the choices it was made with. */
data class Page(
    val id: String,
    val quad: Quad,
    val turns: Int = 0,
    val look: Look = Look.SCAN,
    val light: Int = 0,
    val contrast: Int = 0,
    val out: String = "",
    val made: String = "",
    val marks: List<Mark> = emptyList(),
) {
    val wish: String get() = "$place|$look|$light|$contrast" + if (marks.isEmpty()) "" else "|$marks"

    /** What the words on the page depend on. */
    val place: String get() = "${quad.pts}|$turns"
    val ready: Boolean get() = made == wish
}

/** [card]: both sides of a card, put on one sheet when exported. */
data class Doc(val id: String, val name: String, val time: Long, val card: Boolean, val pages: List<Page>)

/** The user's documents: pictures and one index file in the app's private folder. Change them on the main thread only. */
object Store {
    /** Long side of the kept photo and of the finished page. */
    const val PHOTO = 3000
    const val PAGE = 2400

    private lateinit var dir: File
    private lateinit var index: AtomicFile
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val one = Mutex()
    private val disk = Mutex()

    var docs by mutableStateOf<List<Doc>>(emptyList())
        private set

    /** Photos and files being read right now. */
    var busy by mutableIntStateOf(0)
        private set

    fun load(context: Context) {
        dir = File(context.filesDir, "pages").apply { mkdirs() }
        index = AtomicFile(File(context.filesDir, "documents.json"))
        val read = runCatching { parse(String(index.readFully())) }
        // A damaged list is set aside, never overwritten.
        if (read.isFailure && index.baseFile.exists()) index.baseFile.copyTo(File(context.filesDir, "documents-${System.currentTimeMillis()}.bad"), true)
        docs = read.getOrDefault(emptyList())
        if (read.isSuccess) {
            val used = docs.flatMap { d -> d.pages.flatMap { p -> listOf(photoName(p.id), wordsName(p.id), p.out) + p.marks.map { it.file } } }.toSet()
            scope.launch(Dispatchers.IO) {
                dir.listFiles()?.forEach { if (it.name !in used && System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete() }
            }
        }
        docs.forEach { d -> d.pages.forEach { if (!it.ready) make(d.id, it.id) } }
    }

    fun doc(id: String) = docs.firstOrNull { it.id == id }

    fun page(doc: String, id: String) = doc(doc)?.pages?.firstOrNull { it.id == id }

    private fun photoName(page: String) = "$page.photo.jpg"

    fun photo(page: String) = File(dir, photoName(page))

    private fun wordsName(page: String) = "$page.words.json"

    fun words(page: String) = File(dir, wordsName(page))

    fun mark(m: Mark) = File(dir, m.file)

    /** A place for the picture of a new mark. */
    fun newMark() = "${UUID.randomUUID()}.mark.png"

    fun out(p: Page): File? = if (p.out.isEmpty()) null else File(dir, p.out)

    fun create(name: String, card: Boolean = false): String {
        val d = Doc(UUID.randomUUID().toString(), name, System.currentTimeMillis(), card, emptyList())
        docs = listOf(d) + docs
        save()
        return d.id
    }

    /** Reads one photo into the document and finds its sheet. [near] is where the camera last saw the sheet. Returns the page, or null when the file is no picture. */
    suspend fun add(context: Context, doc: String, from: PhotoSource, near: Quad? = null): String? {
        busy++
        try {
            val id = UUID.randomUUID().toString()
            val quad = withContext(Dispatchers.Default) {
                one.withLock {
                    runCatching {
                        val bmp = Photos.read(context, from, PHOTO) ?: return@runCatching null
                        val q = Photos.find(bmp) ?: near ?: Quad.FULL
                        Photos.save(bmp, photo(id), 92)
                        bmp.recycle()
                        q
                    }.getOrNull()
                }
            } ?: return null
            change(doc) { it.copy(pages = it.pages + Page(id, quad, look = Settings.look)) }
            make(doc, id)
            return id
        } finally {
            busy--
        }
    }

    /** Puts the pages of a PDF file at the end of the document, each as a picture. Returns how many the file has. */
    suspend fun addPdf(doc: String, pdf: PdfIn): Int {
        busy++
        try {
            for (i in 0 until minOf(pdf.pages, PdfIn.MOST)) {
                val id = UUID.randomUUID().toString()
                withContext(Dispatchers.Default) {
                    one.withLock { pdf.page(i, PAGE).let { Photos.save(it, photo(id), 92); it.recycle() } }
                }
                if (doc(doc) == null) break
                change(doc) { it.copy(pages = it.pages + Page(id, Quad.FULL, look = Look.PHOTO)) }
                make(doc, id)
            }
            return pdf.pages
        } finally {
            busy--
        }
    }

    /** The page straightened, before marks. [side] is its long side. */
    fun render(p: Page, card: Boolean, side: Int, look: Look = p.look, light: Int = p.light, contrast: Int = p.contrast): Bitmap {
        val bmp = Photos.read(photo(p.id), if (side < PAGE) side * 2 else PHOTO)!!
        val f = Photos.frame(bmp)
        bmp.recycle()
        return Photos.bitmap(Looks.apply(Warp.rotate(Warp.flatten(f, p.quad, side, card), p.turns), look, light, contrast))
    }

    fun change(doc: String, by: (Doc) -> Doc) {
        docs = docs.map { if (it.id == doc) by(it) else it }
        save()
    }

    fun edit(doc: String, page: String, by: (Page) -> Page) {
        change(doc) { d -> d.copy(pages = d.pages.map { if (it.id == page) by(it) else it }) }
        make(doc, page)
    }

    fun editAll(doc: String, by: (Page) -> Page) {
        change(doc) { d -> d.copy(pages = d.pages.map(by)) }
        doc(doc)?.pages?.forEach { if (!it.ready) make(doc, it.id) }
    }

    /** Takes a document away and returns a way to bring it back. The files go a day later. */
    fun delete(doc: String): () -> Unit {
        val at = docs.indexOfFirst { it.id == doc }
        val gone = docs.getOrNull(at) ?: return {}
        docs = docs - gone
        save()
        return {
            docs = docs.toMutableList().apply { add(at.coerceAtMost(size), gone) }
            save()
            gone.pages.forEach { if (!it.ready) make(gone.id, it.id) }
        }
    }

    fun deletePage(doc: String, page: String): () -> Unit {
        val d = doc(doc) ?: return {}
        val at = d.pages.indexOfFirst { it.id == page }
        val gone = d.pages.getOrNull(at) ?: return {}
        change(doc) { it.copy(pages = it.pages - gone) }
        return {
            change(doc) { it.copy(pages = it.pages.toMutableList().apply { add(at.coerceAtMost(size), gone) }) }
            make(doc, page)
        }
    }

    /** Makes the finished picture again when the page's choices changed. One at a time: the pictures are large. */
    private fun make(doc: String, page: String) {
        scope.launch {
            one.withLock {
                val p = page(doc, page) ?: return@launch
                val card = doc(doc)?.card == true
                if (p.ready) return@launch
                val name = "$page.${System.nanoTime()}.jpg"
                val ok = withContext(Dispatchers.Default) {
                    runCatching {
                        val clean = render(p, card, PAGE)
                        Photos.save(if (p.marks.isEmpty()) clean else Photos.stamp(clean, p.marks), File(dir, name), 88)
                    }.isSuccess
                }
                if (!ok) return@launch
                val old = page(doc, page)?.out.orEmpty()
                change(doc) { d -> d.copy(pages = d.pages.map { if (it.id == page) it.copy(out = name, made = p.wish) else it }) }
                if (old.isNotEmpty()) File(dir, old).delete()
            }
            Texts.wake()
            // Changed again meanwhile.
            if (page(doc, page)?.ready == false) make(doc, page)
        }
    }

    private fun save() {
        scope.launch {
            disk.withLock {
                val text = write(docs)
                withContext(Dispatchers.IO) {
                    val s = index.startWrite()
                    try {
                        s.write(text.toByteArray())
                        index.finishWrite(s)
                    } catch (_: java.io.IOException) {
                        index.failWrite(s)
                    }
                }
            }
        }
    }

    private fun write(all: List<Doc>): String = JSONArray(all.map { d ->
        JSONObject().put("id", d.id).put("name", d.name).put("time", d.time).put("card", d.card).put("pages", JSONArray(d.pages.map { p ->
            JSONObject().put("id", p.id).put("quad", JSONArray(p.quad.pts.map { it.toDouble() })).put("turns", p.turns).put("look", p.look.name)
                .put("light", p.light).put("contrast", p.contrast).put("out", p.out).put("made", p.made)
                .put("marks", JSONArray(p.marks.map { JSONObject().put("file", it.file).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("size", it.size.toDouble()).put("angle", it.angle.toDouble()) }))
        }))
    }).toString()

    private fun parse(text: String): List<Doc> = objects(JSONArray(text)).map { d ->
        Doc(d.getString("id"), d.getString("name"), d.getLong("time"), d.optBoolean("card"), objects(d.getJSONArray("pages")).map { p ->
            val q = p.getJSONArray("quad")
            Page(
                p.getString("id"), Quad(List(8) { q.getDouble(it).toFloat() }), p.optInt("turns"),
                Look.entries.firstOrNull { it.name == p.optString("look") } ?: Look.SCAN,
                p.optInt("light"), p.optInt("contrast"), p.optString("out"), p.optString("made"),
                p.optJSONArray("marks")?.let { a -> objects(a).map(::mark) }.orEmpty(),
            )
        })
    }

    private fun mark(o: JSONObject): Mark {
        fun f(k: String) = o.getDouble(k).toFloat()
        return Mark(o.getString("file"), f("x"), f("y"), f("size"), f("angle"))
    }

    private fun objects(a: JSONArray) = List(a.length()) { a.getJSONObject(it) }
}
