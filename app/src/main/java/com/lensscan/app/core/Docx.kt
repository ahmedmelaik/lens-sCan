package com.lensscan.app.core

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Writes the words read from pages as a Word file that can be edited. Arabic paragraphs run from right to left. */
object Docx {
    class Par(val lines: List<List<Word>>, val arabic: Boolean, val center: Boolean, val points: Int) {
        val words get() = lines.flatten()
    }

    /** Joins the lines that belong together: a line that runs to the end of the text goes on in the next. */
    fun paragraphs(words: List<Word>): List<Par> {
        val lines = words.groupBy { it.line }.values.toList()
        if (lines.isEmpty()) return emptyList()
        fun high(l: List<Word>) = l.map { it.b - it.t }.sorted()[l.size / 2]
        fun arabic(l: List<Word>) = Reading.mostlyArabic(l)
        val left = lines.minOf { l -> l.minOf { it.l } }
        val right = lines.maxOf { l -> l.maxOf { it.r } }
        val wide = right - left
        // Single words differ in height by their letters; whole lines of one size hardly do.
        fun tall(l: List<Word>) = l.maxOf { it.b } - l.minOf { it.t }
        val usual = lines.map(::tall).sorted()[lines.size / 2]
        val out = ArrayList<MutableList<List<Word>>>()
        for (l in lines) {
            val p = out.lastOrNull()?.last()
            val joins = p != null && arabic(p) == arabic(l) && run {
                val gap = l.minOf { it.t } - p.maxOf { it.b }
                val full = if (arabic(p)) p.minOf { it.l } < left + wide * 0.14f else p.maxOf { it.r } > right - wide * 0.14f
                full && gap > -high(l) && gap < high(l) * 1.1f && high(l) / high(p) in 0.72f..1.4f
            }
            if (joins) out.last() += l else out += mutableListOf(l)
        }
        return out.map { ls ->
            val all = ls.flatten()
            val l = all.minOf { it.l } - left
            val r = right - all.maxOf { it.r }
            val big = ls.minOf(::tall) / usual
            Par(ls, arabic(all), ls.size == 1 && l > wide * 0.12f && r > wide * 0.12f && abs(l - r) < wide * 0.12f, if (big > 1.4f) (12 * big).roundToInt().coerceAtMost(28) else 12)
        }
    }

    fun write(pages: List<List<Word>>, title: String, to: OutputStream) {
        val body = StringBuilder()
        pages.filter { it.isNotEmpty() }.forEachIndexed { i, page ->
            if (i > 0) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            for (p in paragraphs(page)) {
                body.append("<w:p><w:pPr>").append(if (p.arabic) "<w:bidi/>" else "")
                if (p.center) body.append("<w:jc w:val=\"center\"/>")
                body.append("</w:pPr>")
                p.lines.forEachIndexed { n, line -> line(body, line, p, n < p.lines.lastIndex) }
                body.append("</w:p>")
            }
        }
        val ns = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        val files = listOf(
            "[Content_Types].xml" to "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/></Types>",
            "_rels/.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"r1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "<Relationship Id=\"r2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/></Relationships>",
            "word/_rels/document.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"r1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>",
            "docProps/core.xml" to "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${safe(title)}</dc:title></cp:coreProperties>",
            "word/styles.xml" to "<w:styles $ns><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Arial\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/><w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"160\" w:line=\"300\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
                "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>",
            "word/document.xml" to "<w:document $ns><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>",
        )
        ZipOutputStream(to).use { z ->
            for ((name, text) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$text".toByteArray())
                z.closeEntry()
            }
        }
    }

    private fun line(out: StringBuilder, words: List<Word>, p: Par, more: Boolean) {
        val high = words.maxOf { it.b - it.t }
        words.forEachIndexed { i, w ->
            val rtl = p.arabic && w.text.none { it in 'A'..'Z' || it in 'a'..'z' }
            val next = words.getOrNull(i + 1)
            out.append("<w:r><w:rPr>")
            if (p.points > 12) out.append("<w:b/><w:bCs/><w:sz w:val=\"${p.points * 2}\"/><w:szCs w:val=\"${p.points * 2}\"/>")
            if (rtl) out.append("<w:rtl/>")
            out.append("</w:rPr><w:t xml:space=\"preserve\">").append(safe(w.text))
            // Columns lie far apart on the page and stay apart here.
            val far = next != null && max(next.l - w.r, w.l - next.r) > high * 3
            if (!far && (next != null || more)) out.append(' ')
            out.append("</w:t>").append(if (far) "<w:tab/>" else "").append("</w:r>")
        }
    }

    private fun safe(s: String) = s.filter { it >= ' ' && it != '\uFFFE' && it != '\uFFFF' && !it.isSurrogate() }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
