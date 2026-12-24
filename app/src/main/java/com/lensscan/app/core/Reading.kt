package com.lensscan.app.core

/** One word read from a page. The box runs 0..1 over the finished page; [sure] is 0..100. */
class Word(val text: String, val sure: Float, val l: Float, val t: Float, val r: Float, val b: Float, val line: Int) {
    /** How much of this word lies under [o]. */
    fun under(o: Word): Float {
        val w = minOf(r, o.r) - maxOf(l, o.l)
        val h = minOf(b, o.b) - maxOf(t, o.t)
        return if (w <= 0 || h <= 0) 0f else w * h / ((r - l) * (b - t)).coerceAtLeast(1e-9f)
    }
}

/** Works on words the text reader found: picks the better of two readings, writes them out as text, compares them for search. */
object Reading {
    private val signs = Regex("[\u200e\u200f\u202a-\u202e\u2066-\u2069]")
    private val arabic = Regex("[\u0621-\u064a\u0671-\u06d3]")
    private val latin = Regex("[A-Za-z]")
    private val vowels = Regex("[\u064b-\u065f\u0670\u0640]")

    fun isArabic(s: String) = arabic.containsMatchIn(s)

    private fun isLatin(s: String) = latin.containsMatchIn(s)

    fun clean(s: String) = s.replace(signs, "").trim()

    /** Which language to read alone after the reading with both. */
    fun mostlyArabic(both: List<Word>) = both.count { isArabic(it.text) } >= both.count { isLatin(it.text) }

    /**
     * Reading with both languages at once turns some unclear Arabic words into Latin letters, and the other way round.
     * Such strays take the word that [alone], the reading in the page's main language, has in the same place.
     */
    fun merge(both: List<Word>, alone: List<Word>): List<Word> {
        val ar = mostlyArabic(both)
        // A page in one alphabet only: the reading that knows no other is the better one.
        if (!ar && both.count { isArabic(it.text) } < both.count { isLatin(it.text) } * 0.15f) return alone
        fun home(s: String) = if (ar) isArabic(s) else isLatin(s)
        fun stray(s: String) = !home(s) && if (ar) isLatin(s) else isArabic(s)
        val used = HashSet<Word>()
        return both.groupBy { it.line }.values.flatMap { line ->
            val own = line.count { home(it.text) } >= line.count { stray(it.text) }
            line.flatMap { w ->
                if (!stray(w.text) || !(own || w.sure < 50)) return@flatMap listOf(w)
                val c = alone.filter { it.under(w) > 0.5f }
                if (c.none { home(it.text) } || c.minOf { it.sure } < w.sure - 15) return@flatMap listOf(w)
                c.filter { used.add(it) }.map { Word(it.text, it.sure, it.l, it.t, it.r, it.b, w.line) }
            }
        }
    }

    private val number = Regex("[0-9][0-9.,/:-]*[0-9]%?")

    /**
     * The Arabic reader sometimes loses digits of a number (12500 became 0). [latin], the reading in English alone, gets
     * them right, so a clear number of three digits or more there takes the place of whatever differs from it.
     */
    fun numbers(words: List<Word>, latin: List<Word>): List<Word> {
        val sure = latin.filter { w -> w.sure >= 85 && number.matches(w.text) && w.text.count { it.isDigit() } >= 3 }
        val used = HashSet<Word>()
        return words.mapNotNull { w ->
            val n = sure.firstOrNull { w.under(it) > 0.5f }
            when {
                n == null || isArabic(w.text) || w.text.any { it in '٠'..'٩' } -> w
                w.text.count { it.isDigit() } >= n.text.count { it.isDigit() } -> w
                used.add(n) -> Word(n.text, n.sure, n.l, n.t, n.r, n.b, w.line)
                else -> null
            }
        }
    }

    /** Leaves out what is most likely dirt or a drawing, and gives Arabic words their own punctuation. */
    fun tidy(words: List<Word>): List<Word> {
        val good = words.filter { it.text.isNotBlank() && it.sure >= 25 }
        if (good.isEmpty() || good.map { it.sure }.average() < 45) return emptyList()
        return good.groupBy { it.line }.values.flatMap { line ->
            val open = line.any { '«' in it.text }
            line.map { w ->
                if (!isArabic(w.text)) w else {
                    var s = w.text
                    if (s.endsWith(',') || (!open && s.endsWith('»'))) s = s.dropLast(1) + '،'
                    if (s.endsWith(';')) s = s.dropLast(1) + '؛'
                    if (s.endsWith('?')) s = s.dropLast(1) + '؟'
                    Word(s, w.sure, w.l, w.t, w.r, w.b, w.line)
                }
            }
        }
    }

    /** Lines as on the page, with an empty line where the page leaves a larger gap. */
    fun text(words: List<Word>): String {
        val lines = words.groupBy { it.line }.values.toList()
        val out = StringBuilder()
        lines.forEachIndexed { i, l ->
            if (i > 0) {
                val p = lines[i - 1]
                val tall = (l.maxOf { it.b } - l.minOf { it.t }).coerceAtLeast(p.maxOf { it.b } - p.minOf { it.t })
                out.append(if (l.minOf { it.t } - p.maxOf { it.b } > tall * 0.9f) "\n\n" else "\n")
            }
            l.joinTo(out, " ") { it.text }
        }
        return out.toString()
    }

    /** For search: small letters, no vowel signs, and the letters people type for one another made the same. */
    fun fold(s: String): String = s.lowercase().replace(vowels, "").map {
        when (it) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            in '٠'..'٩' -> '0' + (it - '٠')
            '\n' -> ' '
            else -> it
        }
    }.joinToString("")
}
