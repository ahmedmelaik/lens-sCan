package com.lensscan.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Vault
import com.lensscan.app.data.Backup
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.AppStyle
import com.lensscan.app.ui.theme.Backdrop
import com.lensscan.app.ui.theme.Bam
import com.lensscan.app.ui.theme.paletteFor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopRow(s.t("الإعدادات", "Settings"), onBack = { nav.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Label(s.t("لغة التطبيق", "App language"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("العربية", Settings.lang == AppLang.AR) { Settings.chooseLang(AppLang.AR) }
                Chip("English", Settings.lang == AppLang.EN) { Settings.chooseLang(AppLang.EN) }
            }
            Label(s.t("فلتر الصفحات الجديدة", "Filter for new pages"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shownLooks.forEach { l -> Chip(lookName(l, s), Settings.look == l) { Settings.chooseLook(l) } }
            }
            Label(s.t("قراءة نص الصفحات", "Reading the pages' text"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("تلقائية", "By itself"), Settings.read) { Settings.chooseRead(true) }
                Chip(s.t("عند الطلب", "When asked"), !Settings.read) { Settings.chooseRead(false) }
            }
            Text(s.t("تجعل البحث في محتوى الصفحات ممكنًا، ونص ملفات PDF قابلًا للنسخ. تتم كلها على الهاتف.", "Makes the pages searchable and the text in PDF files copyable. It all happens on the phone."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
            Label(s.t("أسماء المستندات الجديدة", "Names of new documents"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("من النص", "From the text"), Settings.names) { Settings.chooseNames(true) }
                Chip(s.t("بالتاريخ", "By date"), !Settings.names) { Settings.chooseNames(false) }
            }
            BackupPart(notes)
            Label(s.t("شكل التطبيق", "App style"))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                StyleCard(AppStyle.SOFT, s.t("ناعم", "Soft"), Modifier.weight(1f))
                StyleCard(AppStyle.MATTE, s.t("مسطّح", "Matte"), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                StyleCard(AppStyle.AURORA, s.t("فجر", "Aurora"), Modifier.weight(1f))
                StyleCard(AppStyle.LOTUS, s.t("لوتس", "Lotus"), Modifier.weight(1f))
            }
            if (Bam.style.glass) Text(s.t("فجر ولوتس ليليّان دائمًا.", "Aurora and Lotus are always dark."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
            else {
                Label(s.t("المظهر", "Appearance"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(s.t("حسب الهاتف", "Follow phone"), Settings.mode == "system") { Settings.chooseMode("system") }
                    Chip(s.t("فاتح", "Light"), Settings.mode == "light") { Settings.chooseMode("light") }
                    Chip(s.t("ليلي", "Dark"), Settings.mode == "dark") { Settings.chooseMode("dark") }
                }
            }
            Text(
                s.t("تبقى مستنداتك على هذا الهاتف، ولا يرسلها التطبيق إلى أي مكان. إن حذفت التطبيق حُذفت معه، فاحتفظ بنسخة احتياطية.", "Your documents stay on this phone and the app sends them nowhere. Removing the app removes them too, so keep a backup."),
                color = Bam.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp),
            )
            Text("Naskh " + remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }, color = Bam.Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 24.dp))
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
    Text(s.t("ملف واحد فيه كل مستنداتك ومجلداتك وتوقيعاتك، لتنقلها إلى هاتف آخر. احمه بكلمة سر حتى لا يفتحه غيرك.", "One file with all your documents, folders and signatures, to move them to another phone. Give it a password so that nobody else can open it."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
}

/** Small live sample of one style. */
@Composable
private fun StyleCard(style: AppStyle, title: String, modifier: Modifier) {
    val dark = Bam.palette.dark || style.glass
    val on = Settings.style == style
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape)) {
        if (style.glass) Backdrop(style, Modifier.matchParentSize())
        Column(
            Modifier.then(if (style.glass) Modifier else Modifier.background(paletteFor(style, dark).cream))
                .border(if (on) 2.dp else 1.dp, if (on) Bam.Coral else Bam.Stroke, shape).clickable(role = Role.Button) { Settings.chooseStyle(style) }.semantics { selected = on }.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(34.dp).soft(Tone.LIGHT, CircleShape, 3.dp, style, dark))
                Box(Modifier.size(34.dp).soft(Tone.HOT, CircleShape, 3.dp, style, dark))
            }
            Box(Modifier.fillMaxWidth().height(26.dp).soft(if (style == AppStyle.MATTE) Tone.DEEP else Tone.LIGHT, RoundedCornerShape(50), 3.dp, style, dark))
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (on) Bam.Coral else paletteFor(style, dark).ink)
        }
    }
}
