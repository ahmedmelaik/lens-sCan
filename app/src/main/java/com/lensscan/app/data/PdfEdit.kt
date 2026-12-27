package com.lensscan.app.data

import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.cos.COSBase
import java.io.IOException
import java.io.ByteArrayOutputStream
import android.graphics.Bitmap
import kotlin.math.abs
import com.lensscan.app.core.Glyph
import com.lensscan.app.core.Glyphs
import com.lensscan.app.core.Word
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.StringWriter
import java.io.Writer

/** Changes PDF files as they are: pages keep their text, fonts and sharpness. Not for the main thread. */
object PdfEdit {
    /** One page of the new file: its number in the old one, from 0, and how many quarter turns it makes. */
    data class Leaf(val page: Int, val turns: Int = 0)

    private fun memory() = MemoryUsageSetting.setupTempFileOnly()

    fun <T> open(f: File, password: String = "", work: (PDDocument) -> T): T = try {
        PDDocument.load(f, password, memory()).use(work)
    } catch (_: InvalidPasswordException) { throw PdfIn.Locked() } catch (e: IllegalArgumentException) {
        // The standard allows no password that begins in Arabic and ends in a digit, or the other way round.
        if (password.isEmpty()) throw e else throw Mixed()
    }

    /** A password whose letters may not be used together. */
    class Mixed : IOException()

    private fun mixed(p: String): Boolean {
        fun back(c: Char) = Character.getDirectionality(c).let { it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC }
        return p.any(::back) && (!back(p.first()) || !back(p.last()) || p.any { Character.getDirectionality(it) == Character.DIRECTIONALITY_LEFT_TO_RIGHT })
    }

    /** Whether the file cannot be read without a password. */
    fun isLocked(f: File) = try { open(f) { false } } catch (_: PdfIn.Locked) { true }

    fun count(f: File) = open(f) { it.numberOfPages }

    fun unlock(from: File, to: File, password: String) = open(from, password) { d ->
        d.isAllSecurityToBeRemoved = true
        d.save(to)
    }

    fun lock(from: File, to: File, password: String) = open(from) { d ->
        if (mixed(password)) throw Mixed()
        d.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256; isPreferAES = true })
        d.save(to)
    }

    /** A new file of [leaves] only. Nothing of the pages left out stays inside. */
    fun arrange(from: File, to: File, leaves: List<Leaf>) = open(from) { d ->
        // Form fields belong to the whole file; what was typed into them becomes part of the page.
        runCatching { d.documentCatalog.acroForm?.flatten() }
        PDDocument(memory()).use { new ->
            d.documentInformation?.title?.let { new.documentInformation.title = it }
            for (l in leaves) {
                val old = d.getPage(l.page)
                val p = new.importPage(old)
                // Pages may inherit these from the old file's tree.
                p.mediaBox = old.mediaBox
                p.cropBox = old.cropBox
                p.resources = old.resources
                p.rotation = (old.rotation + l.turns * 90) % 360
                free(p)
            }
            new.save(to)
        }
    }

    /** Cuts what ties a page to its old file. */
    private fun free(p: PDPage) {
        val c = p.cosObject
        for (n in listOf("B", "StructParents", "Metadata", "PieceInfo")) c.removeItem(COSName.getPDFName(n))
        val notes = runCatching { p.annotations }.getOrNull() ?: return
        val stay = notes.filter { a ->
            val o = a.cosObject
            // Links to other pages would drag those along; links to the web stay.
            val go = o.getDictionaryObject(COSName.A) as? COSDictionary
            o.getDictionaryObject(COSName.DEST) == null && go?.getNameAsString(COSName.S).let { it == null || it == "URI" }
        }
        stay.forEach { a ->
            a.cosObject.removeItem(COSName.PARENT)
            a.cosObject.removeItem(COSName.getPDFName("StructParent"))
            a.page = p
        }
        p.annotations = stay
    }

    fun merge(from: List<File>, to: File) {
        PDFMergerUtility().run {
            from.forEach { addSource(it) }
            destinationFileName = to.path
            mergeDocuments(memory())
        }
    }

    /**
     * The same file with smaller pictures: at most [side] points along the long side, as JPEG of [jpeg]. Pictures that would
     * not get smaller stay as they are. Returns how many changed.
     */
    fun shrink(from: File, to: File, side: Int, jpeg: Int): Int = open(from) { d ->
        val done = HashMap<COSBase, PDImageXObject?>()
        var n = 0
        fun walk(r: PDResources?, deep: Int) {
            for (name in r?.xObjectNames?.toList() ?: return) {
                val x = runCatching { r.getXObject(name) }.getOrNull() ?: continue
                if (x is PDFormXObject && deep < 6) walk(x.resources, deep + 1)
                if (x !is PDImageXObject) continue
                val new = done.getOrPut(x.cosObject) { runCatching { smaller(d, x, side, jpeg) }.getOrNull()?.also { n++ } } ?: continue
                r.put(name, new)
            }
        }
        for (p in d.pages) walk(p.resources, 0)
        d.save(to)
        n
    }

    private fun smaller(d: PDDocument, x: PDImageXObject, side: Int, jpeg: Int): PDImageXObject? {
        val c = x.cosObject
        // Pure black and white is small already and would only get blurred. CMYK colours would come out wrong.
        if (x.isStencil || x.bitsPerComponent == 1 || minOf(x.width, x.height) < 32 || x.colorSpace.numberOfComponents == 4 || c.containsKey(COSName.MASK)) return null
        val was = c.length
        val full = x.opaqueImage ?: return null
        val k = minOf(1f, side / maxOf(full.width, full.height).toFloat())
        val b = if (k >= 1f) full else Bitmap.createScaledBitmap(full, maxOf(1, (full.width * k).toInt()), maxOf(1, (full.height * k).toInt()), true)
        val out = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, jpeg, it) }.toByteArray()
        if (b !== full) full.recycle()
        b.recycle()
        if (out.size > was * 0.9f) return null
        return JPEGFactory.createFromByteArray(d, out).also { new -> c.getDictionaryObject(COSName.SMASK)?.let { new.cosObject.setItem(COSName.SMASK, it) } }
    }

    /** Lays a clear picture over every page. [draw] makes it for a page of so many points, as it is seen upright. */
    fun over(from: File, to: File, draw: (Int, Int) -> Bitmap) = open(from) { d ->
        val made = HashMap<Pair<Int, Int>, PDImageXObject>()
        for (p in d.pages) {
            val b = p.cropBox
            val turn = (p.rotation % 360 + 360) % 360
            val lies = turn % 180 != 0
            val w = if (lies) b.height else b.width
            val h = if (lies) b.width else b.height
            val pic = made.getOrPut(w.toInt() to h.toInt()) { draw(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)).let { m -> LosslessFactory.createFromImage(d, m).also { m.recycle() } } }
            PDPageContentStream(d, p, PDPageContentStream.AppendMode.APPEND, true, true).use { s ->
                val m = when (turn) {
                    90 -> Matrix(0f, w, -h, 0f, h, 0f)
                    180 -> Matrix(-w, 0f, 0f, -h, w, h)
                    270 -> Matrix(0f, -w, h, 0f, 0f, w)
                    else -> Matrix(w, 0f, 0f, h, 0f, 0f)
                }
                m.setValue(2, 0, m.translateX + b.lowerLeftX)
                m.setValue(2, 1, m.translateY + b.lowerLeftY)
                s.drawImage(pic, m)
            }
        }
        d.save(to)
    }

    /** The words written in the file itself on page [i]. Null when there are none that can be used, as on a scanned page. */
    fun words(d: PDDocument, i: Int): List<Word>? {
        val got = runCatching { Finder(d, i).words }.getOrNull() ?: return null
        val all = got.sumOf { it.text.length }
        // Some files draw letters without saying which they are.
        val odd = got.sumOf { w -> w.text.count { it == '\uFFFD' || it.isISOControl() || it.category == CharCategory.PRIVATE_USE || it.category == CharCategory.UNASSIGNED } }
        return if (all < 3 || odd * 20 > all) null else got
    }

    private class Finder(d: PDDocument, i: Int) : PDFTextStripper() {
        private val all = ArrayList<Glyph>()
        private val rotation = d.getPage(i).rotation
        private val box = d.getPage(i).cropBox
        val words: List<Word>

        init {
            startPage = i + 1
            endPage = i + 1
            writeText(d, StringWriter() as Writer)
            val p = d.getPage(i)
            val b = p.cropBox
            val lies = p.rotation % 180 != 0
            words = Glyphs.words(all, if (lies) b.height else b.width, if (lies) b.width else b.height)
        }

        /** Text that runs up or down the page is left out. */
        override fun processTextPosition(t: TextPosition) {
            if (t.unicode == null) return
            val m = t.textMatrix
            // The unseen Arabic under scanned pages, ours too, is set mirrored so that it runs to the left.
            if (rotation == 0 && m.scaleX < 0 && m.scaleY > 0 && m.shearX == 0f) {
                val x = m.translateX - box.lowerLeftX
                all += Glyph(t.unicode, x - abs(t.widthDirAdj), x, box.upperRightY - m.translateY, abs(t.fontSizeInPt))
            } else if (t.dir == 0f) all += Glyph(t.unicode, t.xDirAdj, t.xDirAdj + t.widthDirAdj, t.yDirAdj, t.fontSizeInPt)
        }
    }
}
