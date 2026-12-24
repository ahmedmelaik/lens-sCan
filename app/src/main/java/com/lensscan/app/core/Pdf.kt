package com.lensscan.app.core

import java.io.OutputStream
import kotlin.math.min

/** Paper choices for the exported file. */
enum class PaperSize { A4, FIT }

/** Writes PDF files whose pages are JPEG pictures, put in as they are so nothing is compressed twice. */
object Pdf {
    class Pic(val w: Int, val h: Int, val jpeg: () -> ByteArray)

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
                    shape in 1.45f..1.72f -> 85.6f * MM * 1.15f / p.w
                    1 / shape in 1.45f..1.72f -> 54f * MM * 1.15f / p.w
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

    fun write(sheets: List<Sheet>, title: String, to: OutputStream) {
        val at = ArrayList<Long>().apply { add(0) }
        var len = 0L
        fun put(b: ByteArray) { to.write(b); len += b.size }
        fun put(s: String) = put(s.toByteArray(Charsets.ISO_8859_1))
        fun start(id: Int) { while (at.size <= id) at.add(0); at[id] = len; put("$id 0 obj\n") }
        fun n(v: Float) = String.format(java.util.Locale.US, "%.2f", v)

        put("%PDF-1.4\n")
        put(byteArrayOf(37, -30, -29, -49, -45, 10))
        var id = 3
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
                val jpeg = it.pic.jpeg()
                start(pic)
                put("<</Type/XObject/Subtype/Image/Width ${it.pic.w}/Height ${it.pic.h}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${jpeg.size}>>\nstream\n")
                put(jpeg)
                put("\nendstream\nendobj\n")
            }
            start(body)
            put("<</Length ${draw.length}>>\nstream\n${draw}endstream\nendobj\n")
            start(page)
            put("<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${n(s.w)} ${n(s.h)}]/Contents $body 0 R/Resources<</XObject<<$names>>>>>>\nendobj\n")
        }
        start(1)
        put("<</Type/Catalog/Pages 2 0 R>>\nendobj\n")
        start(2)
        put("<</Type/Pages/Count ${kids.size}/Kids[${kids.joinToString(" ") { "$it 0 R" }}]>>\nendobj\n")
        start(3)
        put("<</Title<FEFF${title.map { "%04X".format(java.util.Locale.US, it.code) }.joinToString("")}>/Producer(Lens Scan)>>\nendobj\n")
        val table = len
        put("xref\n0 ${id + 1}\n0000000000 65535 f \n")
        for (i in 1..id) put(String.format(java.util.Locale.US, "%010d 00000 n \n", at[i]))
        put("trailer\n<</Size ${id + 1}/Root 1 0 R/Info 3 0 R>>\nstartxref\n$table\n%%EOF\n")
        to.flush()
    }
}
