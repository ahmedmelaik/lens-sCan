package com.lensscan.app

import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.lensscan.app.core.PaperSize
import com.lensscan.app.data.Export
import com.lensscan.app.data.Marks
import com.lensscan.app.data.PdfIn
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.theme.AppStyle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Walks through the app on an emulator with real photos and keeps a picture of every screen. */
@RunWith(AndroidJUnit4::class)
class TourTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext
    private val phone = UiDevice.getInstance(ins)
    private val shots = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }

    private val missing = mutableListOf<String>()

    private fun shot(name: String) { phone.waitForIdle(); Thread.sleep(1200); phone.takeScreenshot(File(shots, "$name.png")) }

    private fun tap(text: String) {
        phone.findObject(By.text("Wait"))?.click()
        val o = phone.wait(Until.findObject(By.text(text)), 8000) ?: phone.wait(Until.findObject(By.desc(text)), 4000)
        // Noted, and the walk goes on, so that one run shows everything that is wrong.
        if (o == null) { missing += text; shot("missing-${missing.size}"); return }
        o.click()
        phone.waitForIdle()
    }

    private fun scroll(from: Float, to: Float) {
        phone.waitForIdle()
        val h = phone.displayHeight
        phone.swipe(phone.displayWidth / 2, (h * from).toInt(), phone.displayWidth / 2, (h * to).toInt(), 30)
        phone.waitForIdle()
        Thread.sleep(800)
    }

    private fun <T> main(block: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(block) }; return r!!.getOrThrow() }

    private fun until(what: String, seconds: Int, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!main(ok)) { assertTrue("took too long: $what", System.currentTimeMillis() < end); Thread.sleep(200) }
    }

    private fun fill(name: String, photos: List<String>, card: Boolean = false): String {
        val id = main { Store.create(name, card) }
        for (p in photos) {
            val f = File(app.cacheDir, p)
            ins.context.assets.open(p).use { i -> f.outputStream().use { i.copyTo(it) } }
            runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { assertNotNull(p, Store.add(app, id, PhotoSource.Local(f))) } }
        }
        until("pages", 90) { Store.doc(id)!!.pages.all { it.ready } }
        return id
    }

    @Test
    fun tour() {
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // The first start on a cold emulator is slow.
        val up = phone.wait(Until.findObject(By.text("تصوير مستند")), 15_000) ?: run {
            phone.findObject(By.text("Wait"))?.click()
            phone.wait(Until.findObject(By.text("تصوير مستند")), 60_000)
        }
        shot("00-start")
        phone.dumpWindowHierarchy(File(shots, "00-start.xml"))
        assertNotNull("the home screen did not come up", up)
        shot("01-empty")

        fill("إيصال المشتريات", listOf("receipt.jpg"))
        fill("استمارة", listOf("form.jpg"))
        val id = fill("ملف العمل", listOf("letter.jpg", "table.jpg", "note.jpg"))
        assertTrue("sheet found in every photo", main { Store.doc(id)!!.pages.all { it.quad != com.lensscan.app.core.Quad.FULL } })
        shot("02-home")

        tap("ملف العمل")
        shot("03-document")
        val first = phone.wait(Until.findObject(By.text("1")), 5000)
        first.click()
        shot("04-page")
        tap("ختم وتوقيع")
        Thread.sleep(3000)
        shot("05-stamp")
        assertEquals(com.lensscan.app.core.Look.INK, main { Store.doc(id)!!.pages[0].look })
        tap("سكانر")
        tap("ضبط")
        shot("06-adjust")
        tap("ضبط")
        tap("تدوير")
        Thread.sleep(3000)
        shot("07-turned")
        main { Store.edit(id, Store.doc(id)!!.pages[0].id) { it.copy(turns = 0) } }
        tap("قص")
        shot("08-crop")
        tap("تلقائي")
        tap("تم")
        shot("09-after-crop")
        phone.pressBack()
        tap("مشاركة PDF")
        shot("10-export")
        phone.pressBack()

        // The file itself, opened by Android's own reader.
        for (q in Quality.entries) for (card in listOf(false, true)) {
            val f = runBlocking { Export.pdf(app, main { Store.doc(id)!! }, "ملف العمل", q, PaperSize.A4, card) }
            assertNotNull(f)
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(if (card) 2 else 3, it.pageCount) }
            f!!.copyTo(File(shots, "$q-$card.pdf"), true)
        }

        words()
        sign()
        pdfs()
        cards()
        phone.pressBack()
        // The older documents are farther down.
        scroll(0.75f, 0.3f)
        tap("ملف العمل")

        // Undo brings a deleted document back.
        tap("حذف المستند")
        assertEquals(null, main { Store.doc(id) })
        tap("تراجع")
        assertNotNull(main { Store.doc(id) })
        val before = main { Store.docs.size }

        phone.executeShellCommand("pm grant ${app.packageName} android.permission.CAMERA")
        tap("تصوير مستند")
        Thread.sleep(6000)
        shot("11-camera")
        main { Settings.chooseAuto(false) }
        tap("التقاط")
        val end = System.currentTimeMillis() + 40_000
        while (main { Store.docs.size } == before && System.currentTimeMillis() < end) Thread.sleep(300)
        Thread.sleep(6000)
        shot("12-camera-taken")
        tap("تم")
        shot("13-new-document")
        phone.pressBack()
        repeat(3) { scroll(0.4f, 0.8f) }

        tap("الإعدادات")
        shot("14-settings")
        for (st in AppStyle.entries) for (dark in listOf(false, true)) {
            if (st.glass && !dark || st == AppStyle.SOFT && !dark) continue
            main { Settings.chooseStyle(st); Settings.chooseMode(if (dark) "dark" else "light") }
            if (st == AppStyle.entries.first()) phone.pressBack()
            shot("15-$st-${if (dark) "dark" else "light"}")
        }
        main { Settings.chooseStyle(AppStyle.SOFT); Settings.chooseMode("light"); Settings.chooseLang(com.lensscan.app.ui.AppLang.EN) }
        shot("16-english")
        // The release build, started after this walk over the same documents, has to read this page again.
        val again = main { Store.docs.first { it.name == "خطاب" }.pages[0].id }
        assertTrue(Store.words(again).delete())
        assertTrue("not on the screen: $missing", missing.isEmpty())
    }

    /** Arabic print is read in the right order, can be found from the home screen and lies in the PDF. */
    private fun words() {
        val id = fill("خطاب", listOf("arabic.jpg"))
        val p = main { Store.doc(id)!!.pages[0] }
        val start = System.currentTimeMillis()
        until("reading", 240) { Store.docs.all { d -> d.pages.all { Texts.of(it) != null } } }
        val text = main { Texts.of(p)!!.text }
        File(shots, "words.txt").writeText("${System.currentTimeMillis() - start} ms for the last of them\n$text\n\n" + main { Store.docs.flatMap { it.pages }.joinToString("\n----\n") { Texts.of(it)!!.text } })
        for (w in listOf("شركة النور", "الشركة", "4521", "15/3/2024", "12500")) assertTrue("$w in: $text", w in text)
        runBlocking { Export.pdf(app, main { Store.doc(id)!! }, "خطاب", Quality.MEDIUM, PaperSize.A4, false) }!!.copyTo(File(shots, "words.pdf"), true)
        phone.pressBack()
        shot("20-home")
        val f = phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
        f.click()
        f.text = "التحرير"
        phone.pressBack()
        shot("21-search")
        phone.findObject(By.clazz("android.widget.EditText")).text = ""
        tap("خطاب")
        tap("1")
        shot("22-tools")
        tap("النص")
        shot("23-text")
        tap("نسخ الكل")
        // Android shows what was copied over the buttons for a few seconds.
        Thread.sleep(9000)
        phone.pressBack()
    }

    /** From the page of the letter: draws a signature, puts it on the page and moves it. */
    private fun sign() {
        tap("توقيع")
        shot("24-sign-empty")
        tap("رسم توقيع")
        val w = phone.displayWidth
        val h = phone.displayHeight
        val dots = listOf(0.2f to 0.55f, 0.3f to 0.35f, 0.36f to 0.6f, 0.45f to 0.4f, 0.5f to 0.58f, 0.6f to 0.42f, 0.66f to 0.56f, 0.85f to 0.45f)
        phone.swipe(dots.map { android.graphics.Point((it.first * w).toInt(), (it.second * h).toInt()) }.toTypedArray(), 8)
        shot("25-pad")
        tap("حفظ التوقيع")
        shot("26-placed")
        phone.drag(w / 2, (h * 0.54f).toInt(), (w * 0.3f).toInt(), (h * 0.6f).toInt(), 20)
        shot("27-moved")
        tap("تم")
        val d = main { Store.docs.first { it.name == "خطاب" } }.id
        until("signing", 60) { Store.doc(d)!!.pages[0].let { it.marks.size == 1 && it.ready } }
        shot("28-signed")
        assertEquals(1, main { Marks.all.size })
        phone.pressBack()
        phone.pressBack()
        tap("توقيعاتي")
        shot("29-marks")
        phone.pressBack()
    }

    /** A file of our own comes back in as pages; one with a password is refused without it. */
    private fun pdfs() {
        val from = main { Store.docs.first { it.name == "خطاب" } }
        val open = runBlocking { Export.pdf(app, from, "a", Quality.BEST, PaperSize.A4, false) }!!.copyTo(File(app.cacheDir, "open.pdf"), true)
        val shut = runBlocking { Export.pdf(app, from, "b", Quality.BEST, PaperSize.A4, false, "سر1234") }!!.copyTo(File(app.cacheDir, "shut.pdf"), true)
        shut.copyTo(File(shots, "locked.pdf"), true)
        val no = runBlocking { runCatching { PdfIn.open(app, Uri.fromFile(shut)) } }
        assertTrue("locked: $no ${no.exceptionOrNull()?.cause}", no.exceptionOrNull() is PdfIn.Locked)
        val id = main { Store.create("من ملف") }
        val n = runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { PdfIn.open(app, Uri.fromFile(open)).use { Store.addPdf(id, it) } } }
        assertEquals(1, n)
        until("pdf page", 60) { Store.doc(id)!!.pages.let { it.size == 1 && it[0].ready } }
        tap("من ملف")
        shot("30-from-pdf")
        tap("مشاركة PDF")
        tap("بكلمة سر")
        shot("31-password")
        phone.pressBack()
        phone.pressBack()
    }

    private fun cards() {
        phone.executeShellCommand("pm grant ${app.packageName} android.permission.CAMERA")
        tap("بطاقة")
        Thread.sleep(5000)
        shot("32-card-camera")
        phone.pressBack()
        fill("بطاقتي", listOf("table.jpg", "note.jpg"), true)
        tap("بطاقتي")
        shot("33-card")
    }
}
