package com.lensscan.app.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** The ways a page can look. The names are saved, so do not rename them. */
enum class Look {
    /** White paper, crisp text, colours kept: what a flatbed scanner gives. */
    SCAN,

    /** Shadows softened, everything else close to the photo: for pictures and magazines. */
    SOFT,
    GRAY,

    /** Pure black on white. */
    BW,

    /** Black text on white, but stamps, signatures and coloured pens keep their colour. */
    INK,

    /** The photo as it is, only straightened. */
    PHOTO,

    /** A computer screen: no waves, no reflections, colours kept. */
    SCREEN,
}

object Looks {
    private const val STEPS = 1024
    private const val ONE = 768

    private fun ramp(lo: Double, hi: Double, gamma: Double) =
        IntArray(STEPS) { (255 * ((it / ONE.toDouble() - lo) / (hi - lo)).coerceIn(0.0, 1.0).pow(gamma)).roundToInt() }

    private val scan = ramp(0.12, 0.92, 1.12)
    private val gray = ramp(0.10, 0.93, 1.15)
    private val bw = ramp(0.60, 0.82, 1.0)
    private val gentle = ramp(0.03, 1.0, 1.0)

    /** Whitens dark places that reach in from the edges of a book page: the fold's shadow and bits of the table beyond the paper. */
    fun edges(f: Frame): Frame {
        val k = max(1, max(f.w, f.h) / 600)
        val w = (f.w + k - 1) / k
        val h = (f.h + k - 1) / k
        val dark = BooleanArray(w * h) {
            var s = 0
            var n = 0
            for (y in it / w * k until min(f.h, it / w * k + k)) for (x in it % w * k until min(f.w, it % w * k + k)) { s += f.px[y * f.w + x] shr 8 and 255; n++ }
            s < n * 247
        }
        val deep = min(w, h) / 9
        val hit = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var n = 0
        fun add(x: Int, y: Int) { if (x in 0 until w && y in 0 until h && dark[y * w + x] && !hit[y * w + x] && minOf(x, y, w - 1 - x, h - 1 - y) < deep) { hit[y * w + x] = true; queue[n++] = y * w + x } }
        for (x in 0 until w) { add(x, 0); add(x, h - 1) }
        for (y in 0 until h) { add(0, y); add(w - 1, y) }
        if (n == 0) return f
        var at = 0
        while (at < n) { val i = queue[at++]; add(i % w - 1, i / w); add(i % w + 1, i / w); add(i % w, i / w - 1); add(i % w, i / w + 1) }
        for (q in 0 until n) {
            val x = queue[q] % w
            val y = queue[q] / w
            for (yy in max(0, (y - 1) * k) until min(f.h, (y + 2) * k)) for (xx in max(0, (x - 1) * k) until min(f.w, (x + 2) * k)) f.px[yy * f.w + xx] = -1
        }
        return f
    }

    /** [light] and [contrast] run -50..50. With [hands] fingers at the edges turn into paper, except in the plain photo. */
    fun apply(src: Frame, look: Look, light: Int = 0, contrast: Int = 0, hands: Boolean = true): Frame {
        if (look == Look.SCREEN) return adjust(sharpen(Screen.clear(src), 0.8f), light, contrast)
        val mask = if (hands && look != Look.PHOTO) Hands.find(src) else null
        val done = if (look == Look.PHOTO) src else clean(src, look, mask)
        val sharp = when (look) {
            Look.SCAN -> sharpen(done, 0.7f)
            Look.GRAY -> sharpen(done, 0.6f)
            Look.SOFT -> sharpen(done, 0.3f)
            else -> done
        }
        if (look != Look.PHOTO && look != Look.SOFT) tidy(sharp)
        mask?.let { m ->
            rows(sharp.h) { y ->
                for (x in 0 until sharp.w) {
                    val a = m.at(x, y)
                    if (a == 0) continue
                    val i = y * sharp.w + x
                    val p = sharp.px[i]
                    fun c(v: Int) = v + (255 - v) * a / 255
                    sharp.px[i] = argb(c(p shr 16 and 255), c(p shr 8 and 255), c(p and 255))
                }
            }
        }
        return adjust(sharp, light, contrast)
    }

    /**
     * Threads of the table along the edges turn white: dark points that touch the edge and end within a few points.
     * Anything dark that goes on further belongs to the page and stays.
     */
    private fun tidy(f: Frame) {
        val deep = max(4, (max(f.w, f.h) * 0.012f).roundToInt())
        if (min(f.w, f.h) < deep * 6) return
        fun walk(start: Int, step: Int) {
            var n = 0
            var i = start
            while (n < deep && (f.px[i] shr 8 and 255) < 215) { n++; i += step }
            if (n in 1 until deep) for (k in 0 until n) f.px[start + k * step] = -1
        }
        for (x in 0 until f.w) { walk(x, f.w); walk((f.h - 1) * f.w + x, -f.w) }
        for (y in 0 until f.h) { walk(y * f.w, 1); walk(y * f.w + f.w - 1, -1) }
    }

    /** What the sliders do to one tone: v * [first] + [second]. */
    fun line(light: Int, contrast: Int): Pair<Float, Float> {
        val k = if (contrast >= 0) 1 + contrast / 40f else 1 + contrast / 80f
        return k to 128 - 128 * k + light * 1.6f
    }

    private fun adjust(f: Frame, light: Int, contrast: Int): Frame {
        if (light == 0 && contrast == 0) return f
        val (k, add) = line(light, contrast)
        val t = IntArray(256) { (it * k + add).roundToInt().coerceIn(0, 255) }
        val out = IntArray(f.px.size)
        rows(f.h) { y ->
            for (i in y * f.w until (y + 1) * f.w) {
                val p = f.px[i]
                out[i] = argb(t[p shr 16 and 255], t[p shr 8 and 255], t[p and 255])
            }
        }
        return Frame(out, f.w, f.h)
    }

    private fun argb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    /** Divides every point by the colour of the paper around it, which takes away shadows and yellow light. */
    private fun clean(f: Frame, look: Look, hands: Hands.Mask?): Frame {
        val w = f.w
        val h = f.h
        val paper = Paper(f, hands)
        val lum = FloatArray(w * h)
        rows(h) { y ->
            val bg = FloatArray(3)
            for (x in 0 until w) {
                val p = f.px[y * w + x]
                paper.at(x, y, bg)
                lum[y * w + x] = min(1f, (p shr 16 and 255) / (bg[0] + 1) * 0.3f + (p shr 8 and 255) / (bg[1] + 1) * 0.59f + (p and 255) / (bg[2] + 1) * 0.11f)
            }
        }
        val shade = Shade(lum, w, h).takeIf { it.any }
        val out = IntArray(w * h)
        rows(h) { y ->
            val bg = FloatArray(3)
            for (x in 0 until w) {
                val i = y * w + x
                val p = f.px[i]
                paper.at(x, y, bg)
                if (shade != null) { val s = shade.at(x, y); bg[0] *= s; bg[1] *= s; bg[2] *= s }
                val r = (p shr 16 and 255) / (bg[0] + 1)
                val g = (p shr 8 and 255) / (bg[1] + 1)
                val b = (p and 255) / (bg[2] + 1)
                out[i] = when (look) {
                    Look.SCAN -> {
                        val cr = scan[idx(r)]
                        val cg = scan[idx(g)]
                        val cb = scan[idx(b)]
                        val l = (cr * 77 + cg * 151 + cb * 28) shr 8
                        // Blue ink and red stamps get a little more colour; the faint tint of creases and warm light is dropped.
                        val c = max(cr, max(cg, cb)) - min(cr, min(cg, cb))
                        val k = min(320, c * 320 / 44)
                        argb((l + ((cr - l) * k shr 8)).coerceIn(0, 255), (l + ((cg - l) * k shr 8)).coerceIn(0, 255), (l + ((cb - l) * k shr 8)).coerceIn(0, 255))
                    }
                    Look.SOFT -> argb(gentle[idx(r * 0.75f + 0.25f * (p shr 16 and 255) / 255f)], gentle[idx(g * 0.75f + 0.25f * (p shr 8 and 255) / 255f)], gentle[idx(b * 0.75f + 0.25f * (p and 255) / 255f)])
                    Look.INK -> {
                        val v = bw[idx(r * 0.3f + g * 0.59f + b * 0.11f)]
                        val chroma = max(r, max(g, b)) - min(r, min(g, b))
                        val k = ((chroma - 0.16f) / 0.14f).coerceIn(0f, 1f)
                        if (k == 0f) argb(v, v, v) else {
                            val cr = scan[idx(r)]
                            val cg = scan[idx(g)]
                            val cb = scan[idx(b)]
                            val l = (cr * 77 + cg * 151 + cb * 28) shr 8
                            fun mix(c: Int) = (v + ((l + (c - l) * 3 / 2).coerceIn(0, 255) - v) * k).toInt()
                            argb(mix(cr), mix(cg), mix(cb))
                        }
                    }
                    else -> {
                        val v = (if (look == Look.BW) bw else gray)[idx(r * 0.3f + g * 0.59f + b * 0.11f)]
                        argb(v, v, v)
                    }
                }
            }
        }
        return Frame(out, w, h)
    }

    private fun idx(v: Float) = min(STEPS - 1, (v * ONE).toInt())

    /** Adds back what a small blur takes away; very small differences (paper grain) are left alone. */
    private fun sharpen(f: Frame, amount: Float): Frame {
        val w = f.w
        val h = f.h
        val lum = IntArray(w * h)
        rows(h) { y -> for (i in y * w until (y + 1) * w) { val p = f.px[i]; lum[i] = ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 151 + (p and 255) * 28) shr 8 } }
        val out = f.px.copyOf()
        rows(h) { y ->
            if (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val blur = (lum[i - w - 1] + lum[i - w + 1] + lum[i + w - 1] + lum[i + w + 1] + 2 * (lum[i - w] + lum[i + w] + lum[i - 1] + lum[i + 1]) + 4 * lum[i]) shr 4
                val d = lum[i] - blur
                if (d > 4 || d < -4) {
                    val a = (d * amount * 2).toInt()
                    val p = f.px[i]
                    out[i] = argb(((p shr 16 and 255) + a).coerceIn(0, 255), ((p shr 8 and 255) + a).coerceIn(0, 255), ((p and 255) + a).coerceIn(0, 255))
                }
            }
        }
        return Frame(out, w, h)
    }

    /** Colour of the empty paper over the page: a bright value for each tile, spread over dark tiles and smoothed. */
    private class Paper(f: Frame, private val hands: Hands.Mask?) {
        private val t = max(6, (max(f.w, f.h) / 48f).roundToInt())
        private val gw = (f.w + t - 1) / t
        private val gh = (f.h + t - 1) / t
        private val maps = Array(3) { c -> build(f, 16 - 8 * c) }

        private fun build(f: Frame, shift: Int): FloatArray {
            var m = FloatArray(gw * gh)
            val step = if (t > 16) 2 else 1
            val first = m
            rows(gh) { gy ->
                val hist = IntArray(256)
                for (gx in 0 until gw) {
                    hist.fill(0)
                    var n = 0
                    for (y in gy * t until min(f.h, gy * t + t) step step) for (x in gx * t until min(f.w, gx * t + t) step step) {
                        // The colour of a finger says nothing about the paper beside it.
                        if (hands != null && hands.at(x, y) > 0) continue
                        hist[f.px[y * f.w + x] shr shift and 255]++
                        n++
                    }
                    var k = n * 0.2f
                    var v = if (n == 0) 0 else 255
                    while (v > 0) { k -= hist[v]; if (k <= 0) break; v-- }
                    first[gy * gw + gx] = v.toFloat()
                }
            }
            val top = m.sortedArray()[(m.size * 0.8f).toInt().coerceAtMost(m.size - 1)]
            fun pass(fn: ((Int, Int) -> Float, Int, Int) -> Float) {
                val from = m
                val at = { x: Int, y: Int -> from[y.coerceIn(0, gh - 1) * gw + x.coerceIn(0, gw - 1)] }
                m = FloatArray(gw * gh) { fn(at, it % gw, it / gw) }
            }
            pass { at, x, y ->
                var v = top * 0.42f
                for (j in -1..1) for (i in -1..1) v = max(v, at(x + i, y + j))
                v
            }
            repeat(2) {
                pass { at, x, y ->
                    var v = 0f
                    for (j in -1..1) for (i in -1..1) v += at(x + i, y + j)
                    v / 9
                }
            }
            return m
        }

        fun at(x: Int, y: Int, out: FloatArray) {
            val v = ((y + 0.5f) / t - 0.5f).coerceIn(0f, gh - 1f)
            val u = ((x + 0.5f) / t - 0.5f).coerceIn(0f, gw - 1f)
            val y0 = v.toInt()
            val x0 = u.toInt()
            val fy = v - y0
            val fx = u - x0
            val y1 = min(gh - 1, y0 + 1)
            val x1 = min(gw - 1, x0 + 1)
            for (c in 0..2) {
                val m = maps[c]
                out[c] = (m[y0 * gw + x0] * (1 - fx) + m[y0 * gw + x1] * fx) * (1 - fy) + (m[y1 * gw + x0] * (1 - fx) + m[y1 * gw + x1] * fx) * fy
            }
        }
    }
}
