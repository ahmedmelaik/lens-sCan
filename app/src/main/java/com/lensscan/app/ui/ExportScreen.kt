package com.lensscan.app.ui

import androidx.compose.foundation.layout.ColumnScope
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lensscan.app.core.PaperSize
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Export
import com.lensscan.app.data.Page
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Board
import com.lensscan.app.ui.components.ChoiceRow
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.KeyShape
import com.lensscan.app.ui.components.Machine
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Tint
import java.io.File
import java.util.Locale

/** A copy that has come out: its files, their kind and where they went. */
private class Made(val files: List<File>, val pages: Int, val photos: Boolean)

/** Gives a document out as a PDF or pictures, all pages or some. [only] is the page to begin with when it was opened from one. */
@Composable
fun ExportScreen(doc: Doc, notes: Notes, nav: Nav, only: String? = null, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(doc.name) }
    var photos by rememberSaveable { mutableStateOf(only != null) }
    var chosen by rememberSaveable { mutableStateOf(if (only != null) listOf(only) else doc.pages.map { it.id }) }
    var join by rememberSaveable { mutableStateOf(doc.card) }
    var quality by rememberSaveable { mutableStateOf(Quality.BEST) }
    var size by rememberSaveable { mutableStateOf(PaperSize.A4) }
    var card by rememberSaveable { mutableStateOf(doc.card) }
    var closed by rememberSaveable { mutableStateOf(false) }
    var password by rememberSaveable { mutableStateOf("") }
    var marked by rememberSaveable { mutableStateOf(false) }
    var water by rememberSaveable { mutableStateOf("") }
    var naming by rememberSaveable { mutableStateOf(false) }
    var made by remember { mutableStateOf<File?>(null) }
    var out by remember { mutableStateOf<Made?>(null) }
    val once = rememberOnce()
    val failed = s.t("تعذّر إنشاء الملف. تأكد من وجود مساحة على الهاتف.", "The file could not be made. Check the free space on your phone.")
    val pages = doc.pages.filter { it.id in chosen }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { to: Uri? ->
        val f = made
        if (to != null && f != null) once { if (Export.copy(context, f, to)) out = Made(listOf(f), pages.size, false) else notes.say(failed) }
    }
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
        val files = pictures()
        if (Export.gallery(context.applicationContext, files)) out = Made(files, pages.size, true) else notes.say(failed)
    }
    fun why() = notes.say(
        when {
            pages.isEmpty() -> s.t("اختر صفحة واحدة أو أكثر", "Choose one page or more")
            !ready -> s.t("تُجهَّز الصفحات…", "The pages are being made…")
            else -> s.t("اكتب كلمة السر أولًا", "Type the password first")
        },
    )
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) keep() else notes.say(s.t("اسمح بالوصول إلى التخزين لحفظ الصور", "Allow storage access to save pictures")) }
    BackHandler(onBack = onClose)
    out?.let { o ->
        return OutScreen(
            title, s.pages(o.pages) + s.t("، ", ", ") + bytes(o.files.sumOf { it.length() }, s), if (o.photos) s.t("في المعرض، في ألبوم Naskh", "In your gallery, in the Naskh album") else s.t("محفوظة في هاتفك", "Saved on your phone"),
            o.files, if (o.photos) Export.JPEG else Export.PDF, notes, onClose, { PagePicture(doc.pages.firstOrNull { p -> p.ready }, it) },
        ) { PillButton(s.t("تصوير مستند آخر", "Scan another"), Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth()) { nav.open("camera::DOC") } }
    }

    Column(Modifier.fillMaxSize()) {
        TopRow(s.t("إخراج المستند", "Give out a copy"), title, onClose, { naming = true }) { RoundButton(Icons.Rounded.Edit, s.t("اسم الملف", "File name")) { naming = true } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(bottom = 12.dp)) {
                    Sheets(doc.pages, chosen, doc.pages.indexOfFirst { it.id == only }) { chosen = it }
                    if (doc.pages.size > 1) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Hint(if (pages.size == doc.pages.size) s.t("كل الصفحات (${pages.size})", "All pages (${pages.size})") else s.t("${pages.size} من ${doc.pages.size}", "${pages.size} of ${doc.pages.size}"))
                        Box(Modifier.weight(1f))
                        val all = pages.size == doc.pages.size
                        Text(
                            if (all) s.t("إلغاء التحديد", "Choose none") else s.t("تحديد الكل", "Choose all"), color = Tint.Glow, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.clip(KeyShape).clickable(role = Role.Button) { chosen = if (all) emptyList() else doc.pages.map { it.id } }.padding(horizontal = 10.dp, vertical = 13.dp),
                        )
                    }
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NamedKey(Icons.Rounded.PictureAsPdf, s.t("ملف PDF", "PDF file"), Modifier.weight(1f), if (photos) Tone.KEY else Tone.PICKED, !photos) { photos = false }
                    NamedKey(Icons.Rounded.Image, s.t("صور", "Pictures"), Modifier.weight(1f), if (photos) Tone.PICKED else Tone.KEY, photos) { photos = true }
                }
                Board {
                    ChoiceRow(s.t("الجودة", "Quality"), quality, listOf(Quality.BEST to s.t("الأعلى", "Best"), Quality.MEDIUM to s.t("متوسطة", "Medium"), Quality.SMALL to s.t("حجم صغير", "Small file")), true) { quality = it }
                    if (photos && pages.size > 1) ChoiceRow(s.t("شكل الصور", "How"), join, listOf(false to s.t("صورة لكل صفحة", "One for each page"), true to if (doc.card) s.t("الوجهان في صورة واحدة", "Both sides in one") else s.t("كلها في صورة واحدة", "All in one picture"))) { join = it }
                    if (!photos) {
                        ChoiceRow(s.t("الورقة", "Paper"), if (card) 2 else if (size == PaperSize.A4) 0 else 1, listOf(0 to "A4", 1 to s.t("بحجم الصفحة", "Page's own size"), 2 to s.t("وجهان في ورقة", "Two on a sheet"))) { card = it == 2; size = if (it == 1) PaperSize.FIT else PaperSize.A4 }
                        ChoiceRow(s.t("كلمة سر", "Password"), closed, listOf(false to s.t("بدون", "None"), true to s.t("بكلمة سر", "With a password"))) { closed = it }
                        if (closed) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
                            Field(password, s.t("اكتب كلمة السر", "Type the password")) { password = it.take(60) }
                            Text(s.t("لا يُفتح الملف بدونها، ولا يمكن استعادتها إن نُسيت.", "The file cannot be opened without it, and it cannot be recovered if forgotten."), color = Tint.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    ChoiceRow(s.t("علامة مائية", "Watermark"), marked, listOf(false to s.t("بدون علامة", "No watermark"), true to s.t("نص على الصفحات", "Text on the pages"))) { marked = it }
                    if (marked) Field(water, s.t("مثل: نسخة للبنك فقط", "Such as: copy for the bank only"), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { water = it.take(60) }
                }
            }
        }
        // Always in reach, however long the choices above are.
        Panel(Modifier.imePadding()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(if (ready) s.t("إرسال", "Send") else s.t("تُجهَّز…", "Preparing…"), Icons.Rounded.Share, Modifier.weight(1f), busy = once.busy || !ready) {
                    if (!can) why() else once {
                        if (photos) pictures().let { if (it.isNotEmpty()) Export.share(context, it, Export.JPEG, title) else notes.say(failed) }
                        else pdf().let { if (it != null) Export.share(context, listOf(it), Export.PDF, title) else notes.say(failed) }
                    }
                }
                PillButton(if (photos) s.t("حفظ في المعرض", "Save to gallery") else s.t("حفظ في الهاتف", "Save to phone"), Icons.Rounded.SaveAlt, Modifier.weight(1f), dark = false, busy = once.busy || !ready) {
                    if (!can) why()
                    else if (photos) {
                        if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) allow.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else keep()
                    } else once {
                        val f = pdf()
                        made = f
                        if (f != null) save.launch(f.name) else notes.say(failed)
                    }
                }
            }
        }
    }
    if (naming) AskDialog(s.t("اسم الملف", "File name"), name, s.t("حفظ", "Save"), { naming = false }) { name = it }
}

/** The pages on the glass. A tap takes one in or leaves it out. */
@Composable
private fun Sheets(pages: List<Page>, chosen: List<String>, from: Int, onChange: (List<String>) -> Unit) {
    val s = LocalStrings.current
    LazyRow(Modifier.fillMaxWidth(), rememberLazyListState(from.coerceAtLeast(0)), PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
        itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
            val on = p.id in chosen
            Box(
                Modifier.size(100.dp, 146.dp).clickable(enabled = pages.size > 1, role = Role.Checkbox) { onChange(if (on) chosen - p.id else chosen + p.id) }
                    .semantics { selected = on; contentDescription = s.t("صفحة ${i + 1}", "Page ${i + 1}") },
            ) {
                PagePicture(p, Modifier.fillMaxWidth().height(133.dp).alpha(if (on) 1f else 0.4f))
                Box(Modifier.align(Alignment.BottomCenter).size(26.dp).clip(CircleShape).background(if (on) Tint.Green else Tone.ON_GLASS.colors.face), contentAlignment = Alignment.Center) {
                    if (on) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) else Text("${i + 1}", color = Tint.OnGlass, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** The end of it: the copy comes out of the machine. [line] stands on the display, [picture] is the paper and [first] the keys above "Send" and "Open". */
@Composable
internal fun OutScreen(title: String, line: String, hint: String, files: List<File>, kind: String, notes: Notes, onClose: () -> Unit, picture: @Composable (Modifier) -> Unit, first: @Composable ColumnScope.() -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    val slide = remember { Animatable(0f) }
    LaunchedEffect(Unit) { slide.animateTo(1f, tween(1400)) }
    Column(Modifier.fillMaxSize()) {
        TopRow(title, onBack = onClose)
        Machine(Modifier.fillMaxSize(), keys = {
            first()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(s.t("إرسال", "Send"), Icons.Rounded.Share, Modifier.weight(1f), dark = false) { Export.share(context, files, kind, title) }
                PillButton(s.t("فتح", "Open"), Icons.Rounded.Description, Modifier.weight(1f), dark = false) {
                    if (!Export.open(context, files.first(), kind)) notes.say(s.t("لا يوجد تطبيق يفتح هذا الملف", "No app here opens this file"))
                }
            }
        }) { room ->
            Column(room) {
                Column(Modifier.fillMaxWidth().background(Tint.Panel).padding(start = 24.dp, end = 24.dp, top = 20.dp), Arrangement.spacedBy(20.dp)) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Tint.Lcd).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), Tint.OnLcd)
                        Text(line, color = Tint.OnLcd, style = MaterialTheme.typography.titleMedium)
                    }
                    Box(Modifier.fillMaxWidth().height(17.dp).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp)).background(Tint.Glass))
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    val tall = (maxHeight - 12.dp).coerceAtLeast(0.dp)
                    // The lower half of the slot. The paper comes out in front of it.
                    Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(17.dp).clip(RoundedCornerShape(bottomStart = 17.dp, bottomEnd = 17.dp)).background(Tint.Glass))
                    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopCenter) {
                        picture(Modifier.graphicsLayer { translationY = -size.height * (1f - slide.value * 0.94f) }.height(tall).aspectRatio(0.72f, true).shadow(6.dp))
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(s.t("خرجت النسخة", "Your copy is out"), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(6.dp))
                    Hint(hint)
                }
            }
        }
    }
}

internal fun bytes(n: Long, s: Strings) = if (n < 1_000_000) "${(n / 1000).coerceAtLeast(1)} " + s.t("كيلوبايت", "KB") else String.format(Locale.US, "%.1f ", n / 1e6) + s.t("ميجابايت", "MB")
