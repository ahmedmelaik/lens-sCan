package com.lensscan.app.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * All documents in one zip file: the lists, each page's photo and words, and the signatures. Finished pictures are left
 * out because they can be made again. The file is not encrypted.
 */
object Backup {
    private const val DOCS = "documents.json"
    private const val FOLDERS = "folders.json"
    private val page = Regex("[0-9a-f-]{36}\\.(photo\\.jpg|words\\.json|mark\\.png)")
    private val mark = Regex("[0-9]{1,19}\\.png")
    private val id = Regex("[0-9a-f-]{36}")

    var busy by mutableStateOf(false)
        private set

    /** Returns whether the whole file was written. */
    suspend fun save(context: Context, to: Uri): Boolean {
        val docs = Store.docs
        val folders = Folders.all
        val marks = Marks.all
        return work {
            context.contentResolver.openOutputStream(to, "wt")!!.buffered().use { write(it, docs, folders, marks) }
            true
        } ?: false
    }

    private fun write(to: java.io.OutputStream, docs: List<Doc>, folders: List<Folder>, marks: List<File>) = ZipOutputStream(to).use { z ->
        // Photos are squeezed already.
        z.setLevel(1)
        fun put(name: String, from: java.io.InputStream) { z.putNextEntry(ZipEntry(name)); from.use { it.copyTo(z) }; z.closeEntry() }
        put(DOCS, Store.write(docs).byteInputStream())
        put(FOLDERS, Folders.write(folders).byteInputStream())
        for (n in docs.flatMap { d -> d.pages.flatMap { Store.kept(it) } }.distinct()) File(Store.files, n).let { if (it.exists()) put("pages/$n", it.inputStream()) }
        for (m in marks) if (m.exists()) put("marks/${m.name}", m.inputStream())
    }

    /** How many documents came back, and how many the file holds; null when it is no backup of ours. */
    suspend fun load(context: Context, from: Uri): Pair<Int, Int>? {
        val box = File(context.filesDir, "restore")
        try {
            val (docs, folders) = work {
                box.deleteRecursively()
                val pages = File(box, "pages").apply { mkdirs() }
                val marks = File(box, "marks").apply { mkdirs() }
                var docs: String? = null
                var folders = "[]"
                ZipInputStream(context.contentResolver.openInputStream(from)!!.buffered()).use { z ->
                    while (true) {
                        val n = (z.nextEntry ?: break).name
                        // Only names we write ourselves, so nothing can land outside these two places.
                        val to = when {
                            n == DOCS -> { docs = z.readBytes().decodeToString(); null }
                            n == FOLDERS -> { folders = z.readBytes().decodeToString(); null }
                            n.startsWith("pages/") && page.matches(n.drop(6)) -> File(pages, n.drop(6))
                            n.startsWith("marks/") && mark.matches(n.drop(6)) -> File(marks, n.drop(6))
                            else -> null
                        }
                        to?.outputStream()?.use { z.copyTo(it) }
                    }
                }
                val list = Store.parse(docs!!).filter { id.matches(it.id) }.map { d ->
                    d.copy(pages = d.pages.filter { id.matches(it.id) && File(pages, "${it.id}.photo.jpg").exists() }.map { p ->
                        p.copy(out = "", made = "", marks = p.marks.filter { page.matches(it.file) })
                    })
                }
                move(pages, Store.files)
                move(marks, Marks.files)
                list to Folders.parse(folders)
            } ?: return null
            Folders.restore(folders)
            val n = Store.restore(docs)
            Marks.load(context)
            Texts.restored(docs.flatMap { it.pages })
            return n to docs.size
        } finally {
            withContext(Dispatchers.IO) { box.deleteRecursively() }
        }
    }

    private fun move(from: File, to: File) {
        for (f in from.listFiles().orEmpty()) {
            val t = File(to, f.name)
            if (t.exists()) continue
            check(f.renameTo(t))
            // Fresh, so that the tidying at the start does not take it for an old leftover.
            t.setLastModified(System.currentTimeMillis())
        }
    }

    private suspend fun <T> work(block: () -> T): T? {
        busy = true
        try { return withContext(Dispatchers.IO) { runCatching(block).getOrNull() } } finally { busy = false }
    }
}
