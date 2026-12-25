package com.lensscan.app

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.lensscan.app.core.Look
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Reading
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Export
import com.lensscan.app.data.Page
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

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

    /** The same file times versions with and without small copies. */
    private val thumb = Store::class.java.methods.firstOrNull { it.name == "thumb" }

    /** Waits until the app has nothing left to do in the background. */
    private fun quiet() {
        val end = System.currentTimeMillis() + 90_000
        fun busy() = Store.docs.any { d ->
            d.pages.any { p -> (p.ready && Texts.of(p) == null) || (thumb != null && Store.out(p)?.exists() == true && (thumb.invoke(Store, p) as File) == Store.out(p)) }
        }
        while (busy() && System.currentTimeMillis() < end) Thread.sleep(200)
        Thread.sleep(500)
    }

    /** The longest time the main thread did not answer while [block] ran, in milliseconds. */
    private fun stop(block: () -> Unit): Long {
        val main = Handler(Looper.getMainLooper())
        var most = 0L
        val on = AtomicBoolean(true)
        val watch = thread {
            while (on.get()) {
                val t = System.nanoTime()
                val back = CountDownLatch(1)
                main.post { back.countDown() }
                back.await()
                most = maxOf(most, (System.nanoTime() - t) / 1_000_000)
                Thread.sleep(2)
            }
        }
        block()
        on.set(false)
        watch.join()
        return most
    }

    @Test
    fun measure() {
        val out = StringBuilder()
        // A block that has to wait for something afterwards returns when it was really done.
        fun time(name: String, n: Int = 5, block: () -> Any?) {
            val t = List(n) { val start = System.nanoTime(); val end = block() as? Long; ((end ?: System.nanoTime()) - start) / 1e6 }
            out.append("%-34s first %8.1f ms, middle %8.1f ms\n".format(java.util.Locale.US, name, t[0], t.sorted()[n / 2]))
        }
        val soon = System.currentTimeMillis() + 20_000
        while (Store.docs.isEmpty() && System.currentTimeMillis() < soon) Thread.sleep(50)
        val docs = Store.docs
        val text = Store.write(docs)
        out.append("${docs.size} documents, ${text.length} characters\n")
        time("write the list") { Store.write(docs) }
        time("read the list") { Store.parse(text) }
        val end = System.currentTimeMillis() + 60_000
        while (docs.any { d -> d.pages.any { Texts.of(it) == null } } && System.currentTimeMillis() < end) Thread.sleep(200)
        out.append("words of all pages there after           %8d ms\n".format(java.util.Locale.US, System.currentTimeMillis() - end + 60_000))
        // How long the screen stands still, which is what the user feels.
        time("main thread: rename a document") { ins.runOnMainSync { Store.rename(docs[9].id, "عقد " + System.nanoTime()) } }
        runCatching {
            val phone = UiDevice.getInstance(ins)
            app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            check(phone.wait(Until.hasObject(By.text("تصوير مستند")), 20_000))
            repeat(4) { if (phone.findObject(By.clazz("android.widget.EditText")) == null) { phone.swipe(500, 1500, 500, 1000, 30); Thread.sleep(1500) } }
            for (word in listOf("contract", "invoicez")) {
                val o = phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
                out.append("main thread: longest stop, search %-9s %8d ms\n".format(java.util.Locale.US, word, stop { o.text = word; Thread.sleep(3000) }))
            }
        }.onFailure { out.append("search on the screen: $it\n") }
        quiet()
        val ten = docs[0].copy(pages = List(10) { docs[0].pages[it % 2] })
        for (q in listOf(Quality.BEST, Quality.MEDIUM)) time("PDF of ten pages, $q", 3) { runBlocking { checkNotNull(Export.pdf(app, ten, "bench", q, PaperSize.A4, false)) } }
        time("ten pictures, MEDIUM", 3) { runBlocking { check(Export.pictures(app, ten.pages, "bench", Quality.MEDIUM).size == 10) } }
        quiet()
        val find = Reading.fold("غير موجود")
        time("search") { docs.filter { Reading.fold(it.name).contains(find) || Texts.has(it, find) } }
        val f = File(app.cacheDir, "bench.jpg")
        ins.context.assets.open("arabic.jpg").use { i -> f.outputStream().use { i.copyTo(it) } }
        val p = Page("bench", Quad.FULL)
        f.copyTo(Store.photo("bench"), true)
        time("read a photo") { Photos.read(f, Store.PHOTO)!!.recycle() }
        for (l in listOf(Look.SCAN, Look.SOFT, Look.PHOTO)) time("make a page, $l", 3) { Store.render(p.copy(look = l, hands = true), false, Store.PAGE).recycle() }
        var took = 0L
        time("from a photo to the finished page", 3) {
            runBlocking(Dispatchers.Main) {
                val id = Store.create("bench")
                val page = Store.add(app, id, PhotoSource.Local(f))!!
                while (Store.page(id, page)?.ready != true) delay(5)
            }
            took = System.nanoTime()
            quiet()
            took
        }
        val page = Store.docs.first { it.name == "bench" }.pages[0]
        time("open a page for the list") { Photos.read((thumb?.invoke(Store, page) ?: Store.out(page)) as File, 500)!!.recycle() }
        val made = Store.render(p, false, Store.PAGE)
        time("save a page") { Photos.save(made, f, 88) }
        val read = Texts::class.java.getDeclaredMethod("read", Page::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        time("read the words", 3) { read.invoke(Texts, p, false) }
        File(app.getExternalFilesDir(null), "bench.txt").writeText(out.toString())
        android.util.Log.w("Bench", "\n$out")
    }
}
