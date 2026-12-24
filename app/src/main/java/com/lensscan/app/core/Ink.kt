package com.lensscan.app.core

import kotlin.math.max
import kotlin.math.min

/** Lifts a signature or a stamp off its paper. */
object Ink {
    /** [f] is ink on white paper, as [Look.INK] leaves it. Returns the ink alone on nothing, cut to its size; null when there is hardly any. */
    fun lift(f: Frame): Frame? {
        val a = IntArray(f.w * f.h) { i ->
            val c = f.px[i]
            val low = min(c shr 16 and 255, min(c shr 8 and 255, c and 255))
            ((255 - low - 28) * 255 / 190).coerceIn(0, 255)
        }
        // A row or column counts only with several dark points, so that dust does not widen the cut.
        val least = max(2, max(f.w, f.h) / 400)
        val cols = IntArray(f.w)
        val rows = IntArray(f.h)
        for (y in 0 until f.h) for (x in 0 until f.w) if (a[y * f.w + x] > 110) { cols[x]++; rows[y]++ }
        val l = cols.indexOfFirst { it >= least }
        val r = cols.indexOfLast { it >= least }
        val t = rows.indexOfFirst { it >= least }
        val b = rows.indexOfLast { it >= least }
        if (l < 0 || t < 0 || r - l < 8 || b - t < 4) return null
        val m = max(3, (r - l) / 60)
        val x0 = max(0, l - m)
        val y0 = max(0, t - m)
        val w = min(f.w - 1, r + m) - x0 + 1
        val h = min(f.h - 1, b + m) - y0 + 1
        return Frame(IntArray(w * h) {
            val i = (y0 + it / w) * f.w + x0 + it % w
            val k = a[i]
            if (k == 0) 0 else {
                val c = f.px[i]
                // What the ink must be so that over white paper it looks as before.
                fun un(v: Int) = (255 - (255 - v) * 255 / k).coerceIn(0, 255)
                (k shl 24) or (un(c shr 16 and 255) shl 16) or (un(c shr 8 and 255) shl 8) or un(c and 255)
            }
        }, w, h)
    }
}
