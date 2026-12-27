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
import com.lensscan.app.core.Vault
import com.lensscan.app.data.Backup
import com.lensscan.app.data.Desk
import com.lensscan.app.data.Export
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Marks
import com.lensscan.app.data.PdfEdit
import com.lensscan.app.data.PdfIn
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.data.Tool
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

    /** By what is written on it, or by the name a screen reader says. */
    private fun find(text: String, wait: Long): androidx.test.uiautomator.UiObject2? {
        val end = System.currentTimeMillis() + wait
        while (true) {
            (phone.findObject(By.text(text)) ?: phone.findObject(By.desc(text)))?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(200)
        }
    }

    private fun tap(text: String) {
        fresh()
        phone.findObject(By.text("Wait"))?.click()
        val o = find(text, 12_000)
        // Noted, and the walk goes on, so that one run shows everything that is wrong.
        if (o == null) { missing += text; shot("missing-${missing.size}"); phone.dumpWindowHierarchy(File(shots, "missing-${missing.size}.xml")); return }
        // The screen may be drawn again between finding a key and pressing it.
        try { o.click() } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500); find(text, 5000)!!.click() }
        phone.waitForIdle()
    }

    private fun scroll(from: Float, to: Float) {
        phone.waitForIdle()
        val h = phone.displayHeight
        phone.swipe(phone.displayWidth / 2, (h * from).toInt(), phone.displayWidth / 2, (h * to).toInt(), 30)
        phone.waitForIdle()
        Thread.sleep(800)
    }

    /** What the test sees of the screen can be old after the app changed it from inside. */
    private fun fresh() { phone.waitForIdle(); ins.uiAutomation.serviceInfo = ins.uiAutomation.serviceInfo }

    private fun part(name: String, block: () -> Unit) {
        home()
        runCatching(block).onFailure { missing += "$name: ${it.message} ${it.stackTrace.firstOrNull { t -> "TourTest" in t.className && t.methodName != "until" }}"; runCatching { shot("failed-$name"); phone.dumpWindowHierarchy(File(shots, "failed-$name.xml")) } }
    }

    private fun home() {
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        repeat(6) {
            fresh()
            if (find("تصوير مستند", 1500) != null) return@repeat
            phone.pressBack()
        }
        top()
    }

    /** Scrolls the home screen until the text lies clear of the button at the bottom. */
    private fun reach(text: String) {
        repeat(16) {
            fresh()
            val o = find(text, 1500)
            if (o != null && o.visibleCenter.y < phone.displayHeight * 0.7f) return
            scroll(0.6f, 0.4f)
        }
    }

    private fun open(name: String) { reach(name); tap(name) }

    private fun top() = repeat(8) { scroll(0.4f, 0.8f) }

    /** The less common tools of a page are behind "More". */
    private fun tool(text: String) { tap("المزيد"); tap(text) }

    /** Picks one of the choices of a row. */
    private fun choose(row: String, choice: String) { tap(row); tap(choice) }

    private fun <T> main(block: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(block) }; return r!!.getOrThrow() }

    private fun until(what: String, seconds: Int, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!main(ok)) { assertTrue("took too long: $what", System.currentTimeMillis() < end); Thread.sleep(200) }
    }

    private fun fill(name: String, photos: List<String>, card: Boolean = false, own: Boolean = false): String {
        val id = main { Store.create(name, card, own) }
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
        val up = find("تصوير مستند", 15_000) ?: run {
            phone.findObject(By.text("Wait"))?.click()
            find("تصوير مستند", 60_000)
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
        phone.setOrientationLeft()
        Thread.sleep(3000)
        shot("02-home-sideways")
        phone.setOrientationNatural()
        phone.unfreezeRotation()
        Thread.sleep(2000)

        open("ملف العمل")
        shot("03-document")
        val first = phone.wait(Until.findObject(By.text("1")), 5000)
        first.click()
        shot("04-page")
        // The photo under the finished page, half of it.
        tap("مقارنة بالصورة")
        shot("04-compare")
        tap("مقارنة بالصورة")
        Thread.sleep(1000)
        phone.setOrientationLeft()
        Thread.sleep(3000)
        shot("04-page-sideways")
        phone.setOrientationNatural()
        phone.unfreezeRotation()
        Thread.sleep(2000)
        tap("ختم وتوقيع")
        Thread.sleep(3000)
        shot("05-stamp")
        assertEquals(com.lensscan.app.core.Look.INK, main { Store.doc(id)!!.pages[0].look })
        tap("سكانر")
        tool("ضبط")
        shot("06-adjust")
        tool("ضبط")
        val was = main { Store.doc(id)!!.pages[0].out }
        tap("تدوير")
        // The turn is seen before the new page is made.
        phone.takeScreenshot(File(shots, "07-turning.png"))
        File(shots, "turning.txt").writeText("still the old picture: ${main { Store.doc(id)!!.pages[0].out == was }}")
        Thread.sleep(3000)
        shot("07-turned")
        main { Store.edit(id, Store.doc(id)!!.pages[0].id) { it.copy(turns = 0) } }
        tap("قص")
        shot("08-crop")
        tap("تلقائي")
        tap("تم")
        shot("09-after-crop")
        tap("تمّت الصفحة")
        tap("مشاركة وحفظ")
        shot("10-export")
        phone.pressBack()
        shares(id)

        // The file itself, opened by Android's own reader.
        for (q in Quality.entries) for (card in listOf(false, true)) {
            val f = runBlocking { Export.pdf(app, main { Store.doc(id)!! }, "ملف العمل", q, PaperSize.A4, card) }
            assertNotNull(f)
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(if (card) 2 else 3, it.pageCount) }
            f!!.copyTo(File(shots, "$q-$card.pdf"), true)
        }

        // Each part starts at home, and one that fails does not keep the others from running.
        part("words") { words(); sign() }
        part("pdfs") { pdfs() }
        part("cards") { cards() }
        part("book") { book() }
        part("folders") { folders() }
        part("backup") { backup() }
        part("backup by hand") { backupByHand() }
        part("names") { names() }
        part("merge") { merge() }
        part("tools") { tools() }
        part("tools by hand") { toolsByHand() }
        part("edit") { edit() }
        part("screen") { screen() }
        part("camera modes") { cameraModes() }
        part("broken") { broken() }
        home()
        // The older documents are farther down.
        open("ملف العمل")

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
        top()

        tap("الإعدادات")
        shot("14-settings")
        main { Settings.chooseMode("dark") }
        shot("15-settings-dark")
        phone.pressBack()
        shot("15-home-dark")
        open("ملف العمل")
        shot("15-document-dark")
        tap("1")
        Thread.sleep(3000)
        shot("15-page-dark")
        tap("مشاركة وحفظ")
        shot("15-export-dark")
        repeat(3) { phone.pressBack(); phone.waitForIdle() }
        main { Settings.chooseMode("light"); Settings.chooseLang(com.lensscan.app.ui.AppLang.EN) }
        top()
        shot("16-english")
        // The release build, started after this walk over the same documents, has to read this page again.
        val again = main { Store.docs.first { it.name == "خطاب" }.pages[0].id }
        assertTrue(Store.words(again).delete())
        assertTrue("not on the screen: $missing", missing.isEmpty())
    }

    /** Some pages or all, as pictures of their own or in one, into the gallery. */
    private fun shares(id: String) {
        fun saved() = app.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("%Naskh%"), null)!!.use { it.count }
        val before = saved()
        tap("مشاركة وحفظ")
        tap("صور")
        tap("صفحة 2")
        shot("10-some")
        choose("شكل الصور", "كلها في صورة واحدة")
        shot("10-joined")
        tap("حفظ في المعرض")
        until("one picture in the gallery", 40) { saved() == before + 1 }
        Thread.sleep(1500)
        shot("10-saved")
        phone.pressBack()
        tap("مشاركة وحفظ")
        tap("صور")
        tap("حفظ في المعرض")
        until("each page in the gallery", 40) { saved() == before + 4 }
        assertNotNull("the copy is out", find("خرجت النسخة", 8000))
        phone.pressBack()
        tap("1")
        tap("مشاركة وحفظ")
        shot("10-one-page")
        tap("حفظ في المعرض")
        until("a single page in the gallery", 40) { saved() == before + 5 }
        find("خرجت النسخة", 8000)
        phone.pressBack()
        phone.pressBack()
        Thread.sleep(4000)
        val pages = main { Store.doc(id)!!.pages }
        for ((n, card) in listOf("column" to false, "card" to true)) {
            val f = runBlocking { Export.pictures(app, pages, n, Quality.MEDIUM, "نسخة", true, card) }
            assertEquals(1, f.size)
            f[0].copyTo(File(shots, "$n.jpg"), true)
        }
        assertEquals(2, runBlocking { Export.pictures(app, pages.take(2), "two", Quality.SMALL) }.size)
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
        home()
        shot("20-home")
        tap("بحث")
        val f = phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
        f.click()
        f.text = "التحرير"
        phone.pressBack()
        shot("21-search")
        tap("إغلاق البحث")
        open("خطاب")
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
        phone.waitForIdle()
        top()
        tap("أدوات PDF")
        reach("توقيعاتي")
        tap("توقيعاتي")
        shot("29-marks")
        phone.pressBack()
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
        open("من ملف")
        shot("30-from-pdf")
        tap("مشاركة وحفظ")
        choose("كلمة سر", "بكلمة سر")
        shot("31-password")
        phone.pressBack()
        phone.pressBack()
    }

    private fun cards() {
        phone.executeShellCommand("pm grant ${app.packageName} android.permission.CAMERA")
        top()
        tap("بطاقة")
        Thread.sleep(5000)
        shot("32-card-camera")
        phone.pressBack()
        fill("بطاقتي", listOf("table.jpg", "note.jpg"), true)
        open("بطاقتي")
        shot("33-card")
    }

    /** An open book becomes two flat pages; one of them is written on, and what is hidden there is gone from its text too. */
    private fun book() {
        fill("ورقة بيد وظل", listOf("hands.jpg")).let { id -> Store.out(main { Store.doc(id)!!.pages[0] })!!.copyTo(File(shots, "hands.jpg"), true) }
        val id = fill("صفحات الكتاب", listOf("book.jpg"))
        open("صفحات الكتاب")
        tap("1")
        tool("تقسيم")
        until("splitting", 60) { Store.doc(id)!!.pages.let { p -> p.size == 2 && p.all { it.ready } } }
        shot("40-split")
        for (i in 0..1) Store.out(main { Store.doc(id)!!.pages[i] })!!.copyTo(File(shots, "book-$i.jpg"), true)
        until("reading the book", 200) { Store.doc(id)!!.pages.all { Texts.of(it) != null } }
        val before = main { Texts.of(Store.doc(id)!!.pages[0])!!.words.size }
        assertTrue("words in the book: $before", before > 40)
        tool("ضبط")
        shot("41-adjust")
        tool("ضبط")
        tool("كتابة")
        assertNotNull("the page to write on", find("الصفحة", 30_000))
        shot("42-draw")
        val w = phone.displayWidth
        val h = phone.displayHeight
        phone.swipe((w * 0.75f).toInt(), (h * 0.3f).toInt(), (w * 0.35f).toInt(), (h * 0.3f).toInt(), 30)
        tap("إخفاء")
        phone.swipe((w * 0.3f).toInt(), (h * 0.4f).toInt(), (w * 0.75f).toInt(), (h * 0.47f).toInt(), 30)
        shot("43-drawn")
        tap("تم")
        val hit = main { Store.doc(id)!!.pages.indexOfFirst { it.traces.isNotEmpty() } }
        assertTrue("nothing was drawn", hit >= 0)
        assertEquals(2, main { Store.doc(id)!!.pages[hit].traces.size })
        until("drawing", 60) { Store.doc(id)!!.pages[hit].ready }
        shot("44-hidden")
        val after = main { Texts.of(Store.doc(id)!!.pages[hit])!! }
        File(shots, "hidden.txt").writeText("$before words before, ${after.words.size} after\n${after.text}")
        assertTrue("$before -> ${after.words.size}", after.words.size < before)
        val d = main { Store.doc(id)!! }
        runBlocking { Export.word(app, d.pages, "كتاب") }!!.copyTo(File(shots, "book.docx"), true)
        runBlocking { Export.pdf(app, d, "كتاب", Quality.BEST, PaperSize.A4, false, null, "نسخة للبنك فقط") }!!.copyTo(File(shots, "book.pdf"), true)
        tap("النص")
        shot("45-text-word")
        repeat(3) { phone.pressBack(); phone.waitForIdle() }
        top()
    }

    /** A folder is made, locked with the phone's own lock, closed and opened again. */
    private fun folders() {
        phone.executeShellCommand("locksettings set-pin 1234")
        val id = main { Store.docs.first { it.name == "ورقة بيد وظل" }.id }
        reach("مجلد جديد")
        shot("50-chips")
        tap("مجلد جديد")
        phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000).text = "أوراق خاصة"
        tap("إنشاء")
        assertEquals(1, main { Folders.all.size })
        main { Store.change(id) { it.copy(folder = Folders.all[0].id) } }
        shot("51-folder")
        tap("قفل المجلد بالبصمة")
        pin()
        until("locking", 20) { Folders.all[0].locked && Folders.open.size == 1 }
        // As after a minute away.
        main { Folders.current = ""; Folders.close() }
        shot("52-locked")
        assertTrue(!phone.hasObject(By.text("ورقة بيد وظل")))
        tap("أوراق خاصة")
        pin()
        until("unlocking", 20) { Folders.open.size == 1 }
        reach("ورقة بيد وظل")
        assertTrue(phone.hasObject(By.text("ورقة بيد وظل")))
        open("ورقة بيد وظل")
        main { Folders.close() }
        phone.waitForIdle()
        assertTrue("cover over an open document", phone.wait(Until.hasObject(By.text("هذا المجلد مقفل")), 5000))
        phone.pressBack()
        shot("53-closed-folder")
        main { Folders.lock(Folders.all[0].id, false); Folders.current = "" }
        phone.executeShellCommand("locksettings clear --old 1234")
    }

    private fun pin() {
        Thread.sleep(2500)
        phone.executeShellCommand("input text 1234")
        Thread.sleep(800)
        phone.executeShellCommand("input keyevent 66")
        phone.waitForIdle()
    }

    /** Everything goes to one file, one document is wiped from the phone, and comes back whole. */
    private fun backup() {
        val zip = File(app.cacheDir, "all.zip")
        assertTrue(runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { Backup.save(app, Uri.fromFile(zip)) } })
        val d = main { Store.docs.first { it.name == "صفحات الكتاب" } }
        main { Store.delete(d.id) }
        d.pages.forEach { p -> Store.kept(p).forEach { File(Store.files, it).delete() } }
        val r = runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { Backup.load(app, Uri.fromFile(zip)) } }
        assertEquals(1, r?.first)
        until("restoring", 60) { Store.doc(d.id)!!.pages.let { p -> p.size == 2 && p.all { it.ready } } }
        val back = main { Store.doc(d.id)!! }
        assertEquals(d.pages.map { it.traces }, back.pages.map { it.traces })
        until("restored words", 20) { back.pages.all { Texts.of(it) != null } }
        // The same with a password.
        val shut = File(app.cacheDir, "all.naskh")
        val start = System.currentTimeMillis()
        assertTrue(runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { Backup.save(app, Uri.fromFile(shut), "سر طويل 9") } })
        val took = System.currentTimeMillis() - start
        fun load(p: String?) = runCatching { runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { Backup.load(app, Uri.fromFile(shut), p) } } }
        assertTrue(load(null).exceptionOrNull() is Backup.Locked)
        assertTrue(load("سر طويل 8").exceptionOrNull() is Vault.Wrong)
        main { Store.delete(d.id) }
        d.pages.forEach { p -> Store.kept(p).forEach { File(Store.files, it).delete() } }
        assertEquals(1, load("سر طويل 9").getOrThrow()?.first)
        until("restoring from the closed file", 60) { Store.doc(d.id)!!.pages.let { p -> p.size == 2 && p.all { it.ready } } }
        File(shots, "closed.txt").writeText("$took ms, ${shut.length()} bytes, ${zip.length()} open")
        // Cut short: nothing may come from it.
        java.io.RandomAccessFile(shut, "rw").use { it.setLength(it.length() - 70_000) }
        assertEquals(null, load("سر طويل 9").getOrThrow())
        val bad = File(app.cacheDir, "bad.zip").apply { writeText("no zip") }
        assertEquals(null, runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { Backup.load(app, Uri.fromFile(bad)) } })
        File(shots, "backup.txt").writeText("${zip.length()} bytes for ${main { Store.docs.size }} documents")
    }

    private fun type(text: String) { fresh(); phone.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000).text = text; phone.waitForIdle() }

    /** Through Android's own file screens, as the user does it. */
    private fun backupByHand() {
        tap("الإعدادات")
        reach("حفظ نسخة")
        tap("حفظ نسخة")
        type("سر طويل 9")
        shot("60-backup")
        tap("حفظ")
        val save = phone.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("(?i)save"))), 10_000)
        shot("61-picker")
        save.click()
        assertTrue("saved", phone.wait(Until.hasObject(By.text("حُفظت النسخة الاحتياطية")), 60_000))
        shot("62-backup-saved")
        tap("استرجاع")
        val file = phone.wait(Until.findObject(By.textStartsWith("Naskh 20")), 10_000)
        shot("63-open")
        file.click()
        assertTrue("asks for the password", phone.wait(Until.hasObject(By.text("كلمة سر النسخة")), 15_000))
        type("سر طويل 9")
        shot("64-backup-password")
        tap("استرجاع")
        assertTrue("restored", phone.wait(Until.hasObject(By.text("كل ما في النسخة موجود هنا بالفعل")), 60_000))
    }

    /** A new document is called after its text, until the user chooses a name. */
    private fun names() {
        val id = fill("مستند 25 ديسمبر", listOf("arabic.jpg"), own = true)
        until("naming", 120) { Store.doc(id)!!.name == "شركة النور للتجارة والتوريدات" }
        val plain = fill("مستند بلا عنوان", listOf("note.jpg"), own = true)
        until("reading the note", 120) { Texts.of(Store.doc(plain)!!.pages[0]) != null }
        File(shots, "names.txt").writeText(main { Store.docs.joinToString("\n") { d -> d.name + ": " + Texts.ideas(d).joinToString { "${it.text} (${it.score}, ${it.good})" } } })
        top()
        shot("65-named")
        open("شركة النور للتجارة والتوريدات")
        tap("تغيير الاسم")
        type("اسمي")
        shot("66-ideas")
        tap("حفظ")
        until("renaming", 10) { Store.doc(id)!!.let { it.name == "اسمي" && it.plain.isEmpty() } }
        main { Store.edit(id, Store.doc(id)!!.pages[0].id) { it.copy(light = 5) } }
        until("making again", 60) { Store.doc(id)!!.pages[0].ready }
        assertEquals("اسمي", main { Store.doc(id)!!.name })
    }

    /** Two documents become one and come apart again; copies leave the first ones alone. */
    private fun merge() {
        val b = fill("الثاني", listOf("note.jpg", "letter.jpg"))
        val a = fill("الأول", listOf("table.jpg"))
        val pages = main { Store.doc(b)!!.pages.map { it.id } }
        reach("الأول")
        phone.findObject(By.text("الأول")).longClick()
        shot("70-menu")
        tap("دمج مع مستندات أخرى")
        tap("الثاني")
        shot("71-merge")
        tap("دمج")
        until("merging", 20) { Store.doc(b) == null && Store.doc(a)!!.pages.size == 3 }
        assertEquals(pages, main { Store.doc(a)!!.pages.drop(1).map { it.id } })
        shot("72-merged")
        tap("تراجع")
        until("undoing", 20) { Store.doc(b)?.pages?.map { it.id } == pages && Store.doc(a)!!.pages.size == 1 }
        fun <T> on(block: suspend () -> T): T = runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { block() } }
        assertNotNull(on { Store.merge(a, listOf(b), true) })
        until("copying", 30) { Store.doc(a)!!.pages.let { p -> p.size == 3 && p.all { it.ready } } }
        assertEquals(pages, main { Store.doc(b)!!.pages.map { it.id } })
        assertTrue(main { Store.doc(a)!!.pages.all { Store.out(it)!!.exists() && Store.photo(it.id).exists() && it.id !in pages } })

        home()
        open("الأول")
        tap("تقسيم المستند")
        tap("صفحة 2")
        shot("73-split")
        val n = main { Store.docs.size }
        tap("إنشاء مستند جديد")
        until("splitting off", 20) { Store.docs.size == n + 1 && Store.doc(a)!!.pages.size == 2 }
        shot("74-split-done")
        val before = main { Store.docs.map { it.id }.toSet() }
        val undo = on { Store.part(a, single(a), "", false) }
        assertNotNull(undo)
        assertEquals(null, main { Store.doc(a) })
        assertEquals(2, main { Store.docs.count { it.id !in before } })
        main { undo!!() }
        assertEquals(before, main { Store.docs.map { it.id }.toSet() })
        assertEquals(2, main { Store.doc(a)!!.pages.size })
    }

    private fun <T> on(block: suspend () -> T): T = runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { block() } }

    private fun pages(f: File) = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount }

    /** Every tool makes a file that opens, from a file with a page in Arabic and two in English. */
    private fun tools() {
        val doc = fill("ملف الأدوات", listOf("arabic.jpg", "table.jpg", "letter.jpg"))
        until("reading", 240) { Store.doc(doc)!!.pages.all { Texts.of(it) != null } }
        val id = on { Desk.take(app, Store.doc(doc)!!) }!!
        val src = Desk.file(app, id)!!
        val times = StringBuilder()
        fun run(t: Tool, o: Desk.Order, ids: List<String> = listOf(id)): List<File> {
            val start = System.currentTimeMillis()
            val out = on { Desk.run(app, t, ids, "out-$t", o) }
            times.append("$t: ${System.currentTimeMillis() - start} ms, ${out.map { it.length() }}\n")
            assertTrue("$t", out.isNotEmpty() && out.all { it.length() > 500 })
            // Later tools clear the folder.
            return out.map { f -> f.copyTo(File(shots, "tool-" + f.name), true) }
        }
        val all = Desk.Order(listOf(0, 1, 2))
        for (t in listOf(Tool.WORD, Tool.EXCEL, Tool.SLIDES)) run(t, all)
        assertEquals(3, run(Tool.PICTURES, all).size)
        assertEquals(1, run(Tool.LONG, all).size)
        assertEquals(3, pages(run(Tool.WATER, Desk.Order(all.pages, text = "نسخة للبنك فقط"))[0]))
        assertEquals(6, pages(run(Tool.MERGE, all, listOf(id, id))[0]))
        assertEquals(1, pages(run(Tool.EXTRACT, Desk.Order(listOf(1)))[0]))
        assertEquals(2, pages(run(Tool.ORDER, Desk.Order(listOf(2, 0), mapOf(0 to 1)))[0]))
        val small = run(Tool.SHRINK, Desk.Order(all.pages, quality = Quality.SMALL))[0]
        assertEquals(3, pages(small))
        assertTrue("${src.length()} -> ${small.length()}", small.length() < src.length())
        val shut = run(Tool.LOCK, Desk.Order(all.pages, text = "abc 123"))[0]
        assertTrue(on { runCatching { Desk.take(app, Uri.fromFile(shut)) } }.exceptionOrNull() is PdfIn.Locked)
        assertTrue(on { runCatching { Desk.take(app, Uri.fromFile(shut), "wrong") } }.exceptionOrNull() is PdfIn.Locked)
        assertEquals(3, pages(Desk.file(app, on { Desk.take(app, Uri.fromFile(shut), "abc 123") })!!))
        val hidden = on { Texts.of(Store.doc(doc)!!.pages[0]) }!!.text
        // What is hidden in a PDF of ours is found again by the reader for other people's files.
        val back = PdfIn.of(src).use { p -> runBlocking { p.words(0) } }
        File(shots, "tools.txt").writeText("$times\n$hidden\n----\n${back?.joinToString(" ") { it.text }}")
        assertTrue("arabic in the file: ${back?.map { it.text }}", back != null && back.any { it.text == "الشركة" })
        assertTrue(PdfEdit.isLocked(shut))
    }

    private fun toolsByHand() {
        tap("أدوات PDF")
        shot("80-tools")
        tap("استخراج صفحات")
        shot("80-source")
        reach("ملف الأدوات")
        tap("ملف الأدوات")
        assertNotNull("the pages show", find("صفحة 2", 40_000))
        tap("صفحة 2")
        shot("81-extract")
        tap("إخراج الملف")
        assertNotNull("the file is out", find("حفظ في الهاتف", 40_000))
        shot("82-out")
        phone.pressBack()
        phone.pressBack()
        tap("ترتيب الصفحات")
        reach("ملف الأدوات")
        tap("ملف الأدوات")
        assertNotNull(find("صفحة 2", 40_000))
        tap("أخّرها")
        tap("تدوير")
        shot("83-order")
        phone.pressBack()
        tap("قفل بكلمة سر")
        reach("ملف الأدوات")
        tap("ملف الأدوات")
        assertNotNull(find("صفحة 2", 40_000))
        shot("84-lock")
        phone.pressBack()
        phone.pressBack()
        phone.pressBack()
    }

    /** Printed words are changed on the page and in its text; new text is added. */
    private fun edit() {
        val id = main { Store.docs.first { it.name == "ملف الأدوات" }.id }
        val p = main { Store.doc(id)!!.pages[0] }
        val word = main { Texts.of(p)!! }.words.first { it.text == "الشركة" }
        open("ملف الأدوات")
        tap("أدوات PDF")
        tap("تعديل الكلام")
        assertNotNull(find("تعديل هذه الصفحة", 40_000))
        shot("85-choose-page")
        tap("تعديل هذه الصفحة")
        assertNotNull("the page to edit", find("الصفحة", 30_000))
        fresh()
        shot("86-edit")
        val board = phone.wait(Until.findObject(By.desc("الصفحة")), 10_000).visibleBounds
        val size = main { Store.doc(id)!!.pages[0] }.let { android.graphics.BitmapFactory.decodeFile(Store.out(it)!!.path) }
        val edge = 36 * app.resources.displayMetrics.density
        val k = minOf((board.width() - edge) / size.width, (board.height() - edge) / size.height)
        phone.click((board.exactCenterX() + ((word.l + word.r) / 2 - 0.5f) * size.width * k).toInt(), (board.exactCenterY() + ((word.t + word.b) / 2 - 0.5f) * size.height * k).toInt())
        assertNotNull("asks for the new words", find("تغيير الكلام", 8000))
        shot("87-change")
        type("المؤسسة الجديدة")
        tap("وضع")
        Thread.sleep(2500)
        shot("88-changed")
        tap("إضافة كلام")
        type("تمت المراجعة\nReviewed")
        shot("88-add")
        tap("وضع")
        Thread.sleep(2500)
        shot("89-added")
        tap("تم")
        until("saving", 60) { Store.doc(id)!!.pages[0].let { it.marks.size == 2 && it.traces.size == 1 && it.ready } }
        Store.out(main { Store.doc(id)!!.pages[0] })!!.copyTo(File(shots, "edited.jpg"), true)
        val text = main { Texts.of(Store.doc(id)!!.pages[0])!!.text }
        File(shots, "edited.txt").writeText(text)
        assertTrue(text, "المؤسسة الجديدة" in text && "تمت المراجعة" in text)
        phone.pressBack()
        phone.pressBack()
    }

    private fun screen() {
        val id = main { Store.create("شاشة الكمبيوتر") }
        val f = File(app.cacheDir, "screen.jpg")
        ins.context.assets.open("screen.jpg").use { i -> f.outputStream().use { i.copyTo(it) } }
        on { assertNotNull(Store.add(app, id, PhotoSource.Local(f), look = com.lensscan.app.core.Look.SCREEN)) }
        until("screen", 90) { Store.doc(id)!!.pages[0].ready }
        Store.out(main { Store.doc(id)!!.pages[0] })!!.copyTo(File(shots, "screen.jpg"), true)
        until("reading the screen", 120) { Texts.of(Store.doc(id)!!.pages[0]) != null }
        File(shots, "screen.txt").writeText(main { Texts.of(Store.doc(id)!!.pages[0])!!.text })
        open("شاشة الكمبيوتر")
        tap("1")
        shot("90-screen")
    }

    /** Taking a photo, opening it from the camera, and the text mode that goes straight to the words. */
    private fun cameraModes() {
        phone.executeShellCommand("pm grant ${app.packageName} android.permission.CAMERA")
        main { Settings.chooseAuto(false) }
        val n = main { Store.docs.size }
        tap("تصوير مستند")
        Thread.sleep(6000)
        tap("شاشة")
        shot("91-camera-screen")
        tap("التقاط")
        until("the photo", 60) { Store.docs.size == n + 1 }
        Thread.sleep(3000)
        tap("فتح آخر صفحة")
        assertNotNull("the page with its filters", find("مشاركة وحفظ", 15_000))
        shot("92-from-camera")
        phone.pressBack()
        assertNotNull("back in the camera", find("التقاط", 10_000))
        phone.pressBack()
        home()
        tap("نص بالكاميرا")
        Thread.sleep(6000)
        shot("93-camera-text")
        tap("التقاط")
        // The room the emulator shows has nothing printed in it.
        assertNotNull("the text", find("لم يظهر نص مطبوع واضح في الصفحة. خط اليد لا يُقرأ.", 60_000) ?: find("نسخ الكل", 1000))
        shot("94-text")
        main { Settings.chooseAuto(true) }
    }

    /** A page whose photo cannot be read must not wait for ever, and the user is told. */
    private fun broken() {
        val id = main { Store.create("صفحة تالفة").also { d -> Store.change(d) { it.copy(pages = listOf(com.lensscan.app.data.Page("missing", com.lensscan.app.core.Quad.FULL))) }; Store.editAll(d) { it } } }
        until("giving up", 20) { Store.broken(Store.doc(id)!!.pages[0]) }
        assertNotNull(phone.wait(Until.findObject(By.textContains("تعذّر تجهيز")), 5000))
        shot("90-broken")
        main { Store.delete(id) }
    }

    private fun single(doc: String) = Store.doc(doc)!!.pages.map { listOf(it.id) }
}
