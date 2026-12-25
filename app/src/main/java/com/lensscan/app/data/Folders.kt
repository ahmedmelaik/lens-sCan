package com.lensscan.app.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** [locked]: its documents show only after the phone's fingerprint or screen lock. */
data class Folder(val id: String, val name: String, val locked: Boolean = false)

/** The user's folders and which locked ones are open right now. The lock keeps others from looking; it does not encrypt. */
object Folders {
    /** How long the app may be left before open folders close. Long enough to share a file and come back. */
    private const val AWAY = 60_000L

    private lateinit var prefs: SharedPreferences
    private var since = 0L

    var all by mutableStateOf<List<Folder>>(emptyList())
        private set

    /** Locked folders the user has opened. Never kept, so a new start finds them closed. */
    var open by mutableStateOf<Set<String>>(emptySet())
        private set

    /** The folder shown on the home screen; empty for all documents. */
    var current by mutableStateOf("")

    fun load(context: Context) {
        prefs = context.getSharedPreferences("folders", Context.MODE_PRIVATE)
        all = runCatching { parse(prefs.getString("all", null) ?: "[]") }.getOrDefault(emptyList())
    }

    fun of(id: String) = all.firstOrNull { it.id == id }

    fun isLocked(d: Doc) = of(d.folder)?.locked == true

    /** Locked, and not opened by the user. */
    fun shut(id: String) = id !in open && of(id)?.locked == true

    fun forNew() = current.takeIf { of(it) != null && !shut(it) }.orEmpty()

    fun add(name: String): String { val f = Folder(UUID.randomUUID().toString(), name); keep(all + f); return f.id }

    fun rename(id: String, name: String) = keep(all.map { if (it.id == id) it.copy(name = name) else it })

    fun lock(id: String, on: Boolean) { open = if (on) open + id else open - id; keep(all.map { if (it.id == id) it.copy(locked = on) else it }) }

    fun unlock(id: String) { open = open + id }

    /** The documents stay, outside any folder. Returns a way back. */
    fun remove(id: String): () -> Unit {
        val before = all
        val inside = Store.docs.filter { it.folder == id }.map { it.id }
        inside.forEach { d -> Store.change(d) { it.copy(folder = "") } }
        keep(all.filter { it.id != id })
        if (current == id) current = ""
        return { keep(before); inside.forEach { d -> Store.change(d) { it.copy(folder = id) } } }
    }

    /** Folders from a backup; those that are here already stay as they are. */
    fun restore(list: List<Folder>) = keep(all + list.filter { of(it.id) == null })

    fun left() { since = SystemClock.elapsedRealtime() }

    fun back() { if (since > 0 && SystemClock.elapsedRealtime() - since > AWAY) close(); since = 0 }

    fun close() { open = emptySet() }

    private fun keep(list: List<Folder>) { all = list; prefs.edit { putString("all", write(list)) } }

    fun write(list: List<Folder>): String = JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("locked", it.locked) }).toString()

    fun parse(text: String): List<Folder> = JSONArray(text).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { Folder(it.getString("id"), it.getString("name"), it.optBoolean("locked")) } } }
}
