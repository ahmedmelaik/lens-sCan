package com.lensscan.app.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What is left of a shadow after the page was divided by its paper colour: the band along a hard edge, as a phone or an
 * arm throws it. Shadows fade in over some distance while printed areas start at once, and that is how they are told apart.
 */
internal class Shade(private val lum: FloatArray, private val w: Int, private val h: Int) {
    private val t = max(5, (max(w, h) / 200f).roundToInt())
    private val gw = (w + t - 1) / t
    private val gh = (h + t - 1) / t
    private val map: FloatArray

    /** False when the page has no such shadow. */
    var any = false
        private set

    init {
        val bright = FloatArray(gw * gh)
        val inky = BooleanArray(gw * gh)
        rows(gh) { gy ->
            val v = FloatArray(t * t)
            for (gx in 0 until gw) {
                var n = 0
                for (y in gy * t until min(h, gy * t + t)) for (x in gx * t until min(w, gx * t + t)) v[n++] = lum[y * w + x]
                var most = 0f
                for (y in gy * t until min(h, gy * t + t)) for (x in gx * t until min(w, gx * t + t)) {
                    if (x + 3 < w) most = max(most, abs(lum[y * w + x] - lum[y * w + x + 3]))
                    if (y + 3 < h) most = max(most, abs(lum[y * w + x] - lum[(y + 3) * w + x]))
                }
                inky[gy * gw + gx] = most > 0.16f
                v.sort(0, n)
                bright[gy * gw + gx] = v[(n * 0.85f).toInt().coerceAtMost(n - 1)]
            }
        }
        // Tiles with print in them take the paper of their neighbours: widened, then narrowed again.
        val wide = turn(turn(bright, true), false)
        val closed = FloatArray(gw * gh) { if (inky[it]) wide[it] else bright[it] }
        val kind = regions(closed)
        val m = FloatArray(gw * gh) { if (kind[it]) closed[it].coerceIn(0.3f, 1f) else 1f }
        map = blur(m)
    }

    private fun turn(a: FloatArray, up: Boolean) = FloatArray(a.size) { i ->
        var v = a[i]
        val x = i % gw
        val y = i / gw
        for (yy in max(0, y - 1)..min(gh - 1, y + 1)) for (xx in max(0, x - 1)..min(gw - 1, x + 1)) v = if (up) max(v, a[yy * gw + xx]) else min(v, a[yy * gw + xx])
        v
    }

    /** True for the tiles of dark areas whose borders are soft. */
    private fun regions(a: FloatArray): BooleanArray {
        val dark = BooleanArray(a.size) { a[it] < 0.94f }
        val seen = BooleanArray(a.size)
        val out = BooleanArray(a.size)
        val queue = IntArray(a.size)
        for (s in a.indices) {
            if (!dark[s] || seen[s]) continue
            var n = 0
            var at = 0
            queue[n++] = s
            seen[s] = true
            val sharp = ArrayList<Float>()
            while (at < n) {
                val i = queue[at++]
                val x = i % gw
                val y = i / gw
                for (k in 0..3) {
                    val xx = x + (if (k == 0) 1 else if (k == 1) -1 else 0)
                    val yy = y + (if (k == 2) 1 else if (k == 3) -1 else 0)
                    if (xx !in 0 until gw || yy !in 0 until gh) continue
                    val j = yy * gw + xx
                    if (dark[j]) { if (!seen[j]) { seen[j] = true; queue[n++] = j } } else step(x, y, xx - x, yy - y)?.let { sharp += it }
                }
            }
            if (n < 6) continue
            sharp.sort()
            if (sharp.isEmpty() || sharp[sharp.size / 2] < 0.5f) { any = true; for (q in 0 until n) out[queue[q]] = true }
        }
        return out
    }

    /** How much of the change across a border happens within a few points: near 1 for print, small for shadows. */
    private fun step(gx: Int, gy: Int, dx: Int, dy: Int): Float? {
        val len = t * 4
        val v = FloatArray(len)
        val line = FloatArray(t)
        for (k in 0 until len) {
            val d = k - t - t / 2
            var n = 0
            for (s in 0 until t) {
                val x = if (dx != 0) gx * t + t / 2 + dx * d else gx * t + s
                val y = if (dy != 0) gy * t + t / 2 + dy * d else gy * t + s
                if (x in 0 until w && y in 0 until h) line[n++] = lum[y * w + x]
            }
            if (n < t / 2) return null
            line.sort(0, n)
            v[k] = line[(n * 0.7f).toInt()]
        }
        val total = v.max() - v.min()
        if (total < 0.05f) return null
        var most = 0f
        for (k in 3 until len) most = max(most, abs(v[k] - v[k - 3]))
        return most / total
    }

    private fun blur(a: FloatArray) = FloatArray(a.size) { i ->
        var v = 0f
        var n = 0f
        val x = i % gw
        val y = i / gw
        for (j in -1..1) for (k in -1..1) {
            val s = (2 - abs(j)) * (2 - abs(k)).toFloat()
            v += a[(y + j).coerceIn(0, gh - 1) * gw + (x + k).coerceIn(0, gw - 1)] * s
            n += s
        }
        v / n
    }

    fun at(x: Int, y: Int): Float {
        val v = ((y + 0.5f) / t - 0.5f).coerceIn(0f, gh - 1f)
        val u = ((x + 0.5f) / t - 0.5f).coerceIn(0f, gw - 1f)
        val y0 = v.toInt()
        val x0 = u.toInt()
        val y1 = min(gh - 1, y0 + 1)
        val x1 = min(gw - 1, x0 + 1)
        val fx = u - x0
        val fy = v - y0
        return (map[y0 * gw + x0] * (1 - fx) + map[y0 * gw + x1] * fx) * (1 - fy) + (map[y1 * gw + x0] * (1 - fx) + map[y1 * gw + x1] * fx) * fy
    }
}
