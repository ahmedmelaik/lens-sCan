package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.lensscan.app.core.Finder
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Tip
import com.lensscan.app.core.Trace
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** A picture from the gallery or another app, or a file of our own. */
sealed interface PhotoSource {
    class Link(val uri: Uri) : PhotoSource

    class Local(val file: File) : PhotoSource
}

/** Between Android's bitmaps and the plain [Frame]s of the image code. */
object Photos {
    fun read(file: File, maxSide: Int): Bitmap? = decode({ file.inputStream() }, maxSide)

    fun read(context: Context, from: PhotoSource, maxSide: Int): Bitmap? = when (from) {
        is PhotoSource.Local -> read(from.file, maxSide)
        is PhotoSource.Link -> decode({ context.contentResolver.openInputStream(from.uri) }, maxSide)
    }

    /** Upright, and no larger than [maxSide]. */
    private fun decode(open: () -> InputStream?, maxSide: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, size) }
        val side = max(size.outWidth, size.outHeight)
        if (side <= 0) return null
        val o = BitmapFactory.Options().apply { inSampleSize = 1; while (side / (inSampleSize * 2) >= maxSide) inSampleSize *= 2 }
        val raw = open()?.use { BitmapFactory.decodeStream(it, null, o) } ?: return null
        val way = runCatching { open()?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrNull() ?: 1
        val m = Matrix()
        val s = maxSide / max(raw.width, raw.height).toFloat()
        if (s < 1) m.postScale(s, s)
        when (way) {
            2 -> m.postScale(-1f, 1f)
            3 -> m.postRotate(180f)
            4 -> m.postScale(1f, -1f)
            5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.postRotate(90f)
            7 -> { m.postRotate(-90f); m.postScale(-1f, 1f) }
            8 -> m.postRotate(-90f)
        }
        if (m.isIdentity) return raw
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
    }

    fun frame(b: Bitmap): Frame = Frame(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }, b.width, b.height)

    fun bitmap(f: Frame): Bitmap = Bitmap.createBitmap(f.px, f.w, f.h, Bitmap.Config.ARGB_8888)

    /** Puts what was drawn, then signatures and stamps, then the hiding boxes on a cleaned page. A mark whose picture is gone is left out. */
    fun finish(page: Bitmap, p: Page): Bitmap {
        val b = page.copy(Bitmap.Config.ARGB_8888, true)
        page.recycle()
        val c = Canvas(b)
        val (over, under) = p.traces.partition { it.tip == Tip.HIDE }
        val papers = under.map { if (it.tip == Tip.ERASER) paper(b, it) else 0 }
        under.forEachIndexed { i, t -> trace(c, t, b.width.toFloat(), b.height.toFloat(), papers[i]) }
        stamp(c, b, p.marks)
        over.forEach { trace(c, it, b.width.toFloat(), b.height.toFloat(), 0) }
        return b
    }

    /** Draws one line on a page of [w] x [h] whose corner is at 0, 0. [paper] is the colour the eraser leaves. */
    fun trace(c: Canvas, t: Trace, w: Float, h: Float, paper: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (t.tip == Tip.HIDE || t.tip == Tip.PATCH) {
            val (l, u, r, d) = t.box
            paint.color = t.color or (255 shl 24)
            c.drawRect(l * w, u * h, r * w, d * h, paint)
            return
        }
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = if (t.tip == Tip.MARKER) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.strokeWidth = t.size * max(w, h)
        paint.color = if (t.tip == Tip.ERASER) paper else t.color
        if (t.tip == Tip.MARKER) paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        val path = Path()
        val n = t.pts.size / 2
        fun x(i: Int) = t.pts[i * 2] * w
        fun y(i: Int) = t.pts[i * 2 + 1] * h
        path.moveTo(x(0), y(0))
        // A dot is a very short line.
        if (n == 1) path.lineTo(x(0) + 0.1f, y(0))
        for (i in 1 until n) if (i == n - 1) path.lineTo(x(i), y(i)) else path.quadTo(x(i), y(i), (x(i) + x(i + 1)) / 2, (y(i) + y(i + 1)) / 2)
        c.drawPath(path, paint)
    }

    /** The colour of the empty paper around a line. */
    fun paper(b: Bitmap, t: Trace): Int {
        val (l, u, r, d) = t.box
        val m = t.size
        val all = ArrayList<Int>()
        for (j in 0..15) for (i in 0..15) {
            val x = (l - m + (r - l + 2 * m) * i / 15).coerceIn(0f, 1f) * (b.width - 1)
            val y = (u - m + (d - u + 2 * m) * j / 15).coerceIn(0f, 1f) * (b.height - 1)
            all += b.getPixel(x.toInt(), y.toInt())
        }
        all.sortBy { (it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255) }
        return all[all.size * 3 / 4] or (255 shl 24)
    }

    /** Writes [text] slantwise and faintly all over the picture. */
    fun watermark(b: Bitmap, text: String): Bitmap = b.copy(Bitmap.Config.ARGB_8888, true).also { water(it, text) }

    /** The same on [b] itself, which may be clear. */
    fun water(b: Bitmap, text: String) {
        val c = Canvas(b)
        val side = max(b.width, b.height).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = side / 28; color = 0x38505A66; isFakeBoldText = true }
        // A long text is made smaller, so that it is seen whole at least once.
        val room = minOf(b.width, b.height) * 0.85f
        paint.measureText(text).let { if (it > room) paint.textSize *= room / it }
        val step = paint.measureText(text) + side / 12
        val high = maxOf(paint.textSize * 5, side / 9)
        c.rotate(-30f, b.width / 2f, b.height / 2f)
        var row = 0
        var y = -side / 2
        while (y < side * 1.6f) {
            var x = -side / 2 - if (row % 2 == 0) 0f else step / 2
            while (x < side * 1.5f) { c.drawText(text, x, y, paint); x += step }
            y += high
            row++
        }
    }

    private fun stamp(c: Canvas, b: Bitmap, marks: List<Mark>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (m in marks) {
            val pic = BitmapFactory.decodeFile(Store.mark(m).path) ?: continue
            c.drawBitmap(pic, place(m, pic.width, pic.height, b.width.toFloat(), b.height.toFloat()), paint)
            pic.recycle()
        }
    }

    /** From a mark's own picture of [pw] x [ph] points to its place on a page of [w] x [h]. */
    fun place(m: Mark, pw: Int, ph: Int, w: Float, h: Float) = Matrix().apply {
        val s = m.size * max(w, h) / pw
        postTranslate(-pw / 2f, -ph / 2f)
        postScale(s, s)
        postRotate(m.angle)
        postTranslate(m.x * w, m.y * h)
    }

    fun find(b: Bitmap): Quad? {
        // Halved step by step: one big jump would skip thin edges.
        var small = b
        while (max(small.width, small.height) > Finder.SIDE * 2) small = Bitmap.createScaledBitmap(small, max(1, small.width / 2), max(1, small.height / 2), true)
        val s = Finder.SIDE / max(small.width, small.height).toFloat()
        if (s < 1) small = Bitmap.createScaledBitmap(small, max(1, (small.width * s).roundToInt()), max(1, (small.height * s).roundToInt()), true)
        return Finder.find(frame(small))?.quad
    }

    fun save(b: Bitmap, to: File, quality: Int) {
        to.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, quality, it)) }
    }
}
