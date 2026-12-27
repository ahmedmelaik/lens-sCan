package com.lensscan.app

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Marks
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.Root
import com.lensscan.app.ui.theme.LensScanTheme

class LensScanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        Settings.load(this)
        Folders.load(this)
        Marks.load(this)
        Store.load(this) { Texts.load(this) }
    }
}

class MainActivity : ComponentActivity() {
    /** Pictures and PDF files another app handed to us. */
    private val incoming = mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) take(intent)
        setContent {
            val dark = when (Settings.mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                val t = Color.TRANSPARENT
                // Every screen has the black glass at the top.
                enableEdgeToEdge(SystemBarStyle.dark(t), if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t))
            }
            LensScanTheme(dark) { if (Store.ready) Root(incoming) }
        }
        // The start picture stays until the list of documents is there, so no empty screen flashes by.
        val view = findViewById<View>(android.R.id.content)
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (Store.ready) view.viewTreeObserver.removeOnPreDrawListener(this)
                return Store.ready
            }
        })
    }

    override fun onStop() { super.onStop(); Folders.left() }

    override fun onStart() { super.onStart(); Folders.back() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    @Suppress("DEPRECATION")
    private fun take(intent: Intent?) {
        val list = when (intent?.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        // Only what the other app handed over, never a path into our own files.
        incoming.value = list.filter { it.scheme == "content" && it.authority != "$packageName.files" }
    }
}
