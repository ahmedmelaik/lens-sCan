package com.lensscan.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lensscan.app.core.Look
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Reading
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Page
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import kotlin.system.measureNanoTime

/** Not a check but a stopwatch: `seed` fills the app with 200 documents, `measure` times the slow parts. Run by tests/bench.sh. */
@RunWith(AndroidJUnit4::class)
class BenchTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext

    @Test
    fun seed() {
        val dir = File(app.filesDir, "pages").apply { mkdirs() }
        val photo = ins.context.assets.open("letter.jpg").use { it.readBytes() }
        val some = "نحيط سيادتكم علما بأنه قد تم استلام طلبكم رقم والخاص بتوريد أجهزة الحاسب الآلي إلى مقر الشركة contract invoice total amount date".split(' ')
        val docs = List(200) { d ->
            Doc(UUID.randomUUID().toString(), "مستند $d", System.currentTimeMillis() - d * 60_000L, false, List(5) { n ->
                val id = UUID.randomUUID().toString()
                val p = Page(id, Quad.FULL, out = "$id.1.jpg")
                if (n < 2) File(dir, p.out).writeBytes(photo)
                File(dir, "$id.words.json").writeText(
                    JSONObject().put("place", p.place).put("words", JSONArray(List(200) { w ->
                        JSONArray().put(some[(w * 7 + n + d) % some.size]).put(91.5).put(0.123456).put(0.1 + w / 10 * 0.02).put(0.234567).put(0.11 + w / 10 * 0.02).put(w / 10)
                    })).toString(),
                )
                p.copy(made = p.wish)
            })
        }
        File(app.filesDir, "documents.json").writeText(Store.write(docs))
    }

    @Test
    fun measure() {
        val out = StringBuilder()
        fun time(name: String, n: Int = 5, block: () -> Unit) {
            val t = List(n) { measureNanoTime(block) / 1e6 }
            out.append("%-34s first %8.1f ms, middle %8.1f ms\n".format(java.util.Locale.US, name, t[0], t.sorted()[n / 2]))
        }
        val docs = Store.docs
        val text = Store.write(docs)
        out.append("${docs.size} documents, ${text.length} characters\n")
        time("write the list") { Store.write(docs) }
        time("read the list") { Store.parse(text) }
        val end = System.currentTimeMillis() + 60_000
        while (docs.any { d -> d.pages.any { Texts.of(it) == null } } && System.currentTimeMillis() < end) Thread.sleep(200)
        val find = Reading.fold("غير موجود")
        time("search") { docs.filter { Reading.fold(it.name).contains(find) || Texts.has(it, find) } }
        val f = File(app.cacheDir, "bench.jpg")
        ins.context.assets.open("arabic.jpg").use { i -> f.outputStream().use { i.copyTo(it) } }
        val p = Page("bench", Quad.FULL)
        f.copyTo(Store.photo("bench"), true)
        time("read a photo") { Photos.read(f, Store.PHOTO)!!.recycle() }
        for (l in listOf(Look.SCAN, Look.SOFT, Look.PHOTO)) time("make a page, $l", 3) { Store.render(p.copy(look = l, hands = true), false, Store.PAGE).recycle() }
        val made = Store.render(p, false, Store.PAGE)
        time("save a page") { Photos.save(made, f, 88) }
        val read = Texts::class.java.getDeclaredMethod("read", Page::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        time("read the words", 3) { read.invoke(Texts, p, false) }
        File(app.getExternalFilesDir(null), "bench.txt").writeText(out.toString())
        android.util.Log.w("Bench", "\n$out")
    }
}
