package com.lensscan.app.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Finds the sheet in a photo: edges, then straight lines, then the four-sided shape with the best support. */
object Finder {
    /** The long side of the picture [find] works best with. */
    const val SIDE = 320

    /** [score] is about 0.5 (doubtful) to 1.18 (sure). */
    class Hit(val quad: Quad, val score: Float)

    private const val T = 180

    /** Lines tried. A page full of text has many strong ones of its own, so the sheet's edges can come late in the list. */
    private const val MOST = 32
    private val COS = FloatArray(T) { cos(it * PI / T).toFloat() }
    private val SIN = FloatArray(T) { sin(it * PI / T).toFloat() }

    private class Line(val t: Int, val r: Int, val frame: Boolean = false)

    private fun gap(a: Int, b: Int): Int { val d = abs(a - b); return min(d, T - d) }

    fun find(f: Frame): Hit? {
        val w = f.w
        val h = f.h
        val n = w * h
        if (w < 40 || h < 40) return null
        val mag = FloatArray(n)
        val gxs = FloatArray(n)
        val gys = FloatArray(n)
        val lum = FloatArray(n)
        for (shift in intArrayOf(16, 8, 0)) {
            val a = FloatArray(n) { (f.px[it] shr shift and 255).toFloat() }
            repeat(2) { blur(a, w, h) }
            for (i in 0 until n) lum[i] += a[i] / 3
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val gx = a[i - w + 1] + 2 * a[i + 1] + a[i + w + 1] - a[i - w - 1] - 2 * a[i - 1] - a[i + w - 1]
                val gy = a[i + w - 1] + 2 * a[i + w] + a[i + w + 1] - a[i - w - 1] - 2 * a[i - w] - a[i - w + 1]
                val m = sqrt(gx * gx + gy * gy)
                if (m > mag[i]) { mag[i] = m; gxs[i] = gx; gys[i] = gy }
            }
        }
        val thr = mag.sortedArray()[(n * 0.86f).toInt()].coerceIn(22f, 90f)

        // Thin edges vote for the lines they could lie on.
        val edge = BooleanArray(n)
        val dir = IntArray(n)
        val diag = ceil(hypot(w.toFloat(), h.toFloat())).toInt() + 1
        val span = 2 * diag + 1
        val votes = FloatArray(T * span)
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            val i = y * w + x
            val m = mag[i]
            if (m < thr) continue
            val ux = gxs[i] / m
            val uy = gys[i] / m
            val j = (y + uy).roundToInt() * w + (x + ux).roundToInt()
            val k = (y - uy).roundToInt() * w + (x - ux).roundToInt()
            if (m < mag[j] || m < mag[k]) continue
            val t = Math.floorMod((atan2(uy, ux) * T / PI).roundToInt(), T)
            edge[i] = true
            dir[i] = t
            val v = 1 + min(1f, m / 200)
            for (q in -4..4) {
                val s = Math.floorMod(t + q, T)
                votes[s * span + (x * COS[s] + y * SIN[s]).roundToInt() + diag] += v
            }
        }
        val lines = strongest(votes, span, diag, min(w, h) * 0.16f)
        // The picture's own border, for a sheet that runs out of it on one side.
        lines += listOf(Line(0, 1, true), Line(0, w - 2, true), Line(90, 1, true), Line(90, h - 2, true))

        fun meet(a: Line, b: Line): FloatArray {
            val d = COS[a.t] * SIN[b.t] - SIN[a.t] * COS[b.t]
            return floatArrayOf((a.r * SIN[b.t] - b.r * SIN[a.t]) / d, (COS[a.t] * b.r - COS[b.t] * a.r) / d)
        }

        /** Share of the side that lies on a real edge, plus a little when the inside is brighter. */
        fun support(p: FloatArray, q: FloatArray, l: Line, cx: Float, cy: Float): Float {
            if (l.frame) return 0.3f
            val steps = max(12, (hypot(p[0] - q[0], p[1] - q[1]) / 3).roundToInt())
            val nx = COS[l.t]
            val ny = SIN[l.t]
            val s = if (cx * nx + cy * ny > l.r) 1 else -1
            var hit = 0
            var inner = 0
            fun light(x: Float, y: Float): Float {
                val xx = x.roundToInt()
                val yy = y.roundToInt()
                return if (xx < 0 || yy < 0 || xx >= w || yy >= h) -1f else lum[yy * w + xx]
            }
            for (k in 0 until steps) {
                val a = (k + 0.5f) / steps
                val x = p[0] + (q[0] - p[0]) * a
                val y = p[1] + (q[1] - p[1]) * a
                for (e in -2..2) {
                    val xx = (x + nx * e).roundToInt()
                    val yy = (y + ny * e).roundToInt()
                    if (xx > 0 && yy > 0 && xx < w && yy < h) {
                        val i = yy * w + xx
                        if (edge[i] && gap(dir[i], l.t) < 14) { hit++; break }
                    }
                }
                val inside = light(x + nx * 5 * s, y + ny * 5 * s)
                val outside = light(x - nx * 5 * s, y - ny * 5 * s)
                if (inside >= 0 && outside >= 0 && inside > outside + 4) inner++
            }
            return hit / steps.toFloat() + 0.18f * inner / steps
        }

        val pairs = ArrayList<Pair<Line, Line>>()
        for (i in lines.indices) for (j in i + 1 until lines.size) if (gap(lines[i].t, lines[j].t) < 38) pairs += lines[i] to lines[j]
        var best: Array<FloatArray>? = null
        var bestScore = 0f
        var bestSupport = 0f
        for (i in pairs.indices) for (j in i + 1 until pairs.size) {
            val (a, b) = pairs[i]
            val (c, d) = pairs[j]
            if (gap(a.t, c.t) < 48 || gap(b.t, d.t) < 48 || gap(a.t, d.t) < 48 || gap(b.t, c.t) < 48) continue
            if (listOf(a, b, c, d).count { it.frame } > 1) continue
            val p = arrayOf(meet(a, c), meet(a, d), meet(b, d), meet(b, c))
            if (p.any { it[0] < -w * 0.04f || it[1] < -h * 0.04f || it[0] > w * 1.04f || it[1] > h * 1.04f }) continue
            val area = areaOf(p, min(w, h) * 0.16f) / n
            // Even perfect sides could not beat the best so far.
            if (area < 0.08f || 1.18f + 0.3f * sqrt(area) <= bestScore) continue
            val cx = p.sumOf { it[0].toDouble() }.toFloat() / 4
            val cy = p.sumOf { it[1].toDouble() }.toFloat() / 4
            val s = floatArrayOf(support(p[0], p[1], a, cx, cy), support(p[1], p[2], d, cx, cy), support(p[2], p[3], b, cx, cy), support(p[3], p[0], c, cx, cy))
            val sup = 0.6f * s.sum() / 4 + 0.4f * s.min()
            val score = sup + 0.3f * sqrt(area)
            if (score > bestScore) { best = p; bestScore = score; bestSupport = sup }
        }
        val p = best ?: return null
        if (bestSupport < 0.5f) return null
        return Hit(order(p.map { floatArrayOf((it[0] / w).coerceIn(0f, 1f), (it[1] / h).coerceIn(0f, 1f)) }, w / h.toFloat()), bestSupport)
    }

    /** Area of the shape, or 0 when it is not convex or has a side shorter than [least]. */
    private fun areaOf(p: Array<FloatArray>, least: Float): Float {
        var area = 0f
        var way = 0f
        for (k in 0..3) {
            val a = p[k]
            val b = p[(k + 1) % 4]
            val c = p[(k + 2) % 4]
            area += a[0] * b[1] - b[0] * a[1]
            val z = (b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0])
            if (z == 0f || (way != 0f && z * way < 0) || hypot(a[0] - b[0], a[1] - b[1]) < least) return 0f
            way = sign(z)
        }
        return abs(area) / 2
    }

    private fun strongest(votes: FloatArray, span: Int, diag: Int, need: Float): MutableList<Line> {
        val cells = ArrayList<Pair<Float, Int>>()
        for (t in 0 until T) for (r in 1 until span - 1) {
            val o = t * span + r
            val v = votes[o] + 0.5f * (votes[o - 1] + votes[o + 1])
            if (v > need) cells += v to o
        }
        cells.sortByDescending { it.first }
        val lines = ArrayList<Line>()
        for ((_, o) in cells) {
            if (lines.size >= MOST) break
            val t = o / span
            val r = o % span - diag
            if (lines.none { l -> gap(l.t, t) <= 7 && abs(l.r - (if (abs(l.t - t) > 90) -r else r)) <= 7 }) lines += Line(t, r)
        }
        return lines
    }

    private fun blur(a: FloatArray, w: Int, h: Int) {
        val b = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; b[i] = (a[y * w + max(0, x - 1)] + 2 * a[i] + a[y * w + min(w - 1, x + 1)]) / 4 }
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; a[i] = (b[max(0, y - 1) * w + x] + 2 * b[i] + b[min(h - 1, y + 1) * w + x]) / 4 }
    }

    /** Top left first, then clockwise. */
    private fun order(q: List<FloatArray>, aspect: Float): Quad {
        val cx = q.map { it[0] }.average().toFloat()
        val cy = q.map { it[1] }.average().toFloat()
        val o = q.sortedBy { atan2(it[1] - cy, (it[0] - cx) * aspect) }
        val k = o.indices.minBy { o[it][0] * aspect + o[it][1] }
        return Quad((0..3).flatMap { o[(it + k) % 4].toList() })
    }
}
