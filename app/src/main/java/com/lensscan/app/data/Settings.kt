package com.lensscan.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.lensscan.app.core.Look
import com.lensscan.app.ui.AppLang
import com.lensscan.app.ui.theme.AppStyle

/** What the user chose; read by the screens as Compose state. */
object Settings {
    private lateinit var prefs: SharedPreferences

    var lang by mutableStateOf(AppLang.AR)
        private set
    var mode by mutableStateOf("system")
        private set
    var style by mutableStateOf(AppStyle.SOFT)
        private set

    /** The look new pages get. */
    var look by mutableStateOf(Look.SCAN)
        private set
    var auto by mutableStateOf(true)
        private set

    /** Read the words on every page without being asked. */
    var read by mutableStateOf(true)
        private set

    /** Call new documents after their text. */
    var names by mutableStateOf(true)
        private set

    fun load(context: Context) {
        prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        lang = pick(prefs.getString("lang", null), AppLang.AR)
        mode = prefs.getString("mode", "system") ?: "system"
        style = pick(prefs.getString("style", null), AppStyle.SOFT)
        look = pick(prefs.getString("look", null), Look.SCAN)
        auto = prefs.getBoolean("auto", true)
        read = prefs.getBoolean("read", true)
        names = prefs.getBoolean("names", true)
    }

    private inline fun <reified T : Enum<T>> pick(name: String?, or: T): T = enumValues<T>().firstOrNull { it.name == name } ?: or

    fun chooseLang(v: AppLang) { lang = v; prefs.edit { putString("lang", v.name) } }

    fun chooseMode(v: String) { mode = v; prefs.edit { putString("mode", v) } }

    fun chooseStyle(v: AppStyle) { style = v; prefs.edit { putString("style", v.name) } }

    fun chooseLook(v: Look) { look = v; prefs.edit { putString("look", v.name) } }

    fun chooseAuto(v: Boolean) { auto = v; prefs.edit { putBoolean("auto", v) } }

    fun chooseNames(v: Boolean) { names = v; prefs.edit { putBoolean("names", v) } }

    fun chooseRead(v: Boolean) { read = v; prefs.edit { putBoolean("read", v) }; if (v) Texts.wake() }
}
