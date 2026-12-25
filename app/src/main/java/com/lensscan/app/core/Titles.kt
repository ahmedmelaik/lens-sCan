package com.lensscan.app.core

/** Finds what a paper could be called: its heading, its subject line, what kind of paper it is or who it comes from. */
object Titles {
    /** [good]: sure enough to be used without asking. */
    class Idea(val text: String, val score: Float, val good: Boolean)

    private fun set(s: String) = s.split(' ').map(Reading::fold).toSet()

    private val kinds = set(
        "فاتورة إيصال عقد اتفاقية شهادة تقرير خطاب إقرار استمارة نموذج طلب كشف بيان عرض محضر قرار إعلان جدول توكيل وصفة روشتة سند مذكرة رخصة تصريح ميزانية إشعار إفادة تعهد " +
            "invoice receipt contract agreement certificate report letter form application statement quotation quote minutes notice schedule prescription memo license permit bill order policy resume",
    )
    private val senders = set("شركة مؤسسة وزارة جامعة بنك مصرف مستشفى مدرسة هيئة جمعية نقابة company ltd inc llc university bank hospital school ministry")
    private val subject = Regex("^(?:ال)?موضوع\\s*[:/]\\s*|^(?:subject|re)\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val address = Regex("^(?:إلى |الى )?(?:السادة|الساده|السيد|السيدة|الأستاذ|الاستاذ)(?:\\s*/)?\\s+")
    private val greeting = Regex("بسم الله|السلام عليكم|تحيه طيبه|وبعد|^dear |^to whom|@|www\\.|https?:|^page |^وتفضلوا|^المدير|^yours |^sincerely|^صفحه ")

    /** Words a name should not end with. */
    private val loose = set("في من إلى على عن مع أو و رقم تاريخ of for the and to in on at a an by with no no. number date")
    private val edges = charArrayOf(' ', '.', ',', '،', '؛', ';', ':', '-', '–', '—', '_', '|', '/', '\\', '"', '“', '”', '‘', '’', '\'', '«', '»', '*', '•', '(', '[', '=', '~')

    /** The best three, best first. */
    fun ideas(words: List<Word>): List<Idea> {
        val lines = words.groupBy { it.line }.values.toList()
        if (lines.isEmpty()) return emptyList()
        // The usual height of a word, so that a tall smudge does not make a heading of its line.
        fun tall(l: List<Word>) = l.map { it.b - it.t }.sorted()[l.size / 2]
        val usual = lines.map(::tall).sorted()[lines.size / 2].coerceAtLeast(1e-4f)
        // A line close under a long one goes on with its sentence.
        fun near(a: List<Word>, b: List<Word>) = b.minOf { it.t } - a.maxOf { it.b } < maxOf(tall(a), tall(b)) * 1.1f && b.minOf { it.t } > a.minOf { it.t }
        // Two short large lines, one under the other, are one heading.
        fun big(l: List<Word>) = l.size <= 3 && tall(l) > usual * 1.6f
        val whole = ArrayList<List<Word>>()
        val runs = HashSet<List<Word>>()
        lines.forEachIndexed { i, l ->
            val p = lines.getOrNull(i - 1)
            val last = whole.lastOrNull()
            if (p != null && last != null && big(p) && big(l) && last.size + l.size <= 5 && near(p, l) && tall(l) / tall(p) in 0.75f..1.33f && Reading.isArabic(l[0].text) == Reading.isArabic(p[0].text)) whole[whole.size - 1] = last + l
            else { whole += l; if (p != null && p.size >= 7 && near(p, l)) runs += l }
        }
        return whole.mapNotNull { l ->
            val top = l.minOf { it.t }
            val line = l.joinToString(" ") { it.text }.trim(*edges)
            val sure = l.map { it.sure }.average()
            if (top > 0.6f || sure < 60) return@mapNotNull null
            val about = subject.containsMatchIn(line)
            val to = address.containsMatchIn(line)
            val name = short(line.replace(subject, "").replace(address, "")) ?: return@mapNotNull null
            val first = name.split(' ').take(3).map { Reading.fold(it).trim(*edges) }.flatMap { listOf(it, it.removePrefix("ال")) }
            var score = (1 - top) + ((tall(l) / usual).coerceIn(0.5f, 3f) - 1) * 1.5f
            if (about) score += 4
            if (first.any { it in kinds }) score += 2 else if (to || first.any { it in senders }) score += 1
            // A long line is running text.
            if (!about && !to && l.size > 8) score -= 2
            if (!about && l in runs) score -= 1.5f
            if (name.length < 5) score -= 1
            Idea(name, score, score >= 1.3f && sure >= 72)
        }.filter { it.score > 0.9f }.sortedByDescending { it.score }.distinctBy { Reading.fold(it.text) }.take(3)
    }

    /** Up to six words of the line, ending where its first part ends. Null when nothing is left to call a paper by. */
    private fun short(line: String): String? {
        val part = line.split(Regex("[،,؛;|]|\\s[-–—]\\s|:(?=\\s|$)")).map { it.trim(*edges) }.firstOrNull { it.length > 2 } ?: return null
        if (greeting.containsMatchIn(Reading.fold(part))) return null
        val out = ArrayList<String>()
        for (w in part.split(' ').filter { x -> x.any { it.isLetterOrDigit() } }) if (out.size < 6 && out.sumOf { it.length + 1 } + w.length <= 48) out += w else break
        while (out.isNotEmpty() && (Reading.fold(out.last()) in loose || out.last().length == 1 && !out.last()[0].isDigit())) out.removeAt(out.size - 1)
        val s = out.joinToString(" ").trim(*edges)
        val letters = s.count { it.isLetter() }
        return s.takeIf { letters >= 3 && letters >= s.count { !it.isWhitespace() } * 0.55f && out.any { w -> w.count { it.isLetter() } >= 3 } }
    }
}
