package com.lensscan.app.data

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.JsonReader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.googlecode.tesseract.android.TessBaseAPI
import com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel
import com.lensscan.app.core.Look
import com.lensscan.app.core.Reading
import com.lensscan.app.core.Titles
import com.lensscan.app.core.Trace
import com.lensscan.app.core.Word
import java.io.File
import java.lang.ref.SoftReference
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The words read from one page while it lay as [place] says. They are fetched when needed and let go when memory runs short; not for the main thread. */
class PageText(val place: String, private val from: () -> List<Word>) {
    @Volatile private var held: SoftReference<List<Word>>? = null

    val words: List<Word> get() = held?.get() ?: runCatching(from).getOrDefault(emptyList()).also { held = SoftReference(it) }
    val text: String get() = Reading.text(words)

    /** What the search looks at; small enough to stay. */
    val folded: String by lazy { Reading.fold(text) }
}

/** Reads the pages' words, one page after another in the background, and keeps them beside the pictures. Everything happens on the phone. */
object Texts {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var home: File
    private var working = false

    /** Pages the user asked for by hand; they go first, also when reading by itself is off. */
    private var asked = listOf<String>()

    /** Holds the page being read. Still there at the next start, it tells that the app stopped in the middle. */
    private val open get() = File(home, "open.txt")

    /** Pages that were open when the app stopped, once for each time. */
    private val stopped get() = File(home, "stopped.txt")

    private var all by mutableStateOf<Map<String, PageText>>(emptyMap())

    /** Another object whenever a page's words came or changed. */
    val state: Any get() = all

    fun load(context: Context) {
        val app = context.applicationContext
        home = File(app.noBackupFilesDir, "reader")
        val pages = Store.docs.flatMap { it.pages }
        working = true
        scope.launch {
            // The first screen does not need it.
            delay(500)
            all = withContext(Dispatchers.IO) {
                runCatching { unpack(app) }
                runCatching { if (open.exists()) { stopped.appendText(open.readText() + "\n"); open.delete() } }
                pages.mapNotNull { p -> kept(p.id)?.let { p.id to it } }.toMap()
            } + all
            working = false
            wake()
        }
    }

    /** Takes in the words that came with a backup. */
    fun restored(pages: List<Page>) {
        scope.launch {
            val came = withContext(Dispatchers.IO) { pages.mapNotNull { p -> kept(p.id)?.let { p.id to it } }.toMap() }
            all = came + all
            Store.docs.forEach { d -> if (d.pages.any { it.id in came }) name(d.id) }
            wake()
        }
    }

    /** What is left of a page's words after some were hidden or rubbed out. */
    private val left = object : LinkedHashMap<String, Pair<PageText, PageText>>() {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<PageText, PageText>>?) = size > 200
    }

    /** Null while the page has not been read as it is now. Words the user hid are not in it. */
    fun of(p: Page): PageText? {
        val t = all[p.id]?.takeIf { it.place == p.place } ?: return null
        val typed = p.marks.filter { it.text.isNotEmpty() }
        if (p.traces.isEmpty() && typed.isEmpty()) return t
        synchronized(left) {
            left[p.id + p.wish]?.let { if (it.first === t) return it.second }
            return PageText(t.place) { Reading.typed(t.words, Trace.left(t.words, p.traces), typed.map { Triple(it.text, it.x, it.y) }) }.also { left[p.id + p.wish] = t to it }
        }
    }

    /** Names for the document out of what its pages say, best first. */
    fun ideas(d: Doc): List<Titles.Idea> = d.pages.asSequence().take(5).map { p -> of(p)?.let { Titles.ideas(it.words) }.orEmpty() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    /** Calls a document after its text, as long as the user has not named it. Without a clear heading it keeps the name with the date. */
    fun name(doc: String) {
        val d = Store.doc(doc) ?: return
        if (d.plain.isEmpty() || !Settings.names) return
        val read = d.pages.take(5).map { of(it) }
        scope.launch {
            val to = withContext(Dispatchers.Default) {
                for (t in read) return@withContext Titles.ideas((t ?: return@withContext null).words).firstOrNull()?.takeIf { it.good }?.text ?: continue
                d.plain
            } ?: return@launch
            // Unless the user named it or its pages changed meanwhile.
            val now = Store.doc(doc) ?: return@launch
            if (now.plain == d.plain && now.name != to && now.pages.take(5).map { it.id } == d.pages.take(5).map { it.id }) Store.change(doc) { it.copy(name = to) }
        }
    }

    fun has(d: Doc, folded: String) = d.pages.any { p -> of(p)?.folded?.contains(folded) == true }

    fun ask(p: Page) { if (of(p) == null) { asked = asked - p.id + p.id; wake() } }

    /** Waits until the document's pages are read, though not for ever. */
    suspend fun ready(doc: String) {
        if (!Settings.read) return
        repeat(200) {
            if (Store.doc(doc)?.pages.orEmpty().all { of(it) != null }) return
            delay(150)
        }
    }

    /** Looks for pages that still have to be read. */
    fun wake() {
        if (working) return
        working = true
        scope.launch {
            try {
                while (true) {
                    val left = Store.docs.flatMap { d -> d.pages.filter { it.ready && of(it) == null }.map { d to it } }
                    val (d, p) = left.firstOrNull { it.second.id in asked } ?: left.firstOrNull().takeIf { Settings.read } ?: break
                    asked = asked - p.id
                    // A page that cannot be read counts as one without words, or it would be tried again and again.
                    val words = withContext(Dispatchers.Default) { turn.withLock { runCatching { guarded(p, d.card) }.getOrDefault(emptyList()) } }
                    val got = withContext(Dispatchers.IO) { runCatching { keep(p.id, write(p.place, words)); kept(p.id) }.getOrNull() } ?: PageText(p.place) { words }
                    all = all + (p.id to got)
                    // The page may have moved to another document meanwhile.
                    Store.docs.firstOrNull { x -> x.pages.any { it.id == p.id } }?.let { name(it.id) }
                }
            } finally {
                turn.withLock { free() }
                working = false
            }
        }
    }

    /** The reader is native code and could take the whole app down; the same page must not do that at every start. */
    private fun guarded(p: Page, card: Boolean): List<Word> {
        val key = "${p.id} ${p.place}"
        if (stopped.exists() && stopped.readLines().count { it == key } >= 2) return emptyList()
        open.writeText(key)
        try { return read(p, card) } finally { open.delete() }
    }

    // The calm look reads best, whatever the page itself wears. A screen may be dark, and only its own look knows that.
    private fun read(p: Page, card: Boolean) = read(Store.render(p, card, Store.PAGE, if (p.look == Look.SCREEN) Look.SCREEN else Look.SOFT, 0, 0))

    /** One at a time: the readers are shared. */
    private val turn = Mutex()

    /** Reads a picture that belongs to no document. */
    suspend fun scan(context: Context, b: Bitmap): List<Word> = withContext(Dispatchers.Default) {
        turn.withLock {
            home = File(context.applicationContext.noBackupFilesDir, "reader")
            unpack(context.applicationContext)
            read(b).also { if (!working) free() }
        }
    }

    private fun free() { readers.values.forEach { it.recycle() }; readers.clear() }

    /** Words that came with the page and need not be read. */
    suspend fun give(p: Page, words: List<Word>) {
        val got = withContext(Dispatchers.IO) { runCatching { keep(p.id, write(p.place, words)); kept(p.id) }.getOrNull() } ?: return
        all = all + (p.id to got)
    }

    private fun read(full: Bitmap): List<Word> {
        var k = min(1f, 1200f / max(full.width, full.height))
        var pic = full.shrunk(k)
        var both = words(pic, "ara+eng")
        val tall = both.filter { it.text.length > 2 }.map { (it.b - it.t) * pic.height }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }
        // Small print needs more points; large print is read worse with more.
        if (tall < 17 && k < 1) {
            k = min(1f, k * 1.5f)
            pic = full.shrunk(k)
            both = words(pic, "ara+eng")
        }
        if (both.isEmpty()) return both
        val latin = words(pic, "eng")
        if (!Reading.mostlyArabic(both)) return Reading.tidy(Reading.merge(both, latin))
        return Reading.tidy(Reading.numbers(Reading.merge(both, words(pic, "ara")), latin))
    }

    /** Halved first when it gets much smaller, so that thin strokes stay. */
    private fun Bitmap.shrunk(k: Float): Bitmap {
        if (k >= 1f) return this
        val b = if (k <= 0.5f) Bitmap.createScaledBitmap(this, width / 2, height / 2, true) else this
        return Bitmap.createScaledBitmap(b, max(1, (width * k).roundToInt()), max(1, (height * k).roundToInt()), true)
    }

    /** Started readers by language. Starting one takes long, so they stay until no page is left to read. */
    private val readers = HashMap<String, TessBaseAPI>()

    private fun reader(lang: String) = readers.getOrPut(lang) {
        TessBaseAPI().also {
            if (!it.init(home.path, lang, TessBaseAPI.OEM_LSTM_ONLY)) { it.recycle(); error("The reader did not start") }
            it.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        }
    }

    private fun words(b: Bitmap, lang: String): List<Word> {
        val t = reader(lang)
        try {
            t.setImage(b)
            t.utF8Text
            val it = t.resultIterator ?: return emptyList()
            val out = ArrayList<Word>()
            val level = PageIteratorLevel.RIL_WORD
            var line = -1
            it.begin()
            do {
                if (it.isAtBeginningOf(PageIteratorLevel.RIL_TEXTLINE) || line < 0) line++
                val s = Reading.clean(it.getUTF8Text(level) ?: continue)
                val r: Rect = it.getBoundingRect(level)
                if (s.isNotEmpty() && r.width() > 0 && r.height() > 0) out += Word(s, it.confidence(level), r.left / b.width.toFloat(), r.top / b.height.toFloat(), r.right / b.width.toFloat(), r.bottom / b.height.toFloat(), line)
            } while (it.next(level))
            it.delete()
            return out
        } finally {
            t.clear()
        }
    }

    /** The reader wants its language files as real files. */
    private fun unpack(context: Context) {
        val dir = File(home, "tessdata").apply { mkdirs() }
        for (n in context.assets.list("tessdata").orEmpty()) {
            val to = File(dir, n)
            val size = context.assets.open("tessdata/$n").use { it.available().toLong() }
            if (to.length() == size) continue
            val part = File(dir, "$n.part")
            context.assets.open("tessdata/$n").use { i -> part.outputStream().use { i.copyTo(it) } }
            part.renameTo(to)
        }
    }

    /** A page's text whose words stay in their file until someone asks for them. Null when there is none. */
    private fun kept(page: String): PageText? {
        val f = Store.words(page)
        if (!f.exists()) return null
        return runCatching {
            // The place comes first, so the rest need not be read.
            val place = JsonReader(f.reader()).use { r -> r.beginObject(); if (r.nextName() == "place") r.nextString() else JSONObject(f.readText()).getString("place") }
            PageText(place) { parse(f.readText()) }
        }.getOrNull()
    }

    /** Whole or not at all, should the app be stopped in the middle. */
    private fun keep(page: String, text: String) {
        val to = Store.words(page)
        val part = File(to.path + ".part")
        part.writeText(text)
        check(part.renameTo(to))
    }

    private fun write(place: String, words: List<Word>) = JSONObject().put("place", place).put("words", JSONArray(words.map { w ->
        JSONArray().put(w.text).put(w.sure.toDouble()).put(w.l.toDouble()).put(w.t.toDouble()).put(w.r.toDouble()).put(w.b.toDouble()).put(w.line)
    })).toString()

    private fun parse(s: String): List<Word> {
        val a = JSONObject(s).getJSONArray("words")
        return List(a.length()) { i ->
            val w = a.getJSONArray(i)
            fun f(n: Int) = w.getDouble(n).toFloat()
            Word(w.getString(0), f(1), f(2), f(3), f(4), f(5), w.getInt(6))
        }
    }
}
