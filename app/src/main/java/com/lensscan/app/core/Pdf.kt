package com.lensscan.app.core

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import kotlin.math.min

/** Paper choices for the exported file. */
enum class PaperSize { A4, FIT }

/**
 * Writes PDF files whose pages are JPEG pictures, put in as they are so nothing is compressed twice.
 * The words read from a picture lie unseen over it, so the file can be searched and its text copied.
 */
object Pdf {
    class Pic(val w: Int, val h: Int, val words: List<Word> = emptyList(), val jpeg: () -> ByteArray)

    class Item(val pic: Pic, val x: Float, val y: Float, val w: Float, val h: Float)

    class Sheet(val w: Float, val h: Float, val items: List<Item>)

    private const val A4_W = 595.28f
    private const val A4_H = 841.89f
    private const val MM = 72 / 25.4f

    /** One picture on each page, or with [card] two on each A4 page, bank-card shapes at their real size. */
    fun lay(pics: List<Pic>, size: PaperSize, card: Boolean): List<Sheet> = when {
        card -> pics.chunked(2).map { two ->
            Sheet(A4_W, A4_H, two.mapIndexed { i, p ->
                val shape = p.w.toFloat() / p.h
                val half = A4_H / 2
                val s = when {
                    shape in 1.52f..1.66f -> 85.6f * MM * 1.15f / p.w
                    1 / shape in 1.52f..1.66f -> 54f * MM * 1.15f / p.w
                    else -> min((A4_W - 72) / p.w, (half - 54) / p.h)
                }
                val w = p.w * s
                val h = p.h * s
                Item(p, (A4_W - w) / 2, half * i + (half - h) / 2, w, h)
            })
        }
        size == PaperSize.A4 -> pics.map { p ->
            val wide = p.w > p.h
            val w = if (wide) A4_H else A4_W
            val h = if (wide) A4_W else A4_H
            // A sheet that already has A4's shape fills the page; anything else gets a margin.
            val same = p.w.toFloat() / p.h / (w / h) in 0.97f..1.03f
            val m = if (same) 0f else 24f
            val s = min((w - 2 * m) / p.w, (h - 2 * m) / p.h)
            Sheet(w, h, listOf(Item(p, (w - p.w * s) / 2, (h - p.h * s) / 2, p.w * s, p.h * s)))
        }
        else -> pics.map { p ->
            val s = A4_H / maxOf(p.w, p.h)
            Sheet(p.w * s, p.h * s, listOf(Item(p, 0f, 0f, p.w * s, p.h * s)))
        }
    }

    /** With a [password] the file opens only for those who know it. */
    fun write(sheets: List<Sheet>, title: String, to: OutputStream, password: String? = null) {
        val lock = password?.let { Lock(it) }
        val at = ArrayList<Long>().apply { add(0) }
        var len = 0L
        fun put(b: ByteArray) { to.write(b); len += b.size }
        fun put(s: String) = put(s.toByteArray(Charsets.ISO_8859_1))
        fun start(id: Int) { while (at.size <= id) at.add(0); at[id] = len; put("$id 0 obj\n") }
        fun stream(id: Int, head: String, data: ByteArray) {
            val d = lock?.close(data) ?: data
            start(id)
            put("<<$head/Length ${d.size}>>\nstream\n")
            put(d)
            put("\nendstream\nendobj\n")
        }

        put(if (lock == null) "%PDF-1.5\n" else "%PDF-1.7\n")
        put(byteArrayOf(37, -30, -29, -49, -45, 10))
        val font = 4
        var id = 9
        val kids = ArrayList<Int>()
        for (s in sheets) {
            val page = ++id
            val body = ++id
            kids += page
            val names = StringBuilder()
            val draw = StringBuilder()
            s.items.forEachIndexed { i, it ->
                val pic = ++id
                names.append("/I$i $pic 0 R")
                draw.append("q ${n(it.w)} 0 0 ${n(it.h)} ${n(it.x)} ${n(s.h - it.y - it.h)} cm /I$i Do Q\n")
                draw.append(words(it, s.h))
                stream(pic, "/Type/XObject/Subtype/Image/Width ${it.pic.w}/Height ${it.pic.h}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode", it.pic.jpeg())
            }
            stream(body, "/Filter/FlateDecode", flate(draw.toString().toByteArray(Charsets.ISO_8859_1)))
            start(page)
            put("<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${n(s.w)} ${n(s.h)}]/Contents $body 0 R/Resources<</Font<</F $font 0 R>>/XObject<<$names>>>>>>\nendobj\n")
        }
        start(1)
        put("<</Type/Catalog/Pages 2 0 R>>\nendobj\n")
        start(2)
        put("<</Type/Pages/Count ${kids.size}/Kids[${kids.joinToString(" ") { "$it 0 R" }}]>>\nendobj\n")
        start(3)
        fun string(b: ByteArray) = "<${Lock.hex(lock?.close(b) ?: b)}>"
        put("<</Title${string(byteArrayOf(-2, -1) + title.toByteArray(Charsets.UTF_16BE))}/Producer${string("MKT Paper Scan".toByteArray())}>>\nendobj\n")

        // A font with no shapes at all, in which every letter is half as wide as it is tall (from Tesseract, Apache 2.0).
        val plain = "/CIDSystemInfo<</Registry${string("Adobe".toByteArray())}/Ordering${string("Identity".toByteArray())}/Supplement 0>>"
        start(font)
        put("<</Type/Font/Subtype/Type0/BaseFont/GlyphLessFont/Encoding/Identity-H/DescendantFonts[5 0 R]/ToUnicode 6 0 R>>\nendobj\n")
        start(5)
        put("<</Type/Font/Subtype/CIDFontType2/BaseFont/GlyphLessFont$plain/CIDToGIDMap 7 0 R/DW 500/FontDescriptor 8 0 R>>\nendobj\n")
        stream(
            6, "/Filter/FlateDecode",
            flate(
                ("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo<</Registry(Adobe)/Ordering(UCS)/Supplement 0>>def\n/CMapName/Adobe-Identify-UCS def\n/CMapType 2 def\n" +
                    "1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n1 beginbfrange\n<0000> <FFFF> <0000>\nendbfrange\nendcmap\nCMapName currentdict /CMap defineresource pop\nend\nend").toByteArray(),
            ),
        )
        stream(7, "/Filter/FlateDecode", flate(ByteArray(131072) { (it % 2).toByte() }))
        start(8)
        put("<</Type/FontDescriptor/FontName/GlyphLessFont/Flags 5/FontBBox[0 0 500 1000]/ItalicAngle 0/Ascent 1000/Descent -1/CapHeight 1000/StemV 80/FontFile2 9 0 R>>\nendobj\n")
        val shape = Base64.getDecoder().decode(FONT)
        stream(9, "/Length1 ${shape.size}", shape)

        val key = lock?.let { l -> (++id).also { start(it); put(l.dictionary + "\nendobj\n") } }
        val table = len
        put("xref\n0 ${id + 1}\n0000000000 65535 f \n")
        for (i in 1..id) put(String.format(java.util.Locale.US, "%010d 00000 n \n", at[i]))
        val mark = Lock.hex(java.security.MessageDigest.getInstance("MD5").digest("$title $len ${System.nanoTime()}".toByteArray()))
        put("trailer\n<</Size ${id + 1}/Root 1 0 R/Info 3 0 R/ID[<$mark><$mark>]${if (key != null) "/Encrypt $key 0 R" else ""}>>\nstartxref\n$table\n%%EOF\n")
        to.flush()
    }

    private fun n(v: Float) = String.format(java.util.Locale.US, "%.2f", v)

    private fun flate(b: ByteArray) = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(b) } }.toByteArray()

    /** The unseen words of one picture. Arabic ones run from their right edge with the letters mirrored, which keeps them in reading order for readers. */
    private fun words(item: Item, high: Float): String {
        val all = item.pic.words
        if (all.isEmpty()) return ""
        val out = StringBuilder("BT 3 Tr\n")
        for (line in all.groupBy { it.line }.values) {
            val top = line.minOf { it.t }
            val low = line.maxOf { it.b }
            val size = ((low - top) * item.h).coerceIn(2f, 200f)
            val y = high - item.y - low * item.h
            val gap = size * 0.3f / item.w
            for (w in line) {
                val back = Reading.isArabic(w.text)
                // A word and the space after it end where the next word begins: words lying over one another get mixed up when copied.
                val m = w.l + w.r
                val before = line.filter { it !== w && it.l + it.r < m }.maxOfOrNull { it.r }
                val after = line.filter { it !== w && it.l + it.r > m }.minOfOrNull { it.l }
                fun meet(edge: Float, other: Float?) = if (other == null) edge else (edge + other) / 2
                val l = if (before != null && before > w.l) meet(w.l, before) else w.l
                val r = if (after != null && after < w.r) meet(w.r, after) else w.r
                val room = if (back) minOf(l, maxOf(before ?: 0f, l - gap)) else maxOf(r, minOf(after ?: 1f, r + gap))
                val wide = (if (back) r - room else room - l).coerceAtLeast(0.001f) * item.w
                val x = item.x + (if (back) r else l) * item.w
                val fit = wide / ((w.text.length + 1) * 0.5f * size) * 100
                out.append("/F ${n(size)} Tf ${n(fit)} Tz ${if (back) "-1" else "1"} 0 0 1 ${n(x)} ${n(y)} Tm <")
                (w.text + " ").forEach { out.append("%04X".format(java.util.Locale.US, it.code)) }
                out.append("> Tj\n")
            }
        }
        return out.append("ET\n").toString()
    }

    private const val FONT = "AAEAAAAKAIAAAwAgT1MvMlbeyJQAAAEoAAAAYGNtYXAACgA0AAABkAAAAB5nbHlmFSJBJAAAAbgAAAAYaGVhZAt48WUAAACsAAAANmhoZWEMAgQCAAAA5AAAACRobXR4BAAAAAAAAYgAAAAIbG9jYQAMAAAAAAGwAAAABm1heHAABAAFAAABCAAAACBuYW1l8usW2gAAAdAAAABLcG9zdAABAAEAAAIcAAAAIAABAAAAAQAAsJRxEF8PPPUEBwgAAAAAAM+a/G4AAAAA1MOn8gAAAAAEAAgAAAAAEAACAAAAAAAAAAEAAAgA//8AAAQAAAAAAAQAAAEAAAAAAAAAAAAAAAAAAAACAAEAAAACAAQAAQAAAAAAAQAAAAAAAAAAAAAAAAAAAAAAAwAAAZAABQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAUAAQABAAAAAAAAAAAAAAAAAAAAAAAAAAAAR09PRwBAAAAAAAAB//8AAAABAAGAAAAAAAAAAAAAAAAAAAABAAAAAAAABAAAAAAAAAIAAQAAAAAAFAADAAAAAAAUAAYACgAAAAAAAAAAAAAAAAAMAAAAAQAAAAAEAAgAAAMAADEhESEEAPwACAAAAAADACoAAAADAAAABQAWAAAAAQAAAAAABQALABYAAwABBAkABQAWAAAAVgBlAHIAcwBpAG8AbgAgADEALgAwVmVyc2lvbiAxLjAAAAEAAAAAAAAAAAAAAAAAAQAAAAAAAAAAAAAAAAAAAAA="
}
