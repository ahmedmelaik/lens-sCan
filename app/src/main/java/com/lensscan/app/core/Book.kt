package com.lensscan.app.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Open books: parts the two pages and straightens lines that bend towards the spine. */
object Book {
    /** The left and the right page of the open book that lies in [quad]. */
    fun split(photo: Frame, quad: Quad): Pair<Quad, Quad> {
        val u = spine(Warp.flatten(photo, quad, 600))
        val (tx, ty) = Warp.point(quad, photo.w, photo.h, u, 0f)
        val (bx, by) = Warp.point(quad, photo.w, photo.h, u, 1f)
        val p = quad.pts
        return Quad(listOf(p[0], p[1], tx, ty, bx, by, p[6], p[7])) to Quad(listOf(tx, ty, p[2], p[3], p[4], p[5], bx, by))
    }

    /** Where the pages meet, 0..1 from the left: the darkest fold near the middle, or else the emptiest column there. */
    internal fun spine(f: Frame): Float {
        val from = (f.w * 0.35f).toInt()
        val to = (f.w * 0.65f).toInt()
        val light = FloatArray(f.w)
        val ink = FloatArray(f.w)
        for (x in from until to) {
            val v = IntArray(f.h) { val p = f.px[it * f.w + x]; ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 151 + (p and 255) * 28) shr 8 }
            v.sort()
            light[x] = v[f.h * 7 / 10].toFloat()
            ink[x] = (v[f.h * 7 / 10] - v[f.h / 10]).toFloat()
        }
        fun mean(a: FloatArray, x: Int, r: Int): Float { var s = 0f; var n = 0; for (i in max(from, x - r)..min(to - 1, x + r)) { s += a[i]; n++ }; return s / n }
        val r = max(1, f.w / 200)
        val dark = (from until to).minBy { mean(light, it, r) }
        if (mean(light, dark, r) < light.copyOfRange(from, to).sorted()[(to - from) / 2] * 0.93f) return (dark + 0.5f) / f.w
        // A little pull to the middle decides between columns that are equally empty.
        return ((from until to).minBy { mean(ink, it, f.w / 60) + abs(it - f.w / 2f) / f.w * 30 } + 0.5f) / f.w
    }

    /**
     * Straightens the lines of a page that is not flat. Narrow upright strips are compared with their neighbours; how far the
     * lines of one lie above or below those of the next, at several heights, tells how the paper bends.
     * Returns the page as it is when it is flat or has too few lines to tell.
     */
    fun flat(f: Frame): Frame {
        val k = max(1f, f.w / 700f)
        val w = (f.w / k).toInt()
        val h = (f.h / k).toInt()
        val ink = ink(f, k, w, h)
        val sw = 20
        val n = w / sw
        if (n < 10 || h < 200) return f
        val rows = Array(n) { s ->
            FloatArray(h) { y -> var v = 0f; for (x in s * sw until (s + 1) * sw) v += ink[y * w + x]; v }
        }
        for (r in rows) { val c = r.copyOf(); for (y in 1 until h - 1) r[y] = (c[y - 1] + 2 * c[y] + c[y + 1]) / 4 }
        // For each strip: y in the next one = y * (1 + a) + b, with y from the middle of the page.
        val a = FloatArray(n)
        val b = FloatArray(n)
        val sure = FloatArray(n)
        var told = 0
        for (s in 0 until n - 1) {
            val at = ArrayList<FloatArray>()
            val parts = 6
            val high = h / parts
            for (p in 0 until parts) shift(rows[s], rows[s + 1], p * high, (p + 1) * high)?.let { (d, g) -> at += floatArrayOf((p + 0.5f) * high - h / 2f, d, g) }
            if (at.isEmpty()) continue
            told++
            fit(at).let { a[s] = it.first; b[s] = it.second }
            for (x in at) sure[s] += x[2]
        }
        if (told < n * 0.6f) return f
        smooth(a, sure)
        smooth(b, sure)
        // Followed from the flattest stretch outwards, so that the page keeps its place there.
        val still = (2 until n - 2).minBy { s -> (s - 2..s + 2).sumOf { (abs(a[it]) * h / 2 + abs(b[it])).toDouble() } }
        val ka = FloatArray(n) { 1f }
        val kb = FloatArray(n)
        for (s in still until n - 1) { ka[s + 1] = ka[s] * (1 + a[s]); kb[s + 1] = kb[s] * (1 + a[s]) + b[s] }
        for (s in still downTo 1) { val q = 1 / (1 + a[s - 1]); ka[s - 1] = ka[s] * q; kb[s - 1] = (kb[s] - b[s - 1]) * q }
        val most = (0 until n).maxOf { max(abs(ka[it] * (h / 2f) + kb[it] - h / 2f), abs(-ka[it] * (h / 2f) + kb[it] + h / 2f)) }
        if (most < h * 0.004f || most > h * 0.2f) return f
        val out = IntArray(f.w * f.h)
        val mid = f.h / 2f
        rows(f.h) { y ->
            for (x in 0 until f.w) {
                val u = ((x + 0.5f) / k / sw - 0.5f).coerceIn(0f, n - 1f)
                val i = min(n - 2, u.toInt())
                val t = u - i
                val sy = (y - mid) * (ka[i] * (1 - t) + ka[i + 1] * t) + (kb[i] * (1 - t) + kb[i + 1] * t) * k + mid
                out[y * f.w + x] = if (sy < 0 || sy > f.h - 1) f.px[(if (sy < 0) 0 else f.h - 1) * f.w + x] else {
                    val y0 = min(f.h - 2, sy.toInt())
                    val g = ((sy - y0) * 256).toInt()
                    val p = f.px[y0 * f.w + x]
                    val q = f.px[(y0 + 1) * f.w + x]
                    fun c(m: Int) = ((p shr m and 255) * (256 - g) + (q shr m and 255) * g) shr 8
                    (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
                }
            }
        }
        return Frame(out, f.w, f.h)
    }

    /** 1 where there is print, 0 on paper, on a map of [w] x [h] tiles of [k] points. */
    private fun ink(f: Frame, k: Float, w: Int, h: Int): FloatArray {
        val lum = FloatArray(w * h)
        val c = max(1, k.roundToInt())
        rows(h) { y ->
            for (x in 0 until w) {
                var s = 0
                for (j in 0 until c) for (i in 0 until c) s += f.px[min(f.h - 1, (y * k).toInt() + j) * f.w + min(f.w - 1, (x * k).toInt() + i)] shr 8 and 255
                lum[y * w + x] = s / (c * c).toFloat()
            }
        }
        // Compared with the brightest of the surroundings, so shade near the spine does not count as print.
        val t = 16
        val gw = (w + t - 1) / t
        val gh = (h + t - 1) / t
        val top = FloatArray(gw * gh) { g -> var v = 1f; for (y in g / gw * t until min(h, g / gw * t + t)) for (x in g % gw * t until min(w, g % gw * t + t)) v = max(v, lum[y * w + x]); v }
        return FloatArray(w * h) { ((0.8f - lum[it] / top[it / w / t * gw + it % w / t]) * 4).coerceIn(0f, 1f) }
    }

    /** How far the lines of [q] lie below those of [p] between two heights, and how sure that is; null when there is nothing to compare. */
    private fun shift(p: FloatArray, q: FloatArray, from: Int, to: Int): Pair<Float, Float>? {
        val far = 7
        var sum = 0f
        for (y in from until to) sum += p[y]
        val mean = sum / (to - from)
        if (mean < 0.4f) return null
        val score = FloatArray(2 * far + 1) { d ->
            var pq = 0f
            var pp = 0f
            var qq = 0f
            for (y in from until to) {
                val v = p[y] - mean
                val u = q.getOrElse(y + d - far) { 0f } - mean
                pq += v * u
                pp += v * v
                qq += u * u
            }
            pq / kotlin.math.sqrt(pp * qq + 1e-3f)
        }
        val i = score.indices.maxBy { score[it] }
        if (score[i] < 0.45f || i == 0 || i == 2 * far) return null
        val bend = score[i - 1] - 2 * score[i] + score[i + 1]
        return (i - far + if (bend < 0) 0.5f * (score[i - 1] - score[i + 1]) / bend else 0f) to score[i] * score[i]
    }

    /** A line through the shifts at their heights; points far off it are dropped once. */
    private fun fit(at: List<FloatArray>): Pair<Float, Float> {
        fun line(l: List<FloatArray>): Pair<Float, Float> {
            var s = 0f
            var sx = 0f
            var sy = 0f
            var xx = 0f
            var xy = 0f
            // A faint wish for no change keeps lone readings from tilting the line.
            for ((x, y, g) in l) { s += g; sx += g * x; sy += g * y; xx += g * x * x; xy += g * x * y }
            xx += 4000f
            val d = s * xx - sx * sx
            return if (d < 1e-3f) 0f to sy / s else (s * xy - sx * sy) / d to (sy * xx - sx * xy) / d
        }
        val one = line(at)
        val near = at.filter { abs(it[0] * one.first + one.second - it[1]) < 1.5f }
        return if (near.size == at.size || near.size < 2) one else line(near)
    }

    /** Evens out the readings, the surest ones counting most; strips without any follow the nearest that have some. */
    private fun smooth(v: FloatArray, sure: FloatArray) {
        val c = v.copyOf()
        for (i in v.indices) {
            var r = 2
            while (true) {
                var sum = 0f
                var n = 0f
                for (j in max(0, i - r)..min(v.size - 1, i + r)) { val g = sure[j] / (1 + (i - j) * (i - j)); sum += c[j] * g; n += g }
                if (n > 0) { v[i] = sum / n; break }
                if (++r > v.size) break
            }
        }
    }
}
