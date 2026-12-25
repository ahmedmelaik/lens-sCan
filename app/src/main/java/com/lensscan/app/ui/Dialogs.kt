package com.lensscan.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.lensscan.app.core.PaperSize
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Export
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.Page
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.bleed
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.Bam
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NameDialog(doc: Doc, onClose: () -> Unit) {
    val ideas by produceState(emptyList<String>(), doc.id) { value = withContext(Dispatchers.Default) { Texts.ideas(doc).map { it.text } } }
    AskDialog(tr("اسم المستند", "Document name"), doc.name, tr("حفظ", "Save"), onClose, ideas) { Store.rename(doc.id, it) }
}

/** Asks for one line of text. [ideas] can be taken with a tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskDialog(title: String, name: String, yes: String, onClose: () -> Unit, ideas: List<String> = emptyList(), onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    Dialog(onClose) {
        Column(Modifier.soft(Tone.FLOAT, RoundedCornerShape(28.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(title, color = Bam.Ink, style = MaterialTheme.typography.titleLarge)
            Field(text, title) { text = it.take(80) }
            if (ideas.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("من نص المستند", "From its text"), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { ideas.forEach { i -> Chip(i, text == i) { text = i } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(yes, null, Modifier.weight(1f)) { if (text.isNotBlank()) onDone(text.trim()); onClose() }
                PillButton(tr("إلغاء", "Cancel"), null, Modifier.weight(1f), dark = false, onClick = onClose)
            }
        }
    }
}

/** What to share: a PDF or pictures, of all pages or some. [only] is the page to begin with when it was opened from one. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(doc: Doc, notes: Notes, only: String? = null, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(doc.name) }
    var photos by rememberSaveable { mutableStateOf(only != null) }
    var some by rememberSaveable { mutableStateOf(only != null) }
    var chosen by rememberSaveable { mutableStateOf(listOfNotNull(only)) }
    var join by rememberSaveable { mutableStateOf(doc.card) }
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
    val pages = if (some) doc.pages.filter { it.id in chosen } else doc.pages
    val ready = pages.all { it.ready }
    // A locked file without a password would be an open one.
    val can = pages.isNotEmpty() && ready && (photos || !closed || password.isNotEmpty())
    val mark = water.trim().takeIf { marked && it.isNotEmpty() }
    val title = name.ifBlank { doc.name }
    suspend fun pdf(): File? {
        Texts.ready(doc.id)
        return Export.pdf(context, doc.copy(pages = pages), title, quality, size, card, password.takeIf { closed }, mark)
    }
    suspend fun pictures() = Export.pictures(context, pages, title, quality, mark, join, doc.card)
    fun keep() = once {
        val ok = Export.gallery(context.applicationContext, pictures())
        notes.say(if (ok) s.t("حُفظت الصور في المعرض، في ألبوم Naskh", "Saved to your gallery, in the Naskh album") else failed)
        onClose()
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) keep() else notes.say(s.t("اسمح بالوصول إلى التخزين لحفظ الصور", "Allow storage access to save pictures")) }

    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = Bam.Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 18.dp)) {
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(s.t("مشاركة وحفظ", "Share and save"), color = Bam.Ink, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(s.t("ملف PDF", "PDF file"), !photos, Icons.Rounded.PictureAsPdf) { photos = false }
                    Chip(s.t("صور", "Pictures"), photos, Icons.Rounded.Image) { photos = true }
                }
                if (doc.pages.size > 1) {
                    Label(s.t("الصفحات", "Pages"))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Chip(s.t("الكل (${doc.pages.size})", "All (${doc.pages.size})"), !some) { some = false }
                        Chip(if (some && chosen.isNotEmpty()) s.t("المختارة (${pages.size})", "Chosen (${pages.size})") else s.t("اختيار صفحات", "Choose pages"), some) { some = true }
                    }
                    if (some) {
                        PagePick(doc.pages, chosen, doc.pages.indexOfFirst { it.id == only }) { chosen = it }
                        if (chosen.isEmpty()) Text(s.t("اضغط على صفحة واحدة أو أكثر", "Tap one page or more"), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (photos && pages.size > 1) {
                    Label(s.t("شكل الصور", "How"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Chip(s.t("صورة لكل صفحة", "One for each page"), !join) { join = false }
                        Chip(if (doc.card) s.t("الوجهان في صورة واحدة", "Both sides in one") else s.t("كلها في صورة واحدة", "All in one picture"), join) { join = true }
                    }
                }
                Field(name, s.t("اسم الملف", "File name")) { name = it.take(80) }

                Label(s.t("الجودة", "Quality"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(s.t("الأعلى", "Best"), quality == Quality.BEST) { quality = Quality.BEST }
                    Chip(s.t("متوسطة", "Medium"), quality == Quality.MEDIUM) { quality = Quality.MEDIUM }
                    Chip(s.t("حجم صغير", "Small file"), quality == Quality.SMALL) { quality = Quality.SMALL }
                }
                if (!photos) {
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
                }
                Label(s.t("علامة مائية", "Watermark"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(s.t("بدون علامة", "No watermark"), !marked) { marked = false }
                    Chip(s.t("نص على الصفحات", "Text on the pages"), marked) { marked = true }
                }
                if (marked) Field(water, s.t("مثل: نسخة للبنك فقط", "Such as: copy for the bank only")) { water = it.take(60) }
            }
            // Always in reach, however long the choices above are.
            Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(if (ready) s.t("إرسال", "Send") else s.t("تُجهَّز…", "Preparing…"), Icons.Rounded.Share, Modifier.weight(1f), busy = once.busy || !ready) {
                    if (can) once {
                        if (photos) pictures().let { if (it.isNotEmpty()) Export.share(context, it, "image/jpeg", title) else notes.say(failed) }
                        else pdf().let { if (it != null) Export.share(context, listOf(it), "application/pdf", title) else notes.say(failed) }
                        onClose()
                    }
                }
                PillButton(if (photos) s.t("حفظ في المعرض", "Save to gallery") else s.t("حفظ في الهاتف", "Save to phone"), Icons.Rounded.SaveAlt, Modifier.weight(1f), dark = false, busy = once.busy || !ready) {
                    if (!can) return@PillButton
                    if (photos) {
                        if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) allow.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else keep()
                    } else once {
                        val f = pdf()
                        made = f
                        if (f != null) save.launch(f.name) else { notes.say(failed); onClose() }
                    }
                }
            }
        }
    }
}

/** The pages in a row, any of which can be chosen. */
@Composable
private fun PagePick(pages: List<Page>, chosen: List<String>, from: Int = 0, onChange: (List<String>) -> Unit) {
    val s = LocalStrings.current
    LazyRow(Modifier.bleed(22.dp), rememberLazyListState(from.coerceAtLeast(0)), PaddingValues(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
            val on = p.id in chosen
            val shape = RoundedCornerShape(12.dp)
            Box(Modifier.size(70.dp, 94.dp).clip(shape).border(if (on) 3.dp else 1.dp, if (on) Bam.Coral else Bam.Stroke, shape).clickable { onChange(if (on) chosen - p.id else chosen + p.id) }.semantics { selected = on; contentDescription = s.t("صفحة ${i + 1}", "Page ${i + 1}") }) {
                PagePicture(p, Modifier.fillMaxSize().padding(if (on) 3.dp else 1.dp), 10.dp)
                Box(Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp).clip(CircleShape).background(if (on) Bam.Coral else Color(0xCC1F2321)), contentAlignment = Alignment.Center) {
                    if (on) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(15.dp)) else Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Moves or copies pages: what is asked in both sheets below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeepChips(keep: Boolean, onChange: (Boolean) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Chip(tr("نقل الصفحات", "Move the pages"), !keep) { onChange(false) }
    Chip(tr("نسخها وإبقاء الأصل", "Copy, keep the original"), keep) { onChange(true) }
}

/** Joins other documents to the end of this one, in the order they are tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeSheet(doc: Doc, others: List<Doc>, notes: Notes, onClose: () -> Unit) {
    val s = LocalStrings.current
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    var keep by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = Bam.Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s.t("دمج المستندات", "Merge documents"), color = Bam.Ink, style = MaterialTheme.typography.headlineSmall)
                Text(s.t("تُضاف إلى نهاية «${doc.name}» بترتيب اختيارك", "They go to the end of “${doc.name}” in the order you tap them"), color = Bam.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(others, key = { it.id }) { d ->
                    val at = chosen.indexOf(d.id)
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).border(if (at >= 0) 2.dp else 1.dp, if (at >= 0) Bam.Coral else Bam.Stroke, shape)
                            .clickable { chosen = if (at >= 0) chosen - d.id else chosen + d.id }.semantics { selected = at >= 0 }.padding(10.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        PagePicture(d.pages.firstOrNull(), Modifier.size(42.dp, 56.dp), 8.dp)
                        Column(Modifier.weight(1f)) {
                            Text(d.name, color = Bam.Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.pages(d.pages.size), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (at >= 0) Box(Modifier.size(26.dp).clip(CircleShape).background(Bam.Coral), contentAlignment = Alignment.Center) { Text("${at + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                KeepChips(keep) { keep = it }
                PillButton(if (chosen.isEmpty()) s.t("اختر مستندًا أو أكثر", "Choose one or more") else s.t("دمج", "Merge"), Icons.AutoMirrored.Rounded.MergeType, Modifier.fillMaxWidth(), dark = chosen.isNotEmpty()) {
                    if (chosen.isEmpty()) return@PillButton
                    // Not bound to the sheet, which closes at once.
                    Jobs.launch {
                        val undo = Store.merge(doc.id, chosen, keep)
                        if (undo == null) notes.say(s.t("تعذّر الدمج. تأكد من وجود مساحة على الهاتف.", "Merging failed. Check the free space on your phone.")) else notes.say(s.t("دُمجت المستندات", "Documents merged"), s.t("تراجع", "Undo"), undo)
                    }
                    onClose()
                }
            }
        }
    }
}

/** Takes pages out into a document of their own, or gives every page one. [onGone] is called when nothing stays in this one. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PartSheet(doc: Doc, notes: Notes, onGone: () -> Unit, onClose: () -> Unit) {
    val s = LocalStrings.current
    var each by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    var keep by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val some = doc.pages.map { it.id }.filter { it in chosen }
    val all = !each && !keep && some.size == doc.pages.size
    val can = each || some.isNotEmpty() && !all
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = Bam.Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(s.t("تقسيم المستند", "Split the document"), color = Bam.Ink, style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("فصل صفحات أختارها", "Pages I choose"), !each) { each = false }
                Chip(s.t("مستند لكل صفحة", "One for each page"), each) { each = true }
            }
            if (!each) {
                PagePick(doc.pages, chosen) { chosen = it }
                Text(
                    if (all) s.t("اترك صفحة واحدة على الأقل في هذا المستند", "Leave at least one page in this document") else s.t("اختر الصفحات التي تخرج إلى مستند جديد", "Choose the pages that go to a new document"),
                    color = if (all) Bam.Coral else Bam.Muted, style = MaterialTheme.typography.bodySmall,
                )
                Field(name, s.t("اسم المستند الجديد (اختياري)", "Name of the new document (optional)")) { name = it.take(80) }
            }
            KeepChips(keep) { keep = it }
            PillButton(if (each) s.t("إنشاء ${s.docs(doc.pages.size)}", "Make ${s.docs(doc.pages.size)}") else s.t("إنشاء مستند جديد", "Make a new document"), Icons.Rounded.ContentCut, Modifier.fillMaxWidth(), dark = can) {
                if (!can) return@PillButton
                val groups = if (each) doc.pages.map { listOf(it.id) } else listOf(some)
                Jobs.launch {
                    val undo = Store.part(doc.id, groups, if (each) "" else name.trim(), keep)
                    if (undo == null) notes.say(s.t("تعذّر التقسيم. تأكد من وجود مساحة على الهاتف.", "Splitting failed. Check the free space on your phone."))
                    else notes.say(if (each) s.t("صار لكل صفحة مستند", "Every page has its own document") else s.t("المستند الجديد في الرئيسية", "The new document is on the home screen"), s.t("تراجع", "Undo"), undo)
                }
                onClose()
                if (each && !keep) onGone()
            }
        }
    }
}

/** Whether the backup gets a password, and which. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupDialog(onClose: () -> Unit, onDone: (String?) -> Unit) {
    var closed by rememberSaveable { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    val can = !closed || text.trim().length >= 6
    Dialog(onClose) {
        Column(Modifier.soft(Tone.FLOAT, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(tr("نسخة احتياطية", "Backup"), color = Bam.Ink, style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(tr("بكلمة سر", "With a password"), closed, Icons.Rounded.Lock) { closed = true }
                Chip(tr("بدون", "Without"), !closed) { closed = false }
            }
            if (closed) Field(text, tr("كلمة السر (6 أحرف على الأقل)", "Password (6 characters or more)")) { text = it.take(80) }
            Text(
                if (closed) tr("اكتبها واحتفظ بها في مكان آمن. إن نُسيت فلا يمكن فتح النسخة أبدًا.", "Write it down and keep it safe. If it is forgotten, the backup can never be opened.") else tr("يستطيع أي شخص يصل إلى الملف أن يرى مستنداتك.", "Anyone who gets the file can see your documents."),
                color = Bam.Muted, style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(tr("حفظ", "Save"), null, Modifier.weight(1f), dark = can) { if (can) { onDone(if (closed) text.trim() else null); onClose() } }
                PillButton(tr("إلغاء", "Cancel"), null, Modifier.weight(1f), dark = false, onClick = onClose)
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
