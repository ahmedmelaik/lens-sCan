package com.lensscan.app.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Straightens the sheet inside a photo. */
object Warp {
    /** A hair cut from every side, so no thread of the table shows along the edge. */
    private const val TRIM = 0.004

    /** Width / height of an ID-1 card, 85.60 x 53.98 mm. */
    const val CARD = 85.60 / 53.98

    /** [card]: a shape close to a bank or identity card's becomes exactly that. */
    fun flatten(src: Frame, quad: Quad, maxSide: Int, card: Boolean = false): Frame {
        // A picture taken whole has no table around it to cut away.
        val trim = if (quad == Quad.FULL) 0.0 else TRIM
        val q = Array(4) { doubleArrayOf(quad.x(it).toDouble() * src.w, quad.y(it).toDouble() * src.h) }
        val r = ratio(q, src.w, src.h).let { if (!card) it else if (abs(it / CARD - 1) < 0.08) CARD else if (abs(it * CARD - 1) < 0.08) 1 / CARD else it }
        var fw = max(dist(q[0], q[1]), dist(q[3], q[2]))
        var fh = max(dist(q[0], q[3]), dist(q[1], q[2]))
        if (fw / fh > r) fh = fw / r else fw = fh * r
        val s = min(1.0, maxSide / max(fw, fh))
        val w = max(16, (fw * s).roundToInt())
        val h = max(16, (fh * s).roundToInt())
        val m = homography(q)
        val out = IntArray(w * h)
        val p = src.px
        val sw = src.w
        rows(h) { y ->
            val v = trim + (1 - 2 * trim) * (y + 0.5) / h
            var o = y * w
            for (x in 0 until w) {
                val u = trim + (1 - 2 * trim) * (x + 0.5) / w
                val z = 1 / (m[6] * u + m[7] * v + 1)
                val sx = ((m[0] * u + m[1] * v + m[2]) * z - 0.5).coerceIn(0.0, sw - 1.001)
                val sy = ((m[3] * u + m[4] * v + m[5]) * z - 0.5).coerceIn(0.0, src.h - 1.001)
                val x0 = sx.toInt()
                val y0 = sy.toInt()
                val fx = ((sx - x0) * 256).toInt()
                val fy = ((sy - y0) * 256).toInt()
                val i = y0 * sw + x0
                val a = p[i]
                val b = p[i + 1]
                val c = p[i + sw]
                val d = p[i + sw + 1]
                val wa = (256 - fx) * (256 - fy)
                val wb = fx * (256 - fy)
                val wc = (256 - fx) * fy
                val wd = fx * fy
                val rr = ((a shr 16 and 255) * wa + (b shr 16 and 255) * wb + (c shr 16 and 255) * wc + (d shr 16 and 255) * wd) shr 16
                val gg = ((a shr 8 and 255) * wa + (b shr 8 and 255) * wb + (c shr 8 and 255) * wc + (d shr 8 and 255) * wd) shr 16
                val bb = ((a and 255) * wa + (b and 255) * wb + (c and 255) * wc + (d and 255) * wd) shr 16
                out[o++] = (255 shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Frame(out, w, h)
    }

    /** Where the point ([u], [v]) of the flat sheet, 0..1, lies in the photo of [w] x [h], also 0..1. */
    fun point(quad: Quad, w: Int, h: Int, u: Float, v: Float): Pair<Float, Float> {
        val m = homography(Array(4) { doubleArrayOf(quad.x(it).toDouble() * w, quad.y(it).toDouble() * h) })
        val z = 1 / (m[6] * u + m[7] * v + 1)
        return ((m[0] * u + m[1] * v + m[2]) * z / w).toFloat() to ((m[3] * u + m[4] * v + m[5]) * z / h).toFloat()
    }

    /** The other way round: from a point of the photo to the flat sheet. Both 0..1. */
    fun back(quad: Quad, x: Float, y: Float): Pair<Float, Float> {
        val m = homography(Array(4) { doubleArrayOf(quad.x(it).toDouble(), quad.y(it).toDouble()) })
        val a = m[0] - x * m[6]
        val b = m[1] - x * m[7]
        val c = m[3] - y * m[6]
        val d = m[4] - y * m[7]
        val det = (a * d - b * c).let { if (abs(it) < 1e-9) 1e-9 else it }
        return (((x - m[2]) * d - b * (y - m[5])) / det).toFloat() to ((a * (y - m[5]) - c * (x - m[2])) / det).toFloat()
    }

    /** Quarter turns clockwise. */
    fun rotate(f: Frame, turns: Int): Frame {
        val t = ((turns % 4) + 4) % 4
        if (t == 0) return f
        val w = if (t % 2 == 1) f.h else f.w
        val h = if (t % 2 == 1) f.w else f.h
        val out = IntArray(w * h)
        rows(f.h) { y ->
            for (x in 0 until f.w) {
                val nx = when (t) { 1 -> f.h - 1 - y; 2 -> f.w - 1 - x; else -> y }
                val ny = when (t) { 1 -> x; 2 -> f.h - 1 - y; else -> f.w - 1 - x }
                out[ny * w + nx] = f.px[y * f.w + x]
            }
        }
        return Frame(out, w, h)
    }

    private fun dist(a: DoubleArray, b: DoubleArray) = hypot(a[0] - b[0], a[1] - b[1])

    /** Unit square to the four corners. */
    private fun homography(p: Array<DoubleArray>): DoubleArray {
        val dx1 = p[1][0] - p[2][0]
        val dx2 = p[3][0] - p[2][0]
        val sx = p[0][0] - p[1][0] + p[2][0] - p[3][0]
        val dy1 = p[1][1] - p[2][1]
        val dy2 = p[3][1] - p[2][1]
        val sy = p[0][1] - p[1][1] + p[2][1] - p[3][1]
        val d = (dx1 * dy2 - dx2 * dy1).let { if (abs(it) < 1e-9) 1e-9 else it }
        val g = (sx * dy2 - dx2 * sy) / d
        val h = (dx1 * sy - sx * dy1) / d
        return doubleArrayOf(
            p[1][0] - p[0][0] + g * p[1][0], p[3][0] - p[0][0] + h * p[3][0], p[0][0],
            p[1][1] - p[0][1] + g * p[1][1], p[3][1] - p[0][1] + h * p[3][1], p[0][1], g, h,
        )
    }

    /** The sheet's true width / height with the perspective undone (Zhang and He, whiteboard scanning). Near A4 snaps to A4. */
    internal fun ratio(q: Array<DoubleArray>, w: Int, h: Int): Double {
        val l = max(w, h).toDouble()
        val m = Array(4) { doubleArrayOf((q[it][0] - w / 2.0) / l, (q[it][1] - h / 2.0) / l, 1.0) }
        val (m1, m2, m4, m3) = m
        fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        val plain = (dist(q[0], q[1]) + dist(q[3], q[2])) / (dist(q[0], q[3]) + dist(q[1], q[2]))
        val k2 = dot(cross(m1, m4), m3) / dot(cross(m2, m4), m3)
        val k3 = dot(cross(m1, m4), m2) / dot(cross(m3, m4), m2)
        val n2 = DoubleArray(3) { k2 * m2[it] - m1[it] }
        val n3 = DoubleArray(3) { k3 * m3[it] - m1[it] }
        var f2 = -(n2[0] * n3[0] + n2[1] * n3[1]) / (n2[2] * n3[2])
        // Not a believable lens: take a phone's main camera.
        if (!(f2 > 0.25 && f2 < 6.0)) f2 = 0.64
        fun len(n: DoubleArray) = sqrt((n[0] * n[0] + n[1] * n[1]) / f2 + n[2] * n[2])
        var r = len(n2) / len(n3)
        if (r.isNaN() || r.isInfinite() || r <= 0 || r / plain > 1.6 || plain / r > 1.6) r = plain
        for (a in doubleArrayOf(sqrt(2.0), sqrt(0.5))) if (abs(r / a - 1) < 0.045) r = a
        return r
    }
}
