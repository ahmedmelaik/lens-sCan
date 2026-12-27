package com.lensscan.app.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.lensscan.app.core.Reading
import com.lensscan.app.core.Tip
import com.lensscan.app.core.Trace
import com.lensscan.app.core.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Text typed on a page. It becomes a small picture that lies there like a signature. */
object Typed {
    /** [size] is the letters' height compared with the page's long side. */
    data class Style(val color: Int = 0xFF15171A.toInt(), val bold: Boolean = false, val size: Float = 0.018f)

    private fun paint(st: Style) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = st.size * Store.PAGE
        color = st.color
        typeface = if (st.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun lay(text: String, p: TextPaint): StaticLayout {
        val wide = ceil(text.lines().maxOf { Layout.getDesiredWidth(it, p) }).toInt() + 2
        return StaticLayout.Builder.obtain(text, 0, text.length, p, wide).setTextDirection(TextDirectionHeuristics.ANYRTL_LTR).setIncludePad(true).build()
    }

    private fun room(st: Style) = ceil(st.size * Store.PAGE * 0.15f).toInt()

    /** Room is left around the letters, because some reach out of their lines. */
    private fun draw(text: String, st: Style): Pair<Bitmap, Int> {
        val l = lay(text, paint(st))
        val r = room(st)
        val b = Bitmap.createBitmap(l.width + 2 * r, l.height + 2 * r, Bitmap.Config.ARGB_8888)
        Canvas(b).run { translate(r.toFloat(), r.toFloat()); l.draw(this) }
        return b to l.getLineBaseline(0) + r
    }

    private suspend fun keep(b: Bitmap): String = withContext(Dispatchers.IO) {
        Store.newMark().also { n -> Store.files.resolve(n).outputStream().use { check(b.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
    }

    /** New text around [x], [y]. */
    suspend fun put(text: String, st: Style, x: Float, y: Float): Mark = withContext(Dispatchers.Default) {
        val b = draw(text, st).first
        Mark(keep(b), x, y, b.width / Store.PAGE.toFloat(), 0f, text)
    }

    /** What takes the place of printed words: the box that covers them, and the new text in their size and colour, if there is any. */
    class Swap(val patch: Trace, val mark: Mark?, val style: Style)

    suspend fun swap(page: Bitmap, old: List<Word>, text: String): Swap = withContext(Dispatchers.Default) {
        val w = page.width.toFloat()
        val h = page.height.toFloat()
        // In points of a full page.
        val k = Store.PAGE / max(w, h)
        val box = floatArrayOf(old.minOf { it.l }, old.minOf { it.t }, old.maxOf { it.r }, old.maxOf { it.b })
        val tall = (box[3] - box[1]) * h * k
        val wide = (box[2] - box[0]) * w * k
        val (paper, ink) = colours(page, box)
        val p = paint(Style(size = 100f / Store.PAGE))
        val said = Reading.text(old).replace('\n', ' ')
        val b = Rect().also { p.getTextBounds(said, 0, said.length, it) }
        val byHeight = 100 * tall / max(1, b.height())
        val size = (100 * wide / max(1, b.width())).coerceIn(byHeight * 0.75f, byHeight * 1.3f)
        val st = Style(ink, false, size / Store.PAGE)
        val px = 0.10f * (box[3] - box[1])
        val patch = Trace(Tip.PATCH, paper, 0f, w / h, listOf(max(0f, box[0] - px * h / w), max(0f, box[1] - px), min(1f, box[2] + px * h / w), min(1f, box[3] + px)))
        if (text.isBlank()) return@withContext Swap(patch, null, st)
        val (pic, base) = draw(text, st)
        val r = room(st)
        val left = if (Reading.isArabic(text)) box[2] * w * k + r - pic.width else box[0] * w * k - r
        val top = box[3] * h * k - b.bottom * size / 100 - base
        Swap(patch, Mark(keep(pic), ((left + pic.width / 2f) / (w * k)).coerceIn(0f, 1f), ((top + pic.height / 2f) / (h * k)).coerceIn(0f, 1f), pic.width / Store.PAGE.toFloat(), 0f, text), st)
    }

    /** The colour around the box, and that of what is written in it. */
    private fun colours(b: Bitmap, box: FloatArray): Pair<Int, Int> {
        fun at(x: Float, y: Float) = b.getPixel((x.coerceIn(0f, 1f) * (b.width - 1)).toInt(), (y.coerceIn(0f, 1f) * (b.height - 1)).toInt())
        fun lum(c: Int) = (c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)
        val m = (box[3] - box[1]) * 0.2f
        val ring = (0..40).flatMap { i -> val x = box[0] + (box[2] - box[0]) * i / 40; listOf(at(x, box[1] - m), at(x, box[3] + m)) }.sortedBy(::lum)
        val paper = ring[ring.size / 2] or (255 shl 24)
        val all = ArrayList<Int>()
        for (j in 0..23) for (i in 0..199) all += at(box[0] + (box[2] - box[0]) * i / 199, box[1] + (box[3] - box[1]) * j / 23)
        fun far(c: Int) = abs((c shr 16 and 255) - (paper shr 16 and 255)) + abs((c shr 8 and 255) - (paper shr 8 and 255)) + abs((c and 255) - (paper and 255))
        val ink = all.sortedByDescending(::far).take(all.size / 25)
        fun mean(s: Int) = ink.sumOf { it shr s and 255 } / ink.size
        return paper to ((255 shl 24) or (mean(16) shl 16) or (mean(8) shl 8) or mean(0))
    }

    /** How a text from an earlier visit was written, as far as its picture tells. */
    fun style(m: Mark, pic: Bitmap): Style {
        val lines = m.text.lines().size
        // Android's lines are about 1.17 times as high as the letters' size; the room around them is 0.15 on each side.
        val size = m.size * pic.height / pic.width / (lines * 1.17f + 0.3f)
        var color = Style().color
        search@ for (y in 0 until pic.height step 2) for (x in 0 until pic.width step 2) { val c = pic.getPixel(x, y); if (c ushr 24 == 255) { color = c; break@search } }
        return Style(color, false, size)
    }
}
