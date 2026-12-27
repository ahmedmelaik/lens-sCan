package com.lensscan.app.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Makes the photo of a computer screen clear: the coloured waves of its dots go, letters stay sharp, white is white again
 * and evenly lit. Dark windows stay dark, so nothing here takes the page for paper.
 */
internal object Screen {
    /** Side of the squares the smoothing is worked out on. */
    private const val STEP = 4

    fun clear(src: Frame): Frame {
        val w = src.w
        val h = src.h
        if (min(w, h) < STEP * 8) return src
        val f = soften(src)
        val gw = (w + STEP - 1) / STEP
        val gh = (h + STEP - 1) / STEP
        // Means over the squares: brightness, its square, both colour differences, and each of them times the brightness.
        val m = Array(6) { FloatArray(gw * gh) }
        rows(gh) { gy ->
            for (gx in 0 until gw) {
                val sum = FloatArray(6)
                var n = 0
                for (y in gy * STEP until min(h, gy * STEP + STEP)) for (x in gx * STEP until min(w, gx * STEP + STEP)) {
                    val p = f[y * w + x]
                    val l = lum(p)
                    val b = (p and 255) - l
                    val r = (p shr 16 and 255) - l
                    sum[0] += l; sum[1] += l * l; sum[2] += b; sum[3] += b * l; sum[4] += r; sum[5] += r * l
                    n++
                }
                for (k in 0..5) m[k][gy * gw + gx] = sum[k] / n
            }
        }
        val reach = max(1, (max(w, h) / 1200f).roundToInt())
        for (k in 0..5) m[k] = mean(m[k], gw, gh, reach)
        // In every neighbourhood each value is taken as a line over the brightness: flat where only waves are, steep at letters.
        val line = Array(6) { FloatArray(gw * gh) }
        rows(gh) { gy ->
            for (i in gy * gw until (gy + 1) * gw) {
                val l = m[0][i]
                val v = max(0f, m[1][i] - l * l)
                val a = v / (v + WAVES)
                line[0][i] = a
                line[1][i] = l * (1 - a)
                for (c in 0..1) {
                    val k = (m[3 + 2 * c][i] - l * m[2 + 2 * c][i]) / (v + WAVES)
                    line[2 + 2 * c][i] = k
                    line[3 + 2 * c][i] = m[2 + 2 * c][i] - k * l
                }
            }
        }
        for (k in 0..5) line[k] = mean(line[k], gw, gh, 1)

        val light = Light(m, gw, gh, f)
        val out = IntArray(w * h)
        rows(h) { y ->
            val at = FloatArray(6)
            val white = FloatArray(3)
            val v = ((y + 0.5f) / STEP - 0.5f).coerceIn(0f, gh - 1f)
            val y0 = v.toInt()
            val fy = v - y0
            val low = y0 * gw
            val next = min(gh - 1, y0 + 1) * gw
            for (x in 0 until w) {
                val u = ((x + 0.5f) / STEP - 0.5f).coerceIn(0f, gw - 1f)
                val x0 = u.toInt()
                val x1 = min(gw - 1, x0 + 1)
                val fx = u - x0
                for (k in 0..5) { val g = line[k]; at[k] = (g[low + x0] * (1 - fx) + g[low + x1] * fx) * (1 - fy) + (g[next + x0] * (1 - fx) + g[next + x1] * fx) * fy }
                val l0 = lum(f[y * w + x])
                val l = at[0] * l0 + at[1]
                val b = l + at[2] * l0 + at[3]
                val r = l + at[4] * l0 + at[5]
                val g = (l - 0.3f * r - 0.11f * b) / 0.59f
                light.at((x + 0.5f) / w, (y + 0.5f) / h, white)
                out[y * w + x] = (255 shl 24) or (light.tone(r / white[0]) shl 16) or (light.tone(g / white[1]) shl 8) or light.tone(b / white[2])
            }
        }
        return Frame(out, w, h)
    }

    /** How strong the waves may be, squared: anything weaker than this is smoothed away. */
    private const val WAVES = 130f

    private fun lum(p: Int) = (p shr 16 and 255) * 0.3f + (p shr 8 and 255) * 0.59f + (p and 255) * 0.11f

    /** A light blur, enough for the dots themselves. */
    private fun soften(f: Frame): IntArray {
        val w = f.w
        val h = f.h
        val out = IntArray(w * h)
        rows(h) { y ->
            val up = max(0, y - 1) * w
            val low = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val a = max(0, x - 1)
                val b = min(w - 1, x + 1)
                var p = 255 shl 24
                for (s in 0..16 step 8) {
                    fun c(i: Int) = f.px[i] shr s and 255
                    val v = c(up + a) + c(up + b) + c(low + a) + c(low + b) + 2 * (c(up + x) + c(low + x) + c(y * w + a) + c(y * w + b)) + 4 * c(y * w + x)
                    p = p or (v + 8 shr 4 shl s)
                }
                out[y * w + x] = p
            }
        }
        return out
    }

    /** The mean of the squares up to [r] away, across and then down. */
    private fun mean(from: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val mid = FloatArray(w * h)
        rows(h) { y -> for (x in 0 until w) { var s = 0f; for (i in -r..r) s += from[y * w + (x + i).coerceIn(0, w - 1)]; mid[y * w + x] = s / (2 * r + 1) } }
        val out = FloatArray(w * h)
        rows(h) { y -> for (i in -r..r) { val o = (y + i).coerceIn(0, h - 1) * w; for (x in 0 until w) out[y * w + x] += mid[o + x] / (2 * r + 1) } }
        return out
    }

    /**
     * What white looks like at each place: a gently curved surface through the brightest parts, one for each colour.
     * On a dark screen only the letters are bright; then they are white, and the light is taken as the same everywhere.
     */
    private class Light(m: Array<FloatArray>, gw: Int, gh: Int, px: IntArray) {
        private val by = Array(3) { FloatArray(6) }
        private val dark: Float
        private val gain: Float

        init {
            val l = m[0]
            val sorted = l.copyOf().also { it.sort() }
            val top = sorted[(sorted.size * 0.985f).toInt().coerceAtMost(sorted.size - 1)]
            fun red(i: Int) = l[i] + m[4][i]
            fun blue(i: Int) = l[i] + m[2][i]
            fun green(i: Int) = (l[i] - 0.3f * red(i) - 0.11f * blue(i)) / 0.59f
            val colour = arrayOf(::red, ::green, ::blue)
            // The light falls off towards the corners, so there white may be a good deal darker.
            var pick = l.indices.filter { l[it] > top * 0.74f }
            val tones = IntArray(256)
            for (i in px.indices step 7) tones[px[i] shr 8 and 255]++
            var peak = 255
            var n = 0
            while (peak > 0) { n += tones[peak]; if (n > px.size / 7 * 0.004f) break; peak-- }
            val wide = pick.size > l.size / 7 && top > peak * 0.8f && top > 90
            for (round in 0..2) {
                val fit = Fit()
                for (i in pick) fit.add((i % gw + 0.5f) / gw, (i / gw + 0.5f) / gh, FloatArray(3) { colour[it](i) })
                for (c in 0..2) by[c] = if (wide) fit.solve(c) else floatArrayOf(max(120f, peak * 1.05f), 0f, 0f, 0f, 0f, 0f)
                // Grey bars and coloured boxes lie under the surface and drop out.
                val w = FloatArray(3)
                if (wide) pick = pick.filter { at((it % gw + 0.5f) / gw, (it / gw + 0.5f) / gh, w); green(it) > w[1] * 0.955f }.ifEmpty { pick }
            }
            val w = FloatArray(3)
            val part = FloatArray(l.size) { at((it % gw + 0.5f) / gw, (it / gw + 0.5f) / gh, w); green(it) / w[1] }.also { it.sort() }
            // Reflections lift black.
            dark = if (wide) part[(part.size * 0.004f).toInt()].coerceIn(0f, 0.22f) else (part[part.size / 10] * 0.7f).coerceIn(0f, 0.22f)
            gain = 1 / (0.975f - dark)
        }

        fun at(x: Float, y: Float, out: FloatArray) {
            for (c in 0..2) { val k = by[c]; out[c] = max(40f, k[0] + k[1] * x + k[2] * y + k[3] * x * x + k[4] * x * y + k[5] * y * y) }
        }

        fun tone(v: Float) = ((v - dark) * gain * 255).roundToInt().coerceIn(0, 255)
    }

    /** Least squares for a surface of the second degree, three colours at once. */
    private class Fit {
        private val a = Array(6) { DoubleArray(6) }
        private val b = Array(3) { DoubleArray(6) }

        fun add(x: Float, y: Float, v: FloatArray) {
            val t = doubleArrayOf(1.0, x.toDouble(), y.toDouble(), (x * x).toDouble(), (x * y).toDouble(), (y * y).toDouble())
            for (i in 0..5) { for (j in 0..5) a[i][j] += t[i] * t[j]; for (c in 0..2) b[c][i] += t[i] * v[c] }
        }

        private fun mean(c: Int) = (b[c][0] / max(1.0, a[0][0])).toFloat()

        fun solve(c: Int): FloatArray {
            val m = Array(6) { i -> DoubleArray(7) { j -> if (j < 6) a[i][j] + (if (i == j && i > 0) a[0][0] * 1e-4 else 0.0) else b[c][i] } }
            for (i in 0..5) {
                val p = (i..5).maxBy { kotlin.math.abs(m[it][i]) }
                val t = m[i]; m[i] = m[p]; m[p] = t
                if (kotlin.math.abs(m[i][i]) < 1e-9) return floatArrayOf(mean(c), 0f, 0f, 0f, 0f, 0f)
                for (r in 0..5) if (r != i) { val k = m[r][i] / m[i][i]; for (j in i..6) m[r][j] -= k * m[i][j] }
            }
            return FloatArray(6) { (m[it][6] / m[it][it]).toFloat() }
        }
    }
}
