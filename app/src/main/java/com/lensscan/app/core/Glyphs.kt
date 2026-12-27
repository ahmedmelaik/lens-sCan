package com.lensscan.app.core

import java.text.Normalizer
import kotlin.math.abs

/** One letter as a file draws it: [x] to [r] along the line, [base] where it stands and [size] of its font, in points from the top left. */
class Glyph(val text: String, val x: Float, val r: Float, val base: Float, val size: Float)

/** Puts the single letters of a printed page together to words and lines, in the order they are read. */
object Glyphs {
    private val latin = Regex("[A-Za-z]")
    private val digits = Regex("[0-9٠-٩][0-9٠-٩.,/:٫٬-]*[0-9٠-٩]|[A-Za-z][A-Za-z0-9.@/_-]*")

    /** [all] in the order they are drawn, on a page of [wide] x [high]. */
    fun words(all: List<Glyph>, wide: Float, high: Float): List<Word> {
        val lines = ArrayList<MutableList<Glyph>>()
        for (g in all) {
            val p = lines.lastOrNull()?.last()
            if (p != null && abs(p.base - g.base) < 0.35f * maxOf(p.size, g.size)) lines.last() += g else lines += mutableListOf(g)
        }
        return lines.map(::split).filter { it.isNotEmpty() }.flatMapIndexed { n, l ->
            l.mapNotNull { w ->
                val size = w.maxOf { it.size }
                val base = w.maxOf { it.base }
                // Something outside the page is not to be read.
                Word(text(w), 100f, w.minOf { it.x } / wide, (base - size * 0.8f) / high, w.maxOf { it.r } / wide, (base + size * 0.22f) / high, n).takeIf { it.text.isNotEmpty() && it.r > 0 && it.l < 1 && it.b > 0 && it.t < 1 }
            }
        }
    }

    /** One line's words, each with its letters from left to right. */
    private fun split(line: List<Glyph>): List<List<Glyph>> {
        val out = ArrayList<MutableList<Glyph>>()
        var end = Float.NEGATIVE_INFINITY
        for (g in marked(line).sortedBy { it.x }) {
            if (g.text.isBlank()) { end = Float.NEGATIVE_INFINITY; continue }
            // Drawn twice to look bold.
            if (out.isNotEmpty() && out.last().takeLast(2).any { it.text == g.text && abs(it.x - g.x) < 0.08f * g.size }) continue
            if (out.isEmpty() || g.x - end > 0.2f * g.size) out += mutableListOf(g) else out.last() += g
            end = maxOf(if (out.last().size == 1) g.r else end, g.r)
        }
        fun arabic(w: List<Glyph>) = w.any { Reading.isArabic(plain(it.text)) }
        fun foreign(w: List<Glyph>) = !arabic(w) && w.any { latin.containsMatchIn(it.text) }
        return if (out.count(::arabic) > out.count(::foreign)) turned(out.reversed(), ::foreign) else turned(out, ::arabic)
    }

    /** Words of the other direction that stand together are read the other way round. Numbers between two of them go along. */
    private fun turned(words: List<List<Glyph>>, other: (List<Glyph>) -> Boolean): List<List<Glyph>> {
        val out = ArrayList<List<Glyph>>()
        var i = 0
        while (i < words.size) {
            if (!other(words[i])) { out += words[i++]; continue }
            var end = i
            var k = i + 1
            while (k < words.size && near(words[k - 1], words[k]) && (other(words[k]) || words[k].all { !it.text[0].isLetter() })) { if (other(words[k])) end = k; k++ }
            out += words.subList(i, end + 1).reversed()
            i = end + 1
        }
        return out
    }

    private fun near(a: List<Glyph>, b: List<Glyph>) = maxOf(b.minOf { it.x } - a.maxOf { it.r }, a.minOf { it.x } - b.maxOf { it.r }) < 1.2f * a[0].size

    /** Vowel signs drawn over a letter are put behind it. */
    private fun marked(line: List<Glyph>): List<Glyph> {
        val (signs, letters) = line.partition { g -> g.text.isNotEmpty() && g.text.all { it.category == CharCategory.NON_SPACING_MARK } }
        if (signs.isEmpty() || letters.isEmpty()) return line
        val on = signs.groupBy { s -> letters.minBy { abs((it.x + it.r) / 2 - (s.x + s.r) / 2) } }
        return letters.map { l -> on[l]?.let { Glyph(l.text + it.joinToString("") { s -> s.text }, l.x, l.r, l.base, l.size) } ?: l }
    }

    /** Letters given by their joined shapes become the plain ones. */
    private fun plain(s: String) = if (s.any { it in '\uFB00'..'\uFDFF' || it in '\uFE70'..'\uFEFE' }) Normalizer.normalize(s, Normalizer.Form.NFKC) else s

    private fun text(w: List<Glyph>): String {
        val all = w.map { plain(it.text) }
        if (all.none(Reading::isArabic)) return Reading.clean(all.joinToString(""))
        // Read from the right, but numbers and Latin names inside from the left.
        var s = all.reversed().joinToString("")
        s = digits.replace(all.joinToString("")).let { found -> found.fold(s) { t, d -> t.replace(d.reversed(), d) } }
        s = Reading.clean(s)
        // Brackets are drawn as seen, not as read.
        if (s.first() in ")]»" && s.none { it in "([«" }) s = flip(s[0]) + s.drop(1)
        else if (s.none { it in ")]»" } && s.indexOfLast { it in "([«" } > s.indexOfLast { it.isLetterOrDigit() }) s = s.map(::flip).joinToString("")
        else if (s.any { it in ")]»" } && s.indexOfFirst { it in ")]»" } < s.indexOfFirst { it in "([«" }) s = s.map(::flip).joinToString("")
        return s
    }

    private fun Regex.replace(s: String) = findAll(s).map { it.value }.filter { it.length > 1 }.toList()

    private fun flip(c: Char) = "()[]«»".indexOf(c).let { if (it < 0) c else "()[]«»"[it xor 1] }
}
