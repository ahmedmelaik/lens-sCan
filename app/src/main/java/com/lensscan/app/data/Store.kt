package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lensscan.app.core.Book
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Tip
import com.lensscan.app.core.Trace
import com.lensscan.app.core.Warp
import com.lensscan.app.ui.AppLang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.lang.ref.SoftReference
import java.util.UUID

/**
 * A signature or stamp lying on a page. [file] is its picture, [x] and [y] its middle (0..1 over the finished page),
 * [size] its width compared with the page's long side, [angle] in degrees clockwise. [text]: what the picture says, when it is typed text.
 */
data class Mark(val file: String, val x: Float, val y: Float, val size: Float, val angle: Float = 0f, val text: String = "") {
    /** Part of [Page.wish]. The text is named only where there is one, so that older pages are not all made again. */
    override fun toString() = "Mark(file=$file, x=$x, y=$y, size=$size, angle=$angle" + (if (text.isEmpty()) ")" else ", text=${text.hashCode()})")

    /** Where it goes when the page makes a quarter turn. */
    fun turned() = copy(x = 1 - y, y = x, angle = (angle + 90) % 360)
}

/**
 * One scanned page. [out] is the finished picture's file name and [made] the choices it was made with.
 * [hands]: fingers at the edges are painted over. [bend]: the lines of a book page are straightened.
 */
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
    val hands: Boolean = false,
    val bend: Boolean = false,
    val traces: List<Trace> = emptyList(),
) {
    /** Newer choices are named only where they are used, so that older pages are not all made again. */
    val wish: String by lazy { "$place|$look|$light|$contrast" + (if (marks.isEmpty()) "" else "|$marks") + (if (hands) "|hands" else "") + if (traces.isEmpty()) "" else "|" + Trace.key(traces) }

    /** What the words on the page depend on. */
    val place: String get() = "${quad.pts}|$turns" + if (bend) "|bend" else ""
    val ready: Boolean get() = made == wish

    /** How the finished picture at hand lies and looks, while a newer one is being made. */
    val madeTurns: Int? get() = made.substringAfter("]|", "").takeWhile { it.isDigit() }.toIntOrNull()
    val madeLook: Look? get() = made.split('|').firstNotNullOfOrNull { n -> Look.entries.firstOrNull { it.name == n } }

    fun turned() = copy(turns = (turns + 1) % 4, marks = marks.map { it.turned() }, traces = traces.map { it.turned() })

    /** New corners for the sheet. What was drawn stays over the same words. */
    fun cropped(to: Quad): Page {
        if (to == quad || (marks.isEmpty() && traces.isEmpty())) return copy(quad = to)
        val still = List((4 - turns) % 4) { }.fold(this) { p, _ -> p.turned() }
        val new = still.copy(
            quad = to, traces = still.traces.map { it.moved(quad, to) },
            marks = still.marks.map { m -> Warp.point(quad, 1, 1, m.x, m.y).let { Warp.back(to, it.first, it.second) }.let { m.copy(x = it.first.coerceIn(0f, 1f), y = it.second.coerceIn(0f, 1f)) } },
        )
        return List(turns) { }.fold(new) { p, _ -> p.turned() }
    }
}

/**
 * [card]: both sides of a card, put on one sheet when exported. [folder] is a [Folder]'s id, or empty.
 * [plain] is the name the app gave at first; while it is there, the app may name the document after its text. Empty once the user chose a name.
 */
data class Doc(val id: String, val name: String, val time: Long, val card: Boolean, val pages: List<Page>, val folder: String = "", val plain: String = "")

/** The user's documents: pictures and one index file in the app's private folder. Change them on the main thread only. */
object Store {
    /** Long side of the kept photo and of the finished page. */
    const val PHOTO = 3000
    const val PAGE = 2400

    /** Long side of a page's small copy. */
    const val THUMB = 800

    private lateinit var dir: File
    private lateinit var index: AtomicFile
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val one = Mutex()

    /** The list has been read. Before that nothing may be shown or changed. */
    var ready by mutableStateOf(false)
        private set

    var docs by mutableStateOf<List<Doc>>(emptyList())
        private set

    /** Pages that could not be made, as they were asked for ([Page.wish]). They are tried again on [again] and at the next start. */
    var failed by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /** Photos and files being read right now. */
    var busy by mutableIntStateOf(0)
        private set

    /** Reads the list away from the main thread, then calls [then] and lets the screens in. */
    fun load(context: Context, then: () -> Unit) {
        dir = File(context.filesDir, "pages")
        index = AtomicFile(File(context.filesDir, "documents.json"))
        scope.launch {
            val (read, names) = withContext(Dispatchers.IO) {
                dir.mkdirs()
                runCatching { parse(String(index.readFully())) }.also {
                    // A damaged list is set aside, never overwritten.
                    if (it.isFailure && index.baseFile.exists()) runCatching { index.baseFile.copyTo(File(context.filesDir, "documents-${System.currentTimeMillis()}.bad"), true) }
                } to dir.list().orEmpty()
            }
            docs = read.getOrDefault(emptyList())
            small = names.filter { it.endsWith(".small") }.map { it.removeSuffix(".small") }.toSet()
            then()
            ready = true
            docs.forEach { d -> d.pages.forEach { if (!it.ready) make(d.id, it.id) } }
            // The first screen comes before the housekeeping.
            delay(1500)
            if (read.isSuccess) tidy(docs)
            shrinkAll()
        }
    }

    /** Deletes files that belong to no page any more. */
    private suspend fun tidy(all: List<Doc>) = withContext(Dispatchers.IO) {
        val used = all.flatMap { d -> d.pages.flatMap { p -> listOf(photoName(p.id), wordsName(p.id), p.out, smallName(p.out)) + p.marks.map { it.file } } }.toSet()
        dir.listFiles()?.forEach { if (it.name !in used && System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete() }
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

    /** Pages' pictures that have a small copy for the lists. */
    private var small by mutableStateOf<Set<String>>(emptySet())

    private fun smallName(out: String) = "$out.small"

    /** The finished page for a list: the small copy, or the page itself while there is none. */
    fun thumb(p: Page): File? = if (p.out in small) File(dir, smallName(p.out)) else out(p)

    private fun shrink(page: Bitmap, out: String) = runCatching {
        val k = THUMB / maxOf(page.width, page.height).toFloat()
        Photos.save(if (k >= 1) page else Bitmap.createScaledBitmap(page, maxOf(1, (page.width * k).toInt()), maxOf(1, (page.height * k).toInt()), true), File(dir, smallName(out)), 80)
    }.isSuccess

    /** Small copies for pages that have none: those made before there were any, and copied ones. */
    private suspend fun shrinkAll() {
        val left = docs.flatMap { it.pages }.map { it.out }.filter { it.isNotEmpty() && it !in small }
        for (some in left.chunked(8)) {
            val done = withContext(Dispatchers.Default) {
                some.filter { n -> one.withLock { runCatching { Photos.read(File(dir, n), THUMB)?.let { b -> shrink(b, n).also { b.recycle() } } }.getOrNull() == true } }
            }
            small = small + done
            // Leaves room for what the user is doing.
            delay(200)
        }
    }

    /** [own]: the name is the app's, not the user's, and may be replaced by one from the text. */
    fun create(name: String, card: Boolean = false, own: Boolean = false): String {
        val d = Doc(UUID.randomUUID().toString(), name, System.currentTimeMillis(), card, emptyList(), Folders.forNew(), if (own) name else "")
        docs = listOf(d) + docs
        save()
        return d.id
    }

    /**
     * Reads one photo into the document and finds its sheet. [near] is where the camera last saw the sheet. With [book]
     * the sheet is an open book and becomes two pages. Returns the (first) page, or null when the file is no picture.
     */
    suspend fun add(context: Context, doc: String, from: PhotoSource, near: Quad? = null, book: Boolean = false, look: Look = Settings.look): String? {
        busy++
        try {
            val id = UUID.randomUUID().toString()
            val other = UUID.randomUUID().toString()
            val quads = withContext(Dispatchers.Default) {
                one.withLock {
                    runCatching {
                        val bmp = Photos.read(context, from, PHOTO) ?: return@runCatching null
                        val q = Photos.find(bmp) ?: near ?: Quad.FULL
                        Photos.save(bmp, photo(id), 92)
                        if (book) photo(id).copyTo(photo(other))
                        val f = Photos.frame(bmp)
                        bmp.recycle()
                        val both = if (book) halves(f, q) else listOf(q)
                        // The page is made next, so the photo need not be read a second time.
                        flat(Page(id, both[0], bend = book), doc(doc)?.card == true, PAGE, PHOTO) { f }
                        both
                    }.getOrNull()
                }
            } ?: return null
            // A face in a card's own photo must not be taken for a hand.
            change(doc) { d -> d.copy(pages = d.pages + quads.zip(listOf(id, other)) { q, i -> Page(i, q, look = look, hands = !d.card && look != Look.SCREEN, bend = book) }) }
            make(doc, id)
            if (book) make(doc, other)
            return id
        } finally {
            busy--
        }
    }

    /** An open book's two pages in reading order: the right one first in Arabic. */
    private fun halves(photo: Frame, quad: Quad): List<Quad> = Book.split(photo, quad).toList().let { if (Settings.lang == AppLang.AR) it.reversed() else it }

    /** Makes two pages of one that shows an open book. Returns a way back, or null when it could not be done. */
    suspend fun split(doc: String, page: String): (() -> Unit)? {
        val p = page(doc, page) ?: return null
        val id = UUID.randomUUID().toString()
        // The same sheet named from the corner that is now at the top left.
        val quad = Quad(List(8) { p.quad.pts[(it + 8 - 2 * p.turns) % 8] })
        val both = withContext(Dispatchers.Default) {
            runCatching {
                photo(page).copyTo(photo(id))
                one.withLock { val b = Photos.read(photo(page), PHOTO)!!; halves(Photos.frame(b), quad).also { b.recycle() } }
            }.getOrNull()
        } ?: return null
        val parts = both.zip(listOf(page, id)) { q, i -> p.copy(id = i, quad = q, turns = 0, bend = true, out = if (i == page) p.out else "", made = "") }
        change(doc) { d -> d.copy(pages = d.pages.flatMap { if (it.id == page) parts else listOf(it) }) }
        parts.forEach { make(doc, it.id) }
        return {
            change(doc) { d -> d.copy(pages = d.pages.filter { it.id != id }.map { if (it.id == page) p.copy(out = it.out, made = "") else it }) }
            make(doc, page)
        }
    }

    fun rename(doc: String, name: String) = change(doc) { it.copy(name = name, plain = "") }

    /** The same pages once more, with files of their own. */
    private suspend fun copies(pages: List<Page>): List<Page> = withContext(Dispatchers.IO) {
        pages.map { p ->
            val id = UUID.randomUUID().toString()
            photo(p.id).copyTo(photo(id))
            words(p.id).let { if (it.exists()) it.copyTo(words(id)) }
            val out = out(p)?.takeIf { p.ready && it.exists() }
            val name = "$id.${System.nanoTime()}.jpg"
            out?.copyTo(File(dir, name))
            p.copy(id = id, out = if (out == null) "" else name, made = if (out == null) "" else p.made)
        }
    }

    /** What pages need after coming to another document. */
    private fun settle(docs: List<Doc>, copied: List<Page>) {
        save()
        docs.forEach { d -> d.pages.forEach { if (!it.ready) make(d.id, it.id) } }
        if (copied.isEmpty()) docs.forEach { Texts.name(it.id) } else { Texts.restored(copied); scope.launch { shrinkAll() } }
    }

    /** The document as it was, with what has been done to its pages since. */
    private fun back(d: Doc): Doc { val now = docs.flatMap { it.pages }.associateBy { it.id }; return d.copy(pages = d.pages.map { now[it.id] ?: it }) }

    /** Puts the pages of [others] at the end of [into]; with [keep] copies of them. Returns a way back, or null when it could not be done. */
    suspend fun merge(into: String, others: List<String>, keep: Boolean): (() -> Unit)? {
        val from = others.mapNotNull(::doc)
        val add = from.flatMap { it.pages }.let { if (keep) runCatching { copies(it) }.getOrNull() ?: return null else it }
        val before = doc(into) ?: return null
        val new = before.copy(pages = before.pages + add, card = before.card && from.all { it.card })
        docs = docs.filter { keep || it.id !in others }.map { if (it.id == into) new else it }
        settle(listOf(new), if (keep) add else emptyList())
        return {
            val ids = add.map { it.id }.toSet()
            val again = if (keep) emptyList() else from.map(::back)
            docs = (docs.map { d -> if (d.id == into) d.copy(pages = d.pages.filter { it.id !in ids }, card = before.card) else d } + again).sortedByDescending { it.time }
            settle(again, emptyList())
        }
    }

    /**
     * Makes a new document of each group of pages; with [keep] of copies, and the old document stays as it is. An empty
     * [name] leaves the naming to the app. Returns a way back, or null when it could not be done.
     */
    suspend fun part(doc: String, groups: List<List<String>>, name: String, keep: Boolean): (() -> Unit)? {
        val pages = doc(doc)?.pages ?: return null
        val lists = groups.map { g -> pages.filter { it.id in g } }.filter { it.isNotEmpty() }
        val own = if (keep) runCatching { lists.map { copies(it) } }.getOrNull() ?: return null else lists
        val before = doc(doc) ?: return null
        val time = System.currentTimeMillis()
        val new = own.mapIndexed { i, l ->
            val n = before.name + " (${i + 1})"
            Doc(UUID.randomUUID().toString(), name.ifBlank { n }, time - i, before.card, l, before.folder, if (name.isBlank()) n else "")
        }
        val gone = if (keep) emptySet() else own.flatten().map { it.id }.toSet()
        val rest = before.pages.filter { it.id !in gone }
        docs = new + docs.mapNotNull { if (it.id != doc) it else if (rest.isEmpty()) null else it.copy(pages = rest) }
        settle(new, if (keep) own.flatten() else emptyList())
        return {
            val old = back(before)
            val ids = new.map { it.id }.toSet()
            docs = (docs.filter { it.id !in ids && it.id != doc } + if (keep) doc(doc) ?: old else old).sortedByDescending { it.time }
            settle(listOf(old), emptyList())
        }
    }

    /** Adds documents from a backup whose files already lie in [files]. Those that are here already stay as they are. Returns how many came. */
    fun restore(all: List<Doc>): Int {
        val here = docs.map { it.id }.toSet()
        val new = all.filter { it.id !in here }
        docs = (docs + new).sortedByDescending { it.time }
        save()
        new.forEach { d -> d.pages.forEach { make(d.id, it.id) } }
        return new.size
    }

    /** Where the pages' files are. */
    val files: File get() = dir

    /** The files of a page that cannot be made again. */
    fun kept(p: Page): List<String> = listOf(photoName(p.id), wordsName(p.id)) + p.marks.map { it.file }

    /** Puts the pages of a PDF file at the end of the document, each as a picture. Returns how many the file has. */
    suspend fun addPdf(doc: String, pdf: PdfIn): Int {
        busy++
        try {
            for (i in 0 until minOf(pdf.pages, PdfIn.MOST)) {
                val id = UUID.randomUUID().toString()
                val page = Page(id, Quad.FULL, look = Look.PHOTO)
                // What the file itself says is better than anything read from a picture.
                val words = withContext(Dispatchers.Default) {
                    one.withLock { pdf.page(i, PAGE).let { Photos.save(it, photo(id), 92); it.recycle() } }
                    pdf.words(i)
                }
                if (doc(doc) == null) break
                if (words != null) Texts.give(page, words)
                change(doc) { it.copy(pages = it.pages + page) }
                make(doc, id)
            }
            return pdf.pages
        } finally {
            busy--
        }
    }

    /** The sheet cut out last, for as long as there is memory for it: reading its words or choosing another filter starts from it too. */
    @Volatile private var last: SoftReference<Pair<String, Frame>>? = null

    private fun flat(p: Page, card: Boolean, side: Int, from: Int, photo: () -> Frame): Frame {
        val key = "${p.id}|${p.quad.pts}|${p.bend}|$card|$side|$from"
        last?.get()?.let { if (it.first == key) return it.second }
        val f = Warp.flatten(photo(), p.quad, side, card).let { if (p.bend) Book.flat(it) else it }
        if (side == PAGE) last = SoftReference(key to f)
        return f
    }

    /** The page straightened, before marks. [side] is its long side and [from] that of the photo it is made of. */
    fun render(p: Page, card: Boolean, side: Int, look: Look = p.look, light: Int = p.light, contrast: Int = p.contrast, from: Int = if (side < PAGE) side * 2 else PHOTO): Bitmap {
        val flat = flat(p, card, side, from) { val b = Photos.read(photo(p.id), from)!!; Photos.frame(b).also { b.recycle() } }
        return Photos.bitmap(Looks.apply(Warp.rotate(flat, p.turns), look, light, contrast, p.hands).let { if (p.bend && look != Look.PHOTO) Looks.edges(it) else it })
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
                    fun at(side: Int, from: Int) = runCatching {
                        val clean = render(p, card, side, from = from)
                        val done = if (p.marks.isEmpty() && p.traces.isEmpty()) clean else Photos.finish(clean, p)
                        Photos.save(done, File(dir, name), 88)
                        shrink(done, name)
                    }
                    // A phone with little memory still gets the page, with fewer points.
                    at(PAGE, PHOTO).let { if (it.exceptionOrNull() is OutOfMemoryError) at(1600, 2000) else it }.getOrNull()
                }
                if (ok == null) { File(dir, name).delete(); failed = failed + (page to p.wish); return@launch }
                failed = failed - page
                if (ok) small = small + name
                val old = page(doc, page)?.out.orEmpty()
                change(doc) { d -> d.copy(pages = d.pages.map { if (it.id == page) it.copy(out = name, made = p.wish) else it }) }
                if (old.isNotEmpty()) { small = small - old; File(dir, old).delete(); File(dir, smallName(old)).delete() }
            }
            Texts.name(doc)
            Texts.wake()
            // Changed again meanwhile.
            if (page(doc, page)?.ready == false) make(doc, page)
        }
    }

    fun broken(p: Page) = failed[p.id] == p.wish

    fun again() {
        val ids = failed.keys
        failed = emptyMap()
        docs.forEach { d -> d.pages.forEach { if (it.id in ids) make(d.id, it.id) } }
    }

    private var saving = false
    private var changed = false

    /** Writes the list in the background. Changes made during one writing go together into the next. */
    private fun save() {
        changed = true
        if (saving) return
        saving = true
        scope.launch {
            try {
                while (changed) {
                    changed = false
                    val now = docs
                    withContext(Dispatchers.IO) { store(now) }
                }
            } finally {
                saving = false
            }
        }
    }

    private fun store(all: List<Doc>) {
        val text = write(all).toByteArray()
        var s: FileOutputStream? = null
        try {
            s = index.startWrite()
            s.write(text)
            index.finishWrite(s)
        } catch (_: IOException) {
            index.failWrite(s)
        }
    }

    fun write(all: List<Doc>): String = JSONArray(all.map { d ->
        JSONObject().put("id", d.id).put("name", d.name).put("time", d.time).put("card", d.card).put("folder", d.folder).put("plain", d.plain).put("pages", JSONArray(d.pages.map { p ->
            JSONObject().put("id", p.id).put("quad", JSONArray(p.quad.pts.map { it.toDouble() })).put("turns", p.turns).put("look", p.look.name)
                .put("light", p.light).put("contrast", p.contrast).put("out", p.out).put("made", p.made)
                .put("marks", JSONArray(p.marks.map { JSONObject().put("file", it.file).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("size", it.size.toDouble()).put("angle", it.angle.toDouble()).apply { if (it.text.isNotEmpty()) put("text", it.text) } }))
                .put("hands", p.hands).put("bend", p.bend).put("traces", JSONArray(p.traces.map(::write)))
        }))
    }).toString()

    private fun write(t: Trace) = JSONObject().put("tip", t.tip.name).put("color", t.color).put("size", t.size.toDouble()).put("ratio", t.ratio.toDouble()).put("pts", JSONArray(t.pts.map { it.toDouble() }))

    fun parse(text: String): List<Doc> = objects(JSONArray(text)).map { d ->
        Doc(d.getString("id"), d.getString("name"), d.getLong("time"), d.optBoolean("card"), objects(d.getJSONArray("pages")).map { p ->
            val q = p.getJSONArray("quad")
            Page(
                p.getString("id"), Quad(List(8) { q.getDouble(it).toFloat() }), p.optInt("turns"),
                Look.entries.firstOrNull { it.name == p.optString("look") } ?: Look.SCAN,
                p.optInt("light"), p.optInt("contrast"), p.optString("out"), p.optString("made"),
                p.optJSONArray("marks")?.let { a -> objects(a).map(::mark) }.orEmpty(), p.optBoolean("hands"), p.optBoolean("bend"),
                p.optJSONArray("traces")?.let { a -> objects(a).map(::trace) }.orEmpty(),
            )
        }, d.optString("folder"), d.optString("plain"))
    }

    private fun trace(o: JSONObject): Trace {
        val a = o.getJSONArray("pts")
        // A box that this version does not know the kind of must hide rather than show.
        val tip = Tip.entries.firstOrNull { it.name == o.getString("tip") } ?: Tip.HIDE
        return Trace(tip, o.getInt("color"), o.getDouble("size").toFloat(), o.getDouble("ratio").toFloat(), List(a.length()) { a.getDouble(it).toFloat() })
    }

    private fun mark(o: JSONObject): Mark {
        fun f(k: String) = o.getDouble(k).toFloat()
        return Mark(o.getString("file"), f("x"), f("y"), f("size"), f("angle"), o.optString("text"))
    }

    private fun objects(a: JSONArray) = List(a.length()) { a.getJSONObject(it) }
}
