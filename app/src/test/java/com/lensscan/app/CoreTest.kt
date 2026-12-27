package com.lensscan.app

import com.lensscan.app.core.Finder
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Grid
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pdf
import com.lensscan.app.core.Pptx
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Reading
import com.lensscan.app.core.Tip
import com.lensscan.app.core.Titles
import com.lensscan.app.core.Trace
import com.lensscan.app.core.Vault
import com.lensscan.app.core.Warp
import com.lensscan.app.core.Word
import com.lensscan.app.core.Xlsx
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
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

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

    private fun page(w: Int, h: Int, at: (Int, Int) -> Int) = Frame(IntArray(w * h) { at(it % w, it / w) }, w, h)

    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun fingersBecomePaperAndStampsStay() {
        // A finger from the left, a square stamp of the same colour in the middle.
        val f = page(900, 1200) { x, y -> if ((x < 110 && y in 500..590) || (x in 400..500 && y in 700..800)) rgb(205, 150, 120) else rgb(232, 228, 220) }
        fun red(p: Int) = (p shr 16 and 255) - (p and 255)
        val with = com.lensscan.app.core.Looks.apply(f, com.lensscan.app.core.Look.SCAN)
        val without = com.lensscan.app.core.Looks.apply(f, com.lensscan.app.core.Look.SCAN, hands = false)
        val finger = 545 * 900 + 50
        val stamp = 750 * 900 + 405
        assertTrue(red(with.px[finger]) < 6 && (with.px[finger] and 255) > 245)
        assertTrue(red(without.px[finger]) > 30 || (without.px[finger] and 255) < 230)
        assertEquals(without.px[stamp], with.px[stamp])
    }

    @Test
    fun softShadowGoes() {
        // Half dark on the right, fading over some 40 points.
        val f = page(1000, 1400) { x, _ -> (220 - 110 * ((x - 480) / 40f).coerceIn(0f, 1f)).toInt().let { rgb(it, it, it) } }
        val g = com.lensscan.app.core.Looks.apply(f, com.lensscan.app.core.Look.SCAN)
        val darkest = (0 until 1000).minOf { g.px[700 * 1000 + it] and 255 }
        assertTrue("$darkest", darkest > 225)
    }

    @Test
    fun bookPartsAtItsFoldAndLinesGetStraight() {
        val spread = page(1000, 700) { x, _ -> val d = kotlin.math.abs(x - 530); grey(if (d < 25) 90 + d * 5 else 225) }
        val (l, r) = com.lensscan.app.core.Book.split(spread, Quad.FULL)
        assertEquals(0.53f, l.x(1), 0.02f)
        assertEquals(l.x(1), r.x(0), 0f)
        assertEquals(1f, r.x(1), 0f)

        // Lines that sink towards the right edge, as beside a spine.
        fun sink(x: Int, y: Int) = (y - 500) * 0.0f + 22f * (x / 700f) * (x / 700f) * (x / 700f)
        val bent = page(700, 1000) { x, y -> val v = y - sink(x, y); if (x in 60..640 && v in 80f..920f && v % 40 < 12 && (x / 7) % 3 != 0) grey(40) else grey(240) }
        fun low(f: Frame, x: Int) = (0 until f.h).first { y -> (0..20).any { f.px[y * f.w + x + it] and 255 < 120 } }
        assertTrue(low(bent, 600) - low(bent, 80) > 10)
        val flat = com.lensscan.app.core.Book.flat(bent)
        assertTrue("${low(flat, 600)} ${low(flat, 80)}", kotlin.math.abs(low(flat, 600) - low(flat, 80)) <= 3)
        val white = page(700, 1000) { _, _ -> grey(240) }
        assertTrue(com.lensscan.app.core.Book.flat(white) === white)
    }

    @Test
    fun hiddenWordsAreGoneAndBoxesFollowThePage() {
        val words = listOf(Word("الرقم", 90f, 0.6f, 0.1f, 0.7f, 0.13f, 0), Word("29801011234567", 90f, 0.3f, 0.1f, 0.55f, 0.13f, 0), Word("باق", 90f, 0.6f, 0.5f, 0.7f, 0.53f, 1))
        val box = Trace(Tip.HIDE, 0, 0f, 0.7f, listOf(0.56f, 0.135f, 0.29f, 0.09f))
        assertEquals(listOf("الرقم", "باق"), Trace.left(words, listOf(box)).map { it.text })
        val rub = Trace(Tip.ERASER, 0, 0.05f, 0.7f, listOf(0.55f, 0.515f, 0.75f, 0.515f))
        assertEquals(listOf("الرقم", "29801011234567"), Trace.left(words, listOf(rub)).map { it.text })
        assertEquals(words.size, Trace.left(words, listOf(rub.copy(tip = Tip.MARKER))).size)
        val round = (1..4).fold(box) { t, _ -> t.turned() }
        round.pts.zip(box.pts).forEach { (a, b) -> assertEquals(b, a, 1e-5f) }
        // After a tighter crop the box still covers the same spot of the photo.
        val to = Quad(listOf(0.1f, 0.05f, 0.9f, 0.08f, 0.95f, 0.9f, 0.05f, 0.95f))
        val new = box.moved(Quad.FULL, to)
        val (l, t, r, b) = new.box
        for ((u, v) in listOf(0.3f to 0.1f, 0.55f to 0.13f)) { val (x, y) = Warp.back(to, u, v); assertTrue(x in l..r && y in t..b) }
    }

    @Test
    fun wordFileJoinsLinesAndKeepsDirection() {
        fun line(n: Int, t: Float, from: Float, vararg s: String) = s.mapIndexed { i, x -> Word(x, 90f, 0.8f - i * (0.8f - from) / s.size, t, 0.9f - i * (0.8f - from) / s.size, t + 0.02f, n) }
        val page = line(0, 0.1f, 0.05f, "يلتزم", "الطرف", "الأول", "بتسليم", "<الأجهزة>") + line(1, 0.13f, 0.5f, "بحالة", "جيدة") + line(2, 0.2f, 0.4f, "المدير", "Smith")
        val out = ByteArrayOutputStream().also { com.lensscan.app.core.Docx.write(listOf(page, emptyList(), page), "عنوان & اختبار", it) }.toByteArray()
        java.io.File(System.getProperty("java.io.tmpdir"), "try.docx").writeBytes(out)
        val pars = com.lensscan.app.core.Docx.paragraphs(page)
        assertEquals(listOf(2, 1), pars.map { it.lines.size })
        assertTrue(pars.all { it.arabic })
        val z = java.util.zip.ZipInputStream(out.inputStream())
        var body = ""
        while (true) { val e = z.nextEntry ?: break; if (e.name == "word/document.xml") body = z.readBytes().decodeToString() }
        assertTrue("&lt;الأجهزة&gt;" in body && "<w:bidi/>" in body)
        assertEquals(1, Regex("w:type=\"page\"").findAll(body).count())
    }

    private fun lines(vararg l: Pair<String, Float>): List<Word> {
        var y = 0.05f
        return l.flatMapIndexed { n, (t, h) -> t.split(' ').mapIndexed { i, w -> Word(w, 90f, 0.9f - i * 0.05f, y, 0.94f - i * 0.05f, y + h, n) }.also { y += h * 2 } }
    }

    @Test
    fun papersGetNamesFromTheirText() {
        fun best(vararg l: Pair<String, Float>) = Titles.ideas(lines(*l)).firstOrNull()?.takeIf { it.good }?.text
        val small = 0.012f
        val body = "نحيط سيادتكم علمًا بأنه قد تم استلام طلبكم رقم 4521 بتاريخ أمس" to small
        assertEquals("شركة النور للتجارة والتوريدات", best("بسم الله الرحمن الرحيم" to small, "السادة شركة النور للتجارة والتوريدات، تحية طيبة وبعد،" to small, body, body, body))
        assertEquals("تجديد عقد الإيجار", best("السادة شركة النور" to small, "الموضوع: تجديد عقد الإيجار" to small, body, body, body))
        assertEquals("فاتورة ضريبية رقم 210", best("فاتورة ضريبية رقم 210" to 0.02f, body, body, body))
        assertEquals("Rental Agreement", best("Rental Agreement" to 0.03f, "This agreement is made between the owner and the tenant today" to small, body, body))
        assertEquals("WHOLE FOODS", best("WHOLE" to 0.04f, "FOODS" to 0.04f, body, body, body))
        assertNull(best(body, "أجهزة الحاسب الآلي إلى مقر" to 0.018f, body, body, body))
        assertNull(best(body, body, body))
        assertNull(best("4521 / 15-3-2024" to 0.03f, "12500" to 0.03f, body, body))
        assertTrue(Titles.ideas(emptyList()).isEmpty())
    }

    @Test
    fun vaultOpensOnlyWholeAndWithItsPassword() {
        fun shut(b: ByteArray) = ByteArrayOutputStream().also { o -> Vault.close(o, "كلمة سر 1").use { it.write(b) } }.toByteArray()
        fun open(b: ByteArray, p: String = "كلمة سر 1") = Vault.open(b.inputStream(), p).use { it.readBytes() }
        // Around the size of a block, where the last one is easily missed.
        for (n in listOf(0, 1, 65535, 65536, 65537, 131072, 200_000)) { val b = ByteArray(n).also { Random(1).nextBytes(it) }; assertArrayEquals("$n", b, open(shut(b))) }
        val b = ByteArray(200_000) { 7 }
        val c = shut(b)
        assertTrue(Vault.isOne(c) && !Vault.isOne("PK".toByteArray()))
        assertTrue(runCatching { open(c, "كلمة سر 2") }.exceptionOrNull() is Vault.Wrong)
        val block = 65536 + 16
        val broken = listOf(
            c.copyOf(c.size - 1), c.copyOf(Vault.HEAD + block), c.copyOf(Vault.HEAD + 2 * block), c.copyOf(Vault.HEAD), c.copyOf(5),
            c.clone().also { it[Vault.HEAD + block + 9] = (it[Vault.HEAD + block + 9] + 1).toByte() },
            c.copyOf(Vault.HEAD) + c.copyOfRange(Vault.HEAD + block, Vault.HEAD + 2 * block) + c.copyOfRange(Vault.HEAD, Vault.HEAD + block) + c.copyOfRange(Vault.HEAD + 2 * block, c.size),
        )
        broken.forEachIndexed { i, x -> assertTrue("$i", runCatching { open(x) }.exceptionOrNull() is java.io.IOException) }
    }

    /** The parts of an Office file, each of them checked to be sound XML. */
    private fun parts(b: ByteArray): Map<String, String> = ZipInputStream(b.inputStream()).use { z ->
        generateSequence { z.nextEntry }.associate { e -> e.name to z.readBytes() }.onEach { (n, x) ->
            if (n.endsWith(".xml") || n.endsWith(".rels")) DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x.inputStream())
        }.mapValues { String(it.value) }
    }

    /** A row of cells, each given with its left edge; [y] is the row's top. */
    private fun row(line: Int, y: Float, vararg cells: Pair<String, Float>) = cells.map { (t, x) -> Word(t, 90f, x, y, x + 0.02f * t.length, y + 0.015f, line) }

    @Test
    fun tablesBecomeCells() {
        val page = row(0, 0.10f, "Item" to 0.1f, "Count" to 0.4f, "Price" to 0.7f) + row(1, 0.14f, "Paper" to 0.1f, "|" to 0.36f, "12" to 0.4f, "1,250.50" to 0.7f) + row(2, 0.18f, "Ink" to 0.1f, "007" to 0.4f, "90" to 0.7f)
        val g = Grid.of(page)
        assertEquals(listOf(listOf("Item", "Count", "Price"), listOf("Paper", "12", "1,250.50"), listOf("Ink", "007", "90")), g.rows)
        assertFalse(g.arabic)
        val x = parts(ByteArrayOutputStream().also { Xlsx.write(listOf(g, Grid.of(emptyList())), { "A & B $it" }, it) }.toByteArray())
        val sheet = x.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet, "<v>1250.50</v>" in sheet && "<v>12</v>" in sheet && ">007<" in sheet && "<v>007" !in sheet)
        assertTrue("xl/worksheets/sheet2.xml" in x)
    }

    @Test
    fun numbersAreTold() {
        assertEquals("1250.5", Xlsx.number("١٬٢٥٠٫٥"))
        assertEquals("-3", Xlsx.number("-3"))
        for (t in listOf("0501234567", "12-3", "1,25", "INV-4", "", "15/3/2024")) assertNull(t, Xlsx.number(t))
    }

    @Test
    fun slidesAreSound() {
        val x = parts(ByteArrayOutputStream().also { o -> Pptx.write(listOf(Pptx.Slide(1000, 1414) { ByteArray(9) }, Pptx.Slide(1600, 900) { ByteArray(9) }), o) }.toByteArray())
        assertEquals(2, x.keys.count { Regex("ppt/slides/slide[0-9]+\\.xml").matches(it) })
        assertEquals(2, x.keys.count { it.startsWith("ppt/media/") })
    }

    @Test
    fun aComputerScreenComesOutWhiteAndEven() {
        val w = 300
        val h = 200
        // White with black bars, a wave over it, bluish, and darker towards one side.
        val f = Frame(IntArray(w * h) {
            val x = it % w
            val y = it / w
            val ink = y % 40 in 10..14 && x % 30 in 5..20
            val v = (if (ink) 40f else 200f) * (1 - 0.3f * x / w) + 9 * kotlin.math.sin((x + y) * 1.1f)
            (255 shl 24) or ((v * 0.85f).toInt().coerceIn(0, 255) shl 16) or ((v * 0.95f).toInt().coerceIn(0, 255) shl 8) or v.toInt().coerceIn(0, 255)
        }, w, h)
        val o = Looks.apply(f, Look.SCREEN)
        fun at(x: Int, y: Int) = o.px[y * w + x].let { p -> listOf(p shr 16 and 255, p shr 8 and 255, p and 255) }
        for (x in listOf(25, 145, 265)) {
            assertTrue("paper at $x: ${at(x, 30)}", at(x, 30).all { it > 232 })
            assertTrue("ink at ${x + 18}: ${at(x + 18, 12)}", at(x + 18, 12).all { it < 110 })
        }
    }

    @Test
    fun changedWordsTakeThePlaceOfTheOldOnes() {
        val page = row(0, 0.10f, "Total" to 0.1f, "due" to 0.22f, "450" to 0.7f) + row(1, 0.14f, "Thank" to 0.1f, "you" to 0.22f)
        val run = Reading.run(page, 0.12f, 0.105f, 0.7f)
        // The amount stands apart, across a wide gap.
        assertEquals("Total due", Reading.text(run))
        assertTrue(Reading.run(page, 0.5f, 0.6f, 0.7f).isEmpty())
        val patch = Trace(Tip.PATCH, -1, 0f, 0.7f, listOf(0.09f, 0.095f, 0.30f, 0.12f))
        val left = Trace.left(page, listOf(patch))
        assertEquals(listOf("450", "Thank", "you"), left.map { it.text })
        assertEquals("Paid already 450\nThank you", Reading.text(Reading.typed(page, left, listOf(Triple("Paid already", 0.19f, 0.107f)))).replace(Regex("\n+"), "\n"))
    }
}
