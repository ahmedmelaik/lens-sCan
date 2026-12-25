package com.lensscan.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.lensscan.app.core.PaperSize
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Export
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.Bam
import java.io.File

@Composable
fun NameDialog(name: String, onClose: () -> Unit, onDone: (String) -> Unit) = AskDialog(tr("اسم المستند", "Document name"), name, tr("حفظ", "Save"), onClose, onDone)

/** Asks for one line of text. */
@Composable
fun AskDialog(title: String, name: String, yes: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    Dialog(onClose) {
        Column(Modifier.soft(Tone.FLOAT, RoundedCornerShape(28.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(title, color = Bam.Ink, style = MaterialTheme.typography.titleLarge)
            Field(text, title) { text = it.take(80) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(yes, null, Modifier.weight(1f)) { if (text.isNotBlank()) onDone(text.trim()); onClose() }
                PillButton(tr("إلغاء", "Cancel"), null, Modifier.weight(1f), dark = false, onClick = onClose)
            }
        }
    }
}

/** Choices for the file, then share it or save it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(doc: Doc, notes: Notes, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(doc.name) }
    var quality by rememberSaveable { mutableStateOf(Quality.BEST) }
    var size by rememberSaveable { mutableStateOf(PaperSize.A4) }
    var card by rememberSaveable { mutableStateOf(doc.card) }
    var closed by rememberSaveable { mutableStateOf(false) }
    var password by rememberSaveable { mutableStateOf("") }
    var marked by rememberSaveable { mutableStateOf(false) }
    var water by rememberSaveable { mutableStateOf("") }
    var made by remember { mutableStateOf<File?>(null) }
    val once = rememberOnce()
    val failed = s.t("تعذّر إنشاء الملف. تأكد من وجود مساحة على الهاتف.", "The file could not be made. Check the free space on your phone.")
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { to: Uri? ->
        val f = made
        if (to != null && f != null) once {
            notes.say(if (Export.copy(context, f, to)) s.t("حُفظ الملف", "File saved") else failed)
            onClose()
        }
    }
    val ready = doc.pages.all { it.ready }
    // A locked file without a password would be an open one.
    val can = ready && (!closed || password.isNotEmpty())
    suspend fun file(): File? {
        Texts.ready(doc.id)
        return Export.pdf(context, Store.doc(doc.id) ?: doc, name.ifBlank { doc.name }, quality, size, card, password.takeIf { closed }, water.trim().takeIf { marked && it.isNotEmpty() })
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = Bam.Paper) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 22.dp).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.t("ملف PDF", "PDF file"), color = Bam.Ink, style = MaterialTheme.typography.headlineSmall)
            Field(name, s.t("اسم الملف", "File name")) { name = it.take(80) }

            Label(s.t("الجودة", "Quality"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("الأعلى", "Best"), quality == Quality.BEST) { quality = Quality.BEST }
                Chip(s.t("متوسطة", "Medium"), quality == Quality.MEDIUM) { quality = Quality.MEDIUM }
                Chip(s.t("حجم صغير", "Small file"), quality == Quality.SMALL) { quality = Quality.SMALL }
            }
            Label(s.t("الورقة", "Paper"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("A4", !card && size == PaperSize.A4) { card = false; size = PaperSize.A4 }
                Chip(s.t("بحجم الصفحة", "Page's own size"), !card && size == PaperSize.FIT) { card = false; size = PaperSize.FIT }
                Chip(s.t("وجهان في ورقة", "Two on a sheet"), card) { card = true }
            }
            Label(s.t("الحماية", "Protection"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("بدون", "None"), !closed) { closed = false }
                Chip(s.t("بكلمة سر", "Password"), closed, Icons.Rounded.Lock) { closed = true }
            }
            if (closed) {
                Field(password, s.t("كلمة السر", "Password")) { password = it.take(60) }
                Text(s.t("لا يُفتح الملف بدونها، ولا يمكن استعادتها إن نُسيت.", "The file cannot be opened without it, and it cannot be recovered if forgotten."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Label(s.t("علامة مائية", "Watermark"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("بدون علامة", "No watermark"), !marked) { marked = false }
                Chip(s.t("نص على الصفحات", "Text on the pages"), marked) { marked = true }
            }
            if (marked) Field(water, s.t("مثل: نسخة للبنك فقط", "Such as: copy for the bank only")) { water = it.take(60) }
            PillButton(if (ready) s.t("مشاركة PDF", "Share PDF") else s.t("تُجهَّز الصفحات…", "Preparing pages…"), Icons.Rounded.Share, Modifier.fillMaxWidth().padding(top = 8.dp), busy = once.busy || !ready) {
                if (can) once {
                    val f = file()
                    if (f != null) Export.share(context, listOf(f), "application/pdf", name) else notes.say(failed)
                    onClose()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(s.t("حفظ في الهاتف", "Save to phone"), Icons.Rounded.SaveAlt, Modifier.weight(1f), dark = false) {
                    if (can) once {
                        val f = file()
                        made = f
                        if (f != null) save.launch(f.name) else { notes.say(failed); onClose() }
                    }
                }
                PillButton(s.t("كصور", "As pictures"), Icons.Rounded.Image, Modifier.weight(1f), dark = false) {
                    if (ready) once {
                        val files = Export.pictures(context, doc.pages, name.ifBlank { doc.name }, water.trim().takeIf { marked && it.isNotEmpty() })
                        if (files.size == doc.pages.size) Export.share(context, files, "image/jpeg", name) else notes.say(failed)
                        onClose()
                    }
                }
            }
        }
    }
}

@Composable
fun Label(text: String) = Text(text, color = Bam.Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))


/** Lets the user choose the folder a document lies in, or make a new one for it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoveDialog(doc: Doc, onClose: () -> Unit) {
    var making by rememberSaveable { mutableStateOf(false) }
    fun go(id: String) { Store.change(doc.id) { it.copy(folder = id) }; onClose() }
    if (making) return AskDialog(tr("مجلد جديد", "New folder"), "", tr("إنشاء", "Create"), onClose) { go(Folders.add(it)) }
    Dialog(onClose) {
        Column(Modifier.soft(Tone.FLOAT, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(tr("نقل إلى مجلد", "Move to a folder"), color = Bam.Ink, style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(tr("بلا مجلد", "No folder"), Folders.of(doc.folder) == null) { go("") }
                Folders.all.forEach { f -> Chip(f.name, doc.folder == f.id, if (f.locked) Icons.Rounded.Lock else null) { go(f.id) } }
            }
            PillButton(tr("مجلد جديد", "New folder"), Icons.Rounded.CreateNewFolder, Modifier.fillMaxWidth(), dark = false) { making = true }
        }
    }
}
