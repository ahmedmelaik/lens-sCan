package com.lensscan.app.core

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** MARKER lets the print show through, ERASER paints with the paper's own colour, HIDE is a solid box from corner to corner. PATCH is such a box in the paper's colour, under the signatures and typed text. */
enum class Tip { MARKER, PEN, ERASER, HIDE, PATCH }

/**
 * One line drawn on a page. [pts] are x, y, x, y… over the finished page, 0..1; [size] is its width compared with the
 * page's long side and [ratio] the page's width / height.
 */
data class Trace(val tip: Tip, val color: Int, val size: Float, val ratio: Float, val pts: List<Float>) {
    /** Where it goes when the page makes a quarter turn. */
    fun turned() = copy(ratio = 1 / ratio, pts = pts.chunked(2).flatMap { (x, y) -> listOf(1 - y, x) })

    val box: List<Float> get() {
        val x = pts.filterIndexed { i, _ -> i % 2 == 0 }
        val y = pts.filterIndexed { i, _ -> i % 2 == 1 }
        return listOf(x.min(), y.min(), x.max(), y.max())
    }

    /** The same place on the sheet after its corners moved from [from] to [to]. */
    fun moved(from: Quad, to: Quad): Trace {
        fun go(x: Float, y: Float) = Warp.point(from, 1, 1, x, y).let { Warp.back(to, it.first, it.second) }
        if (tip == Tip.HIDE || tip == Tip.PATCH) {
            val (l, t, r, b) = box
            val c = listOf(go(l, t), go(r, t), go(r, b), go(l, b))
            return copy(pts = listOf(c.minOf { it.first }, c.minOf { it.second }, c.maxOf { it.first }, c.maxOf { it.second }))
        }
        val o = go(0.5f, 0.5f)
        val grown = max(hypot(go(0.6f, 0.5f).first - o.first, go(0.6f, 0.5f).second - o.second), hypot(go(0.5f, 0.6f).first - o.first, go(0.5f, 0.6f).second - o.second)) * 10
        return copy(size = size * grown, pts = pts.chunked(2).flatMap { (x, y) -> go(x, y).toList() })
    }

    /** Whether so much of the word is gone that it must not turn up in copied or searched text. */
    private fun covers(w: Word): Boolean {
        if (tip == Tip.HIDE) { val (l, t, r, b) = box; return w.under(Word("", 0f, l, t, r, b, 0)) > 0.08f }
        if (tip == Tip.PATCH) { val (l, t, r, b) = box; return w.under(Word("", 0f, l, t, r, b, 0)) > 0.5f }
        if (tip != Tip.ERASER) return false
        // Everything measured in parts of the long side.
        val kx = min(1f, ratio)
        val ky = min(1f, 1 / ratio)
        var hit = 0
        for (j in 0..2) for (i in 0..7) {
            val x = (w.l + (w.r - w.l) * (i + 0.5f) / 8) * kx
            val y = (w.t + (w.b - w.t) * (j + 0.5f) / 3) * ky
            if ((0 until max(1, pts.size / 2 - 1)).any { k ->
                    val n = min(k + 1, pts.size / 2 - 1)
                    far(x, y, pts[k * 2] * kx, pts[k * 2 + 1] * ky, pts[n * 2] * kx, pts[n * 2 + 1] * ky) < size / 2
                }) hit++
        }
        return hit >= 7
    }

    private fun far(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val l = dx * dx + dy * dy
        val t = if (l == 0f) 0f else (((x - ax) * dx + (y - ay) * dy) / l).coerceIn(0f, 1f)
        return hypot(x - ax - dx * t, y - ay - dy * t)
    }

    companion object {
        /** The words that can still be read under [all]. */
        fun left(words: List<Word>, all: List<Trace>) = if (all.isEmpty()) words else words.filter { w -> all.none { it.covers(w) } }

        /** Short and the same at every start, to notice changes. */
        fun key(all: List<Trace>) = all.joinToString { "${it.tip.name} ${it.color} ${it.size} ${it.ratio} ${it.pts}" }.let { "${all.size}.${it.length}.${it.hashCode()}" }
    }
}
