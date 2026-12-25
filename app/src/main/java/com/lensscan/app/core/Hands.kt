package com.lensscan.app.core

import kotlin.math.max
import kotlin.math.min

/** Finds fingers that hold the sheet: smooth skin-coloured shapes coming in from an edge. */
object Hands {
    private const val SIDE = 240

    /** How much of each point is hand, 0..255, on a small map of [w] x [h] tiles of [k] points. */
    internal class Mask(val a: IntArray, val w: Int, val h: Int, val k: Float) {
        fun at(x: Int, y: Int): Int {
            val u = ((x + 0.5f) / k - 0.5f).coerceIn(0f, w - 1f)
            val v = ((y + 0.5f) / k - 0.5f).coerceIn(0f, h - 1f)
            val x0 = u.toInt()
            val y0 = v.toInt()
            val x1 = min(w - 1, x0 + 1)
            val y1 = min(h - 1, y0 + 1)
            val fx = u - x0
            val fy = v - y0
            return ((a[y0 * w + x0] * (1 - fx) + a[y0 * w + x1] * fx) * (1 - fy) + (a[y1 * w + x0] * (1 - fx) + a[y1 * w + x1] * fx) * fy).toInt()
        }
    }

    internal fun find(f: Frame): Mask? {
        val k = max(f.w, f.h) / SIDE.toFloat()
        if (k < 1) return null
        val w = (f.w / k).toInt()
        val h = (f.h / k).toInt()
        val r = FloatArray(w * h)
        val g = FloatArray(w * h)
        val b = FloatArray(w * h)
        val n = max(1, k.toInt())
        rows(h) { y ->
            for (x in 0 until w) {
                var sr = 0
                var sg = 0
                var sb = 0
                for (j in 0 until n) for (i in 0 until n) {
                    val p = f.px[min(f.h - 1, (y * k).toInt() + j) * f.w + min(f.w - 1, (x * k).toInt() + i)]
                    sr += p shr 16 and 255
                    sg += p shr 8 and 255
                    sb += p and 255
                }
                val m = (n * n).toFloat()
                r[y * w + x] = sr / m
                g[y * w + x] = sg / m
                b[y * w + x] = sb / m
            }
        }
        // Yellow lamps make the paper itself look like skin, so colours are taken against the paper's.
        fun paper(c: FloatArray) = c.sortedArray()[(c.size * 0.7f).toInt()].coerceAtLeast(40f)
        val pr = paper(r)
        val pg = paper(g)
        val pb = paper(b)
        var skin = BooleanArray(w * h) {
            val cr = r[it] / pr
            val cg = g[it] / pg
            val cb = b[it] / pb
            // From very light to dark skin the red share leads and blue comes last, by a good part but not all the way.
            cr > 0.16f && cr > cg * 1.12f && cg > cb * 0.98f && cr - cb > cr * 0.2f && cg > cr * 0.42f && cb > cr * 0.22f && cr < 1.25f
        }
        val solid = skin
        // Letters, pens and stamps are thinner than a finger and vanish here.
        repeat(3) { skin = grow(skin, w, h, false) }
        repeat(3) { skin = grow(skin, w, h, true) }
        for (i in skin.indices) skin[i] = skin[i] && solid[i]
        val seen = BooleanArray(w * h)
        var keep = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var any = false
        for (s in skin.indices) {
            if (!skin[s] || seen[s]) continue
            var at = 0
            var c = 0
            queue[c++] = s
            seen[s] = true
            val edge = IntArray(4)
            while (at < c) {
                val i = queue[at++]
                val x = i % w
                val y = i / w
                if (x < 2) edge[0]++
                if (x >= w - 2) edge[1]++
                if (y < 2) edge[2]++
                if (y >= h - 2) edge[3]++
                for (j in intArrayOf(if (x > 0) i - 1 else i, if (x < w - 1) i + 1 else i, if (y > 0) i - w else i, if (y < h - 1) i + w else i)) if (skin[j] && !seen[j]) { seen[j] = true; queue[c++] = j }
            }
            val touch = edge.max()
            // A strip along a whole side is a coloured border, and a large area a picture.
            val side = if (edge[0] == touch || edge[1] == touch) h else w
            if (touch < 8 || touch / 2 > side * 0.4f || c > w * h * 0.12f || c < 60) continue
            any = true
            for (q in 0 until c) keep[queue[q]] = true
        }
        if (!any) return null
        // The nail, the rim and the narrow shadow beside a finger go with it.
        repeat(4) { keep = grow(keep, w, h, true) }
        val a = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var v = 0
            for (j in -1..1) for (i in -1..1) if (keep[(y + j).coerceIn(0, h - 1) * w + (x + i).coerceIn(0, w - 1)]) v++
            a[y * w + x] = if (keep[y * w + x]) 255 else v * 255 / 9
        }
        return Mask(a, w, h, k)
    }

    /** Wider or, with [on] false, narrower by one point. Beyond the edge everything is as at the edge. */
    private fun grow(a: BooleanArray, w: Int, h: Int, on: Boolean) = BooleanArray(a.size) { i ->
        val x = i % w
        val y = i / w
        val hit = a[i] == on || a[y * w + max(0, x - 1)] == on || a[y * w + min(w - 1, x + 1)] == on || a[max(0, y - 1) * w + x] == on || a[min(h - 1, y + 1) * w + x] == on
        hit == on
    }
}
