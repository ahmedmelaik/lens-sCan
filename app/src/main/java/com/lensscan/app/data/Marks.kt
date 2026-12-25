package com.lensscan.app.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lensscan.app.core.Ink
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Warp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The user's own signatures and stamps, kept to be used again. A page gets a copy, so removing one here changes no page. */
object Marks {
    private lateinit var dir: File

    /** Newest first. */
    var all by mutableStateOf<List<File>>(emptyList())
        private set

    val files: File get() = dir

    fun load(context: Context) {
        dir = File(context.filesDir, "marks").apply { mkdirs() }
        all = dir.listFiles().orEmpty().filter { it.extension == "png" }.sortedByDescending { it.name }
    }

    suspend fun add(b: Bitmap): File = withContext(Dispatchers.IO) {
        File(dir, "${System.currentTimeMillis()}.png").also { f -> f.outputStream().use { check(b.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
    }.also { all = listOf(it) + all }

    /** Cuts the ink inside [quad] out of a photo. Null when there is none to see. */
    suspend fun lift(photo: Bitmap, quad: Quad): Bitmap? = withContext(Dispatchers.Default) {
        Ink.lift(Looks.apply(Warp.flatten(Photos.frame(photo), quad, 1000), Look.INK))?.let { Photos.bitmap(it) }
    }

    /** Returns a way to bring it back. */
    fun remove(f: File): () -> Unit {
        all = all - f
        val data = Jobs.async { withContext(Dispatchers.IO) { runCatching { f.readBytes().also { f.delete() } }.getOrNull() } }
        return {
            Jobs.launch {
                val d = data.await() ?: return@launch
                if (withContext(Dispatchers.IO) { runCatching { f.writeBytes(d) }.isSuccess }) all = (all - f + f).sortedByDescending { it.name }
            }
        }
    }

    /** Copies a kept mark to a page's own files and returns it lying in the lower half of the page. */
    suspend fun use(f: File): Mark = withContext(Dispatchers.IO) {
        val m = Mark(Store.newMark(), 0.5f, 0.62f, 0.26f)
        f.copyTo(Store.mark(m), true)
        m
    }
}
