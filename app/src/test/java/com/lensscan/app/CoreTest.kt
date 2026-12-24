package com.lensscan.app

import com.lensscan.app.core.Finder
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pdf
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Reading
import com.lensscan.app.core.Warp
import com.lensscan.app.core.Word
import com.lensscan.app.ui.Steady
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Random

class CoreTest {
    private fun grey(v: Int) = v.coerceIn(0, 255).let { (255 shl 24) or (it shl 16) or (it shl 8) or it }

    /** A lit sheet with lines of text on a darker table, with camera noise and a shadow across it. */
    private fun scene(q: Quad, w: Int = 240, h: Int = 320, table: Int = 90, seed: Long = 1): Frame {
        val r = Random(seed)
        fun inside(x: Float, y: Float) = (0..3).all { i ->
            val j = (i + 1) % 4
            (q.x(j) - q.x(i)) * (y - q.y(i)) - (q.y(j) - q.y(i)) * (x - q.x(i)) > 0
        }
        return Frame(IntArray(w * h) {
            val x = (it % w + 0.5f) / w
            val y = (it / w + 0.5f) / h
            val light = 1f - 0.35f * x
            val v = if (!inside(x, y)) table else if ((y * 40).toInt() % 3 == 0 && ((x * 60).toInt() + (y * 40).toInt()) % 5 != 0 && x > q.x(0) + 0.1f && x < q.x(1) - 0.1f) 70 else 225
            grey((v * light + r.nextGaussian() * 4).toInt())
        }, w, h)
    }

    private val shapes = listOf(
        Quad(listOf(0.15f, 0.12f, 0.86f, 0.10f, 0.90f, 0.88f, 0.10f, 0.90f)),
        Quad(listOf(0.25f, 0.15f, 0.80f, 0.20f, 0.88f, 0.85f, 0.12f, 0.80f)),
        Quad(listOf(0.30f, 0.20f, 0.75f, 0.26f, 0.68f, 0.78f, 0.22f, 0.70f)),
    )

    @Test
    fun findsTheSheet() = shapes.forEachIndexed { i, q ->
        val hit = Finder.find(scene(q, seed = i.toLong()))
        assertNotNull("shape $i", hit)
        assertTrue("shape $i is off by ${hit!!.quad.moved(q)}, score ${hit.score}: ${hit.quad.pts}", hit.quad.moved(q) < 0.02f)
    }

    @Test
    fun seesNoSheetOnAnEmptyTable() {
        val r = Random(3)
        assertNull(Finder.find(Frame(IntArray(240 * 320) { grey(120 + (r.nextGaussian() * 5).toInt()) }, 240, 320)))
    }

    @Test
    fun scannerLookGivesWhitePaperAndDarkText() {
        val flat = Warp.flatten(scene(shapes[0], 900, 1200), shapes[0], 1000)
        for (look in listOf(Look.SCAN, Look.GRAY, Look.BW, Look.INK)) {
            val f = Looks.apply(flat, look)
            val v = f.px.map { it and 255 }
            assertTrue("$look paper", v.count { it > 245 } > v.size * 0.6)
            assertTrue("$look text", v.count { it < 90 } > v.size * 0.08)
        }
    }

    @Test
    fun stampsKeepTheirColour() {
        val f = Frame(IntArray(400 * 400) { if (it / 400 in 180..200 && it % 400 in 100..200) (255 shl 24) or (200 shl 16) or (40 shl 8) or 50 else grey(215) }, 400, 400)
        val p = Looks.apply(f, Look.INK).px[190 * 400 + 150]
        assertTrue((p shr 16 and 255) > (p and 255) + 60)
        assertEquals(255, Looks.apply(f, Look.INK).px[50 * 400 + 50] and 255)
    }

    @Test
    fun threadsOfTheTableAreCutButInkStays() {
        val f = Frame(IntArray(500 * 700) { val x = it % 500; val y = it / 500; grey(if (y < 4 || (x in 200..240 && y < 100)) 40 else 220) }, 500, 700)
        val g = Looks.apply(f, Look.GRAY)
        assertEquals(255, g.px[2 * 500 + 50] and 255)
        assertTrue(g.px[2 * 500 + 220] and 255 < 90)
    }

    @Test
    fun fourQuarterTurnsChangeNothing() {
        val f = Frame(IntArray(12) { it }, 4, 3)
        assertEquals(8, Warp.rotate(f, 1).px[0])
        assertEquals(3, Warp.rotate(f, 1).w)
        var g = f
        repeat(4) { g = Warp.rotate(g, 1) }
        assertArrayEquals(f.px, g.px)
        assertArrayEquals(Warp.rotate(Warp.rotate(f, 1), 1).px, Warp.rotate(f, 2).px)
        assertArrayEquals(f.px, Warp.rotate(Warp.rotate(f, 3), 1).px)
    }

    @Test
    fun crossedCornersAreRefused() {
        assertTrue(Quad.FULL.convex)
        assertFalse(Quad(listOf(0f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)).convex)
    }

    @Test
    fun pdfTableOfPlacesIsRight() {
        val pics = List(3) { i -> Pdf.Pic(100 + i, 160) { ByteArray(50 + i) { 7 } } }
        for (card in listOf(false, true)) {
            val out = ByteArrayOutputStream()
            Pdf.write(Pdf.lay(pics, PaperSize.A4, card), "مستند", out)
            val t = String(out.toByteArray(), Charsets.ISO_8859_1)
            val table = t.substringAfterLast("startxref\n").substringBefore("\n").toInt()
            assertTrue(t.startsWith("xref", table))
            val rows = t.substring(table).lines().drop(3).takeWhile { it.endsWith(" n ") }
            rows.forEachIndexed { i, r -> assertTrue(t.startsWith("${i + 1} 0 obj", r.take(10).toInt())) }
            assertTrue(t.contains("/Count ${if (card) 2 else 3}/"))
        }
    }

    @Test
    fun lockedPdfShowsNothingInTheClear() {
        val word = Word("شركة", 90f, 0.5f, 0.1f, 0.7f, 0.13f, 0)
        fun file(p: String?) = ByteArrayOutputStream().also { Pdf.write(Pdf.lay(listOf(Pdf.Pic(100, 160, listOf(word)) { "PICTURE".toByteArray() }), PaperSize.A4, false), "T", it, p) }.toByteArray().toString(Charsets.ISO_8859_1)
        assertTrue(file(null).let { "PICTURE" in it && "/Encrypt" !in it })
        assertTrue(file("x").let { "PICTURE" !in it && "/Encrypt" in it && "/R 6" in it })
    }

    @Test
    fun inkIsLiftedOffThePaper() {
        val f = Frame(IntArray(300 * 200) { val x = it % 300; val y = it / 300; if (x in 100..180 && y in 60..90) (255 shl 24) or (30 shl 16) or (40 shl 8) or 160 else grey(255) }, 300, 200)
        val g = com.lensscan.app.core.Ink.lift(f)!!
        assertTrue("${g.w} x ${g.h}", g.w in 82..92 && g.h in 32..42)
        assertEquals(0, g.px[0] ushr 24)
        val p = g.px[g.h / 2 * g.w + g.w / 2]
        assertTrue((p ushr 24) > 230 && (p and 255) > (p shr 16 and 255) + 80)
        assertNull(com.lensscan.app.core.Ink.lift(Frame(IntArray(300 * 200) { grey(255) }, 300, 200)))
    }

    @Test
    fun strayLettersTakeTheArabicWord() {
        fun w(t: String, sure: Float, l: Float) = Word(t, sure, l, 0.1f, l + 0.1f, 0.13f, 0)
        val both = listOf(w("يلتزم", 90f, 0.8f), w("ae", 25f, 0.6f), w("الأجهزة", 90f, 0.4f), w("a@b.com", 95f, 0.2f))
        val alone = listOf(w("يلتزم", 90f, 0.8f), w("بتسليم,", 85f, 0.6f), w("الأجهزة", 90f, 0.4f), w("دهء", 30f, 0.2f))
        assertEquals("يلتزم بتسليم، الأجهزة a@b.com", Reading.text(Reading.tidy(Reading.merge(both, alone))))
    }

    @Test
    fun lostDigitsComeBack() {
        fun w(t: String, sure: Float, l: Float, r: Float) = Word(t, sure, l, 0.1f, r, 0.13f, 0)
        val words = listOf(w("0", 94f, 0.8f, 0.9f), w("جنيه", 90f, 0.6f, 0.7f), w("4521", 96f, 0.4f, 0.5f), w("٢٠٢٤", 90f, 0.2f, 0.3f))
        val latin = listOf(w("12500", 95f, 0.8f, 0.9f), w("452", 90f, 0.4f, 0.5f), w("0000", 90f, 0.2f, 0.3f), w("245", 60f, 0.6f, 0.7f))
        assertEquals(listOf("12500", "جنيه", "4521", "٢٠٢٤"), Reading.numbers(words, latin).map { it.text })
    }

    @Test
    fun searchForgivesSpelling() = assertEquals(Reading.fold("الاجهزه الي ١٢ مدرسه"), Reading.fold("الأجهزة إلى 12 مَدْرسة"))

    @Test
    fun nearCardShapesBecomeCards() {
        val q = Quad(listOf(0.1f, 0.3f, 0.9f, 0.3f, 0.9f, 0.69f, 0.1f, 0.69f))
        val f = Warp.flatten(Frame(IntArray(300 * 400), 300, 400), q, 1000, true)
        assertEquals(Warp.CARD, f.w.toDouble() / f.h, 0.01)
    }

    @Test
    fun autoCaptureTakesEachSheetOnce() {
        val s = Steady()
        val a = Finder.Hit(shapes[0], 1f)
        val b = Finder.Hit(shapes[1], 1f)
        var t = 0L
        fun run(h: Finder.Hit?, n: Int) = (1..n).count { t += 100; s.next(h, t) }
        assertEquals(1, run(a, 60))
        assertEquals(1, run(b, 60))
        assertEquals(0, run(null, 10))
        assertEquals(1, run(b, 60))
        assertEquals(0, run(Finder.Hit(shapes[2], 0.6f), 60))
    }
}
