package com.lensscan.app.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.LocalOnGlass
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.theme.Tint

/** Returns a function that asks for the phone's own fingerprint, face or screen lock and then runs what it was given. */
@Composable
fun rememberGate(notes: Notes): (() -> Unit) -> Unit {
    val s = LocalStrings.current
    val context = LocalContext.current
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val old = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) then?.invoke()
        then = null
    }
    return gate@{ ok ->
        val guard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!guard.isDeviceSecure) { notes.say(s.t("فعّل قفل الشاشة في إعدادات الهاتف أولًا", "First set a screen lock in the phone's settings")); return@gate }
        val title = s.t("افتح قفل المجلد", "Unlock the folder")
        if (Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION") val ask = guard.createConfirmDeviceCredentialIntent(title, "") ?: return@gate
            then = ok
            old.launch(ask)
            return@gate
        }
        val prompt = BiometricPrompt.Builder(context).setTitle(title)
        if (Build.VERSION.SDK_INT >= 30) prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") prompt.setDeviceCredentialAllowed(true)
        prompt.build().authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = ok()
        })
    }
}

/** Keeps a locked folder's papers out of screenshots and the list of recent apps while they can be seen. */
@Composable
fun Private(on: Boolean) {
    val window = LocalActivity.current?.window
    DisposableEffect(window, on) {
        if (on) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (on) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Lies over a screen whose document is in a closed folder. The screen beneath stays, so a file being saved from it still arrives. */
@Composable
fun LockCover(docId: String, nav: Nav, notes: Notes) {
    val folder = Store.doc(docId)?.folder ?: return
    if (!Folders.shut(folder)) return
    val gate = rememberGate(notes)
    val s = LocalStrings.current
    Glass(Modifier.fillMaxSize().clickable(enabled = true, onClick = {})) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Locked { gate { Folders.unlock(folder) } }
            PillButton(s.t("رجوع", "Back"), null, dark = false) { nav.back() }
        }
    }
}

/** Says that a folder is closed, with the button that opens it. */
@Composable
fun Locked(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val s = LocalStrings.current
    Column(modifier.padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Lock, null, tint = if (LocalOnGlass.current) Tint.Glow else Tint.GreenText, modifier = Modifier.size(46.dp))
        Text(s.t("هذا المجلد مقفل", "This folder is locked"), style = MaterialTheme.typography.titleLarge)
        Hint(s.t("افتحه ببصمتك أو بقفل الهاتف", "Open it with your fingerprint or the phone's lock"))
        PillButton(s.t("فتح القفل", "Unlock"), Icons.Rounded.Fingerprint, onClick = onOpen)
    }
}
