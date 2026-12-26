package com.lensscan.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Vault
import com.lensscan.app.data.Backup
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Board
import com.lensscan.app.ui.components.ChoiceRow
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Tint

@Composable
fun SettingsScreen(nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        TopRow(s.t("الإعدادات", "Settings"), onBack = { nav.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Board {
                ChoiceRow(s.t("لغة التطبيق", "App language"), Settings.lang, listOf(AppLang.AR to "العربية", AppLang.EN to "English"), true) { Settings.chooseLang(it) }
                ChoiceRow(s.t("المظهر", "Appearance"), Settings.mode, listOf("system" to s.t("حسب الهاتف", "Follow phone"), "light" to s.t("فاتح", "Light"), "dark" to s.t("ليلي", "Dark"))) { Settings.chooseMode(it) }
            }
            Label(s.t("الصفحات الجديدة", "New pages"))
            Board {
                ChoiceRow(s.t("الفلتر", "Filter"), Settings.look, shownLooks.map { it to lookName(it, s) }, true) { Settings.chooseLook(it) }
                ChoiceRow(s.t("الالتقاط", "Capture"), Settings.auto, listOf(true to s.t("تلقائي", "Auto"), false to s.t("يدوي", "Manual"))) { Settings.chooseAuto(it) }
                ChoiceRow(s.t("اسم المستند", "Document name"), Settings.names, listOf(true to s.t("من النص", "From the text"), false to s.t("بالتاريخ", "By date"))) { Settings.chooseNames(it) }
                ChoiceRow(s.t("قراءة النص", "Reading the text"), Settings.read, listOf(true to s.t("تلقائية", "By itself"), false to s.t("عند الطلب", "When asked"))) { Settings.chooseRead(it) }
            }
            Text(s.t("قراءة النص تجعل البحث في محتوى الصفحات ممكنًا، ونص ملفات PDF قابلًا للنسخ. تتم كلها على الهاتف.", "Reading the text makes the pages searchable and the text in PDF files copyable. It all happens on the phone."), color = Tint.Muted, style = MaterialTheme.typography.bodySmall)
            BackupPart(notes)
            Text(
                s.t("تبقى مستنداتك على هذا الهاتف، ولا يرسلها التطبيق إلى أي مكان. إن حذفت التطبيق حُذفت معه، فاحتفظ بنسخة احتياطية.", "Your documents stay on this phone and the app sends them nowhere. Removing the app removes them too, so keep a backup."),
                color = Tint.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
            Text("Naskh " + remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }, color = Tint.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}

/** All documents to one file, and back. */
@Composable
private fun BackupPart(notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current.applicationContext
    val gate = rememberGate(notes)
    var asking by rememberSaveable { mutableStateOf(false) }
    // A backup waiting for its password.
    var locked by remember { mutableStateOf<Uri?>(null) }
    fun keep(to: Uri, password: String?) = Jobs.launch { notes.say(if (Backup.save(context, to, password)) s.t("حُفظت النسخة الاحتياطية", "Backup saved") else s.t("تعذّر حفظ النسخة. تأكد من وجود مساحة كافية.", "The backup could not be saved. Check the free space.")) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { if (it != null) keep(it, null) }
    val shut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { to ->
        val p = Backup.secret
        Backup.secret = null
        // Android may have closed the app meanwhile. Never write an open file in place of a closed one.
        if (to != null) if (p != null) keep(to, p) else notes.say(s.t("لم تُحفظ النسخة. حاول مرة أخرى.", "The backup was not saved. Please try again."))
    }
    fun bring(from: Uri, password: String? = null) {
        Jobs.launch {
            val r = try { Backup.load(context, from, password) } catch (_: Backup.Locked) { locked = from; return@launch } catch (_: Vault.Wrong) {
                notes.say(s.t("كلمة السر غير صحيحة", "Wrong password"))
                locked = from
                return@launch
            }
            notes.say(
                when {
                    r == null -> s.t("هذا الملف ليس نسخة احتياطية سليمة", "This file is not a sound backup")
                    r.first == 0 -> s.t("كل ما في النسخة موجود هنا بالفعل", "Everything in the backup is already here")
                    else -> s.t("استُرجع: ", "Restored: ") + s.docs(r.first)
                },
            )
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) bring(it) }
    if (asking) BackupDialog({ asking = false }) { p ->
        Backup.secret = p
        val name = "Naskh ${java.time.LocalDate.now()}"
        if (p == null) open.launch("$name.zip") else shut.launch("$name.naskh")
    }
    locked?.let { u -> AskDialog(s.t("كلمة سر النسخة", "The backup's password"), "", s.t("استرجاع", "Restore"), { locked = null }) { bring(u, it) } }
    Label(s.t("النسخ الاحتياطي", "Backup"))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton(s.t("حفظ نسخة", "Save a backup"), Icons.Rounded.SaveAlt, Modifier.weight(1f), busy = Backup.busy) {
            val go = { asking = true }
            // The file will hold a locked folder's papers too.
            if (Store.docs.isEmpty()) notes.say(s.t("لا مستندات لحفظها بعد", "No documents to save yet")) else if (Folders.all.any { it.locked }) gate(go) else go()
        }
        PillButton(s.t("استرجاع", "Restore"), Icons.Rounded.SettingsBackupRestore, Modifier.weight(1f), dark = false, busy = Backup.busy) { load.launch(arrayOf("*/*")) }
    }
    Text(s.t("ملف واحد فيه كل مستنداتك ومجلداتك وتوقيعاتك، لتنقلها إلى هاتف آخر. احمه بكلمة سر حتى لا يفتحه غيرك.", "One file with all your documents, folders and signatures, to move them to another phone. Give it a password so that nobody else can open it."), color = Tint.Muted, style = MaterialTheme.typography.bodySmall)
}
