package com.lensscan.app

import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.lensscan.app.core.PaperSize
import com.lensscan.app.data.Export
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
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

    private fun <T> main(block: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(block) }; return r!!.getOrThrow() }

    private fun fill(name: String, photos: List<String>): String {
        val id = main { Store.create(name) }
        for (p in photos) {
            val f = File(app.cacheDir, p)
            ins.context.assets.open(p).use { i -> f.outputStream().use { i.copyTo(it) } }
            runBlocking { withContext(kotlinx.coroutines.Dispatchers.Main) { assertNotNull(p, Store.add(app, id, PhotoSource.Local(f))) } }
        }
        val end = System.currentTimeMillis() + 90_000
        while (main { Store.doc(id)!!.pages.any { !it.ready } }) { assertTrue("pages took too long", System.currentTimeMillis() < end); Thread.sleep(200) }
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

        // Undo brings a deleted document back.
        tap("حذف المستند")
        assertEquals(2, main { Store.docs.size })
        tap("تراجع")
        assertEquals(3, main { Store.docs.size })

        phone.executeShellCommand("pm grant ${app.packageName} android.permission.CAMERA")
        tap("تصوير مستند")
        Thread.sleep(6000)
        shot("11-camera")
        main { Settings.chooseAuto(false) }
        tap("التقاط")
        val end = System.currentTimeMillis() + 40_000
        while (main { Store.docs.size } < 4 && System.currentTimeMillis() < end) Thread.sleep(300)
        Thread.sleep(6000)
        shot("12-camera-taken")
        tap("تم")
        shot("13-new-document")
        phone.pressBack()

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
        assertTrue("not on the screen: $missing", missing.isEmpty())
    }
}
