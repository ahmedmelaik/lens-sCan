package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.lensscan.app.core.Finder
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Quad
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

    /** Puts signatures and stamps on a finished page. A mark whose picture is gone is left out. */
    fun stamp(page: Bitmap, marks: List<Mark>): Bitmap {
        val b = page.copy(Bitmap.Config.ARGB_8888, true)
        page.recycle()
        val c = Canvas(b)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (m in marks) {
            val pic = BitmapFactory.decodeFile(Store.mark(m).path) ?: continue
            c.drawBitmap(pic, place(m, pic.width, pic.height, b.width.toFloat(), b.height.toFloat()), paint)
            pic.recycle()
        }
        return b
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
