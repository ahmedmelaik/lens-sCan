package com.lensscan.app.core

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.min

/** What Word, Excel and PowerPoint files have in common: a zip of XML parts. */
internal object Office {
    const val TYPES = "http://schemas.openxmlformats.org/package/2006/content-types"
    const val RELS = "http://schemas.openxmlformats.org/package/2006/relationships"
    const val DOC = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    fun safe(s: String) = s.filter { it >= ' ' && it != '\uFFFE' && it != '\uFFFF' && !it.isSurrogate() }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun links(all: List<Pair<String, String>>) = "<Relationships xmlns=\"$RELS\">" + all.mapIndexed { i, (kind, to) -> "<Relationship Id=\"r${i + 1}\" Type=\"$DOC/$kind\" Target=\"$to\"/>" }.joinToString("") + "</Relationships>"

    fun ZipOutputStream.part(name: String, xml: String) {
        putNextEntry(ZipEntry(name))
        write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$xml".toByteArray())
        closeEntry()
    }
}

/** The words of one page as rows and columns. Columns are where most rows leave the same gaps. */
class Grid(val rows: List<List<String>>, val arabic: Boolean) {
    private class Cell(val l: Float, val r: Float, val text: String)

    companion object {
        /** The lines of a table, taken for letters. */
        private val lines = Regex("[|¦_\\[\\]—–]+")

        fun of(all: List<Word>): Grid {
            val words = all.filter { !lines.matches(it.text) }
            if (words.isEmpty()) return Grid(emptyList(), false)
            val arabic = Reading.mostlyArabic(words)
            // A reader may take each column of a table for itself, so rows are found again by their height on the page.
            val rows = ArrayList<MutableList<IndexedValue<Word>>>()
            for (w in words.withIndex().sortedBy { it.value.t + it.value.b }) {
                val p = rows.lastOrNull()?.last()?.value
                val v = w.value
                if (p != null && abs((p.t + p.b) - (v.t + v.b)) / 2 < 0.45f * min(p.b - p.t, v.b - v.t).coerceAtLeast((v.b - v.t) * 0.5f)) rows.last() += w else rows += mutableListOf(w)
            }
            // Widths and heights are parts of different sides; an upright page is about 1.4 times as high as wide.
            val cells = rows.map { row ->
                val out = ArrayList<MutableList<IndexedValue<Word>>>()
                var end = 0f
                // About half as wide as the letters are high: more than the space between two words.
                val gap = (row.maxOf { it.value.b } - row.minOf { it.value.t }) * 1.4f * 0.42f
                for (w in row.sortedBy { it.value.l }) {
                    if (out.isNotEmpty() && w.value.l - end < gap) out.last() += w else out += mutableListOf(w)
                    end = maxOf(end, w.value.r)
                }
                out.map { c -> Cell(c.minOf { it.value.l }, c.maxOf { it.value.r }, c.sortedBy { it.index }.joinToString(" ") { it.value.text }) }
            }
            val table = cells.filter { it.size > 1 }
            val cuts = cuts(table)
            val columns = cuts.size + 1
            val out = cells.map { row ->
                val line = MutableList(columns) { "" }
                for (c in row) {
                    // A heading over the whole table begins at its reading side.
                    val at = if (row.size == 1 && c.r - c.l > 0.45f) (if (arabic) columns - 1 else 0) else ((0 until columns).maxBy { i -> min(c.r, cuts.getOrElse(i) { 1f }) - maxOf(c.l, cuts.getOrElse(i - 1) { 0f }) })
                    line[at] = if (line[at].isEmpty()) c.text else if (arabic) c.text + " " + line[at] else line[at] + " " + c.text
                }
                if (arabic) line.reversed() else line
            }
            return Grid(out, arabic)
        }

        /** The middles of the gaps that hardly any row of the table crosses. */
        private fun cuts(table: List<List<Cell>>): List<Float> {
            if (table.isEmpty()) return emptyList()
            val n = 400
            val over = IntArray(n)
            for (row in table) for (c in row) for (i in (c.l * n).toInt().coerceIn(0, n - 1)..(c.r * n).toInt().coerceIn(0, n - 1)) over[i]++
            val few = table.size / 8
            val out = ArrayList<Float>()
            var i = over.indexOfFirst { it > few }
            val last = over.indexOfLast { it > few }
            while (i in 0..last) {
                if (over[i] > few) { i++; continue }
                val from = i
                while (over[i] <= few) i++
                // The emptiest spot of a gap that something reaches into.
                val low = (from until i).minOf { over[it] }
                val best = (from until i).filter { over[it] == low }
                out += (best[best.size / 2] + 0.5f) / n
            }
            return out
        }
    }
}

/** Writes pages as sheets of an Excel file. */
object Xlsx {
    private val plain = Regex("[-+]?(0|[1-9][0-9]{0,14}|[1-9][0-9]{0,2}(,[0-9]{3})+)(\\.[0-9]{1,10})?")

    /** The value of a cell that holds nothing but a number. One with a leading zero is a code or a telephone. */
    fun number(s: String): String? {
        val t = s.map { when (it) { in '٠'..'٩' -> '0' + (it - '٠'); '٫' -> '.'; '٬' -> ','; else -> it } }.joinToString("")
        return if (plain.matches(t)) t.replace(",", "").removePrefix("+") else null
    }

    private fun column(i: Int): String = (if (i >= 26) column(i / 26 - 1) else "") + ('A' + i % 26)

    /** [sheet] names the page with the given number. */
    fun write(pages: List<Grid>, sheet: (Int) -> String, to: OutputStream) = with(Office) {
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        ZipOutputStream(to).use { z ->
            val kind = "application/vnd.openxmlformats-officedocument.spreadsheetml"
            z.part("[Content_Types].xml", "<Types xmlns=\"$TYPES\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$kind.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/styles.xml\" ContentType=\"$kind.styles+xml\"/>" + pages.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"$kind.worksheet+xml\"/>" } + "</Types>")
            z.part("_rels/.rels", links(listOf("officeDocument" to "xl/workbook.xml")))
            z.part("xl/workbook.xml", "<workbook xmlns=\"$main\" xmlns:r=\"$DOC\"><sheets>" + pages.indices.joinToString("") { "<sheet name=\"${safe(sheet(it + 1))}\" sheetId=\"${it + 1}\" r:id=\"r${it + 1}\"/>" } + "</sheets></workbook>")
            z.part("xl/_rels/workbook.xml.rels", links(pages.indices.map { "worksheet" to "worksheets/sheet${it + 1}.xml" } + ("styles" to "styles.xml")))
            z.part("xl/styles.xml", "<styleSheet xmlns=\"$main\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Arial\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders>" +
                "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"1\"><xf xfId=\"0\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>")
            pages.forEachIndexed { n, g ->
                val x = StringBuilder("<worksheet xmlns=\"$main\"><sheetViews><sheetView workbookViewId=\"0\"${if (g.arabic) " rightToLeft=\"1\"" else ""}/></sheetViews>")
                val columns = g.rows.maxOfOrNull { it.size } ?: 0
                if (columns > 0) x.append("<cols>").append((0 until columns).joinToString("") { c ->
                    val w = g.rows.filter { r -> r.count { it.isNotEmpty() } > 1 || columns == 1 }.maxOfOrNull { it[c].length } ?: 8
                    "<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"${(w * 1.15 + 3).coerceIn(9.0, 70.0).toInt()}\" customWidth=\"1\"/>"
                }).append("</cols>")
                x.append("<sheetData>")
                g.rows.forEachIndexed { r, row ->
                    x.append("<row r=\"${r + 1}\">")
                    row.forEachIndexed { c, t ->
                        if (t.isNotEmpty()) number(t).let { v -> x.append(if (v != null) "<c r=\"${column(c)}${r + 1}\"><v>$v</v></c>" else "<c r=\"${column(c)}${r + 1}\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${safe(t)}</t></is></c>") }
                    }
                    x.append("</row>")
                }
                z.part("xl/worksheets/sheet${n + 1}.xml", x.append("</sheetData></worksheet>").toString())
            }
        }
    }
}

/** Writes pages as slides of a PowerPoint file, each a picture. */
object Pptx {
    class Slide(val w: Int, val h: Int, val jpeg: () -> ByteArray)

    fun write(slides: List<Slide>, to: OutputStream) = with(Office) {
        val a = "http://schemas.openxmlformats.org/drawingml/2006/main"
        val p = "http://schemas.openxmlformats.org/presentationml/2006/main"
        val ns = "xmlns:a=\"$a\" xmlns:r=\"$DOC\" xmlns:p=\"$p\""
        // The slides take the shape of the first page. Its long side is 10 inches.
        val k = 9_144_000.0 / maxOf(slides[0].w, slides[0].h)
        val w = (slides[0].w * k).toLong()
        val h = (slides[0].h * k).toLong()
        val tree = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"
        val kind = "application/vnd.openxmlformats-officedocument.presentationml"
        ZipOutputStream(to).use { z ->
            z.part("[Content_Types].xml", "<Types xmlns=\"$TYPES\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"$kind.presentation.main+xml\"/><Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"$kind.slideMaster+xml\"/><Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"$kind.slideLayout+xml\"/>" +
                "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" + slides.indices.joinToString("") { "<Override PartName=\"/ppt/slides/slide${it + 1}.xml\" ContentType=\"$kind.slide+xml\"/>" } + "</Types>")
            z.part("_rels/.rels", links(listOf("officeDocument" to "ppt/presentation.xml")))
            z.part("ppt/presentation.xml", "<p:presentation $ns><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"r1\"/></p:sldMasterIdLst><p:sldIdLst>" + slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"r${it + 2}\"/>" } + "</p:sldIdLst><p:sldSz cx=\"$w\" cy=\"$h\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>")
            z.part("ppt/_rels/presentation.xml.rels", links(listOf("slideMaster" to "slideMasters/slideMaster1.xml") + slides.indices.map { "slide" to "slides/slide${it + 1}.xml" }))
            z.part("ppt/slideMasters/slideMaster1.xml", "<p:sldMaster $ns><p:cSld><p:bg><p:bgRef idx=\"1001\"><a:schemeClr val=\"bg1\"/></p:bgRef></p:bg><p:spTree>$tree</p:spTree></p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"r1\"/></p:sldLayoutIdLst></p:sldMaster>")
            z.part("ppt/slideMasters/_rels/slideMaster1.xml.rels", links(listOf("slideLayout" to "../slideLayouts/slideLayout1.xml", "theme" to "../theme/theme1.xml")))
            z.part("ppt/slideLayouts/slideLayout1.xml", "<p:sldLayout $ns type=\"blank\"><p:cSld name=\"Blank\"><p:spTree>$tree</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>")
            z.part("ppt/slideLayouts/_rels/slideLayout1.xml.rels", links(listOf("slideMaster" to "../slideMasters/slideMaster1.xml")))
            z.part("ppt/theme/theme1.xml", theme(a))
            slides.forEachIndexed { i, s ->
                val f = min(w.toDouble() / s.w, h.toDouble() / s.h)
                val pw = (s.w * f).toLong()
                val ph = (s.h * f).toLong()
                z.part("ppt/slides/slide${i + 1}.xml", "<p:sld $ns><p:cSld><p:spTree>$tree<p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Page ${i + 1}\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed=\"r2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
                    "<p:spPr><a:xfrm><a:off x=\"${(w - pw) / 2}\" y=\"${(h - ph) / 2}\"/><a:ext cx=\"$pw\" cy=\"$ph\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>")
                z.part("ppt/slides/_rels/slide${i + 1}.xml.rels", links(listOf("slideLayout" to "../slideLayouts/slideLayout1.xml", "image" to "../media/page${i + 1}.jpg")))
                z.putNextEntry(ZipEntry("ppt/media/page${i + 1}.jpg"))
                z.write(s.jpeg())
                z.closeEntry()
            }
        }
    }

    private fun theme(a: String): String {
        fun c(n: String, v: String) = "<a:$n><a:srgbClr val=\"$v\"/></a:$n>"
        val fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
        val font = "<a:latin typeface=\"Arial\"/><a:ea typeface=\"\"/><a:cs typeface=\"Arial\"/>"
        return "<a:theme xmlns:a=\"$a\" name=\"Naskh\"><a:themeElements><a:clrScheme name=\"Naskh\">" + c("dk1", "000000") + c("lt1", "FFFFFF") + c("dk2", "101A1C") + c("lt2", "D6DBDA") + c("accent1", "008A50") + c("accent2", "2B6CB0") + c("accent3", "B3261E") + c("accent4", "B7791F") + c("accent5", "6B46C1") + c("accent6", "4A5568") + c("hlink", "0563C1") + c("folHlink", "954F72") +
            "</a:clrScheme><a:fontScheme name=\"Naskh\"><a:majorFont>$font</a:majorFont><a:minorFont>$font</a:minorFont></a:fontScheme><a:fmtScheme name=\"Naskh\"><a:fillStyleLst>$fill$fill$fill</a:fillStyleLst><a:lnStyleLst>" + "<a:ln w=\"9525\">$fill</a:ln>".repeat(3) +
            "</a:lnStyleLst><a:effectStyleLst>" + "<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3) + "</a:effectStyleLst><a:bgFillStyleLst>$fill$fill$fill</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
    }
}
