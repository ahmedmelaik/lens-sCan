package com.lensscan.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lensscan.app.data.Desk
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Export
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.PdfEdit
import com.lensscan.app.data.PdfIn
import com.lensscan.app.data.Quality
import com.lensscan.app.data.Store
import com.lensscan.app.data.Tool
import com.lensscan.app.ui.components.Board
import com.lensscan.app.ui.components.ChoiceRow
import com.lensscan.app.ui.components.Field
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.KeyShape
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Tint
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private fun toolName(t: Tool, s: Strings) = when (t) {
    Tool.WORD -> "Word"
    Tool.EXCEL -> "Excel"
    Tool.SLIDES -> "PowerPoint"
    Tool.PICTURES -> s.t("صور", "Pictures")
    Tool.LONG -> s.t("صورة طويلة", "Long picture")
    Tool.TEXT -> s.t("تعديل الكلام", "Edit text")
    Tool.SIGN -> s.t("توقيع", "Sign")
    Tool.WATER -> s.t("علامة مائية", "Watermark")
    Tool.MERGE -> s.t("دمج ملفات", "Merge files")
    Tool.EXTRACT -> s.t("استخراج صفحات", "Extract pages")
    Tool.ORDER -> s.t("ترتيب الصفحات", "Arrange pages")
    Tool.LOCK -> s.t("قفل بكلمة سر", "Lock")
    Tool.UNLOCK -> s.t("فتح القفل", "Unlock")
    Tool.SHRINK -> s.t("ضغط الملف", "Compress")
}

private fun toolIcon(t: Tool): ImageVector = when (t) {
    Tool.WORD -> Icons.Rounded.Description
    Tool.EXCEL -> Icons.Rounded.TableChart
    Tool.SLIDES -> Icons.Rounded.Slideshow
    Tool.PICTURES -> Icons.Rounded.Image
    Tool.LONG -> Icons.Rounded.ViewDay
    Tool.TEXT -> Icons.Rounded.EditNote
    Tool.SIGN -> Icons.Rounded.Draw
    Tool.WATER -> Icons.Rounded.BrandingWatermark
    Tool.MERGE -> Icons.AutoMirrored.Rounded.MergeType
    Tool.EXTRACT -> Icons.Rounded.ContentCut
    Tool.ORDER -> Icons.Rounded.SwapVert
    Tool.LOCK -> Icons.Rounded.Lock
    Tool.UNLOCK -> Icons.Rounded.LockOpen
    Tool.SHRINK -> Icons.Rounded.Compress
}

/** What the tool does, for the screen where it is used. */
private fun toolHint(t: Tool, s: Strings): String? = when (t) {
    Tool.WORD -> s.t("ينتقل الكلام والفقرات. الجداول والصور لا تنتقل.", "Text and paragraphs come over. Tables and pictures do not.")
    Tool.EXCEL -> s.t("يناسب الصفحات التي فيها جداول. راجع الأرقام بعد التحويل.", "Best for pages with tables. Check the numbers afterwards.")
    Tool.SLIDES -> s.t("كل صفحة تصير شريحة كصورة، فلا يُعدَّل كلامها.", "Each page becomes a slide as a picture, so its text cannot be edited.")
    Tool.TEXT -> s.t("اختر الصفحة التي تريد تعديلها. تُحفظ نسخة من الملف في مستنداتك.", "Choose the page to edit. A copy of the file is kept in your documents.")
    Tool.SIGN -> s.t("اختر الصفحة التي ستوقّعها. تُحفظ نسخة من الملف في مستنداتك.", "Choose the page to sign. A copy of the file is kept in your documents.")
    Tool.SHRINK -> s.t("يصغّر الصور داخل الملف، ويبقى الكلام واضحًا.", "Makes the pictures in the file smaller; text stays sharp.")
    Tool.ORDER -> s.t("اختر صفحة، ثم انقلها أو دوّرها أو احذفها", "Choose a page, then move, turn or remove it")
    Tool.EXTRACT -> s.t("اختر الصفحات التي تخرج في ملف جديد", "Choose the pages for the new file")
    Tool.UNLOCK -> s.t("ستخرج نسخة تُفتح بدون كلمة سر", "You get a copy that opens without a password")
    else -> null
}

private val groups = listOf(
    listOf(Tool.WORD, Tool.EXCEL, Tool.SLIDES, Tool.PICTURES, Tool.LONG),
    listOf(Tool.TEXT, Tool.SIGN, Tool.WATER),
    listOf(Tool.MERGE, Tool.EXTRACT, Tool.ORDER),
    listOf(Tool.SHRINK, Tool.LOCK, Tool.UNLOCK),
)

/** All that can be done with PDF files. [docId] is the document they are for; without one each tool asks for a file first. */
@Composable
fun ToolsScreen(docId: String?, nav: Nav, notes: Notes, pickPdf: () -> Unit) {
    val s = LocalStrings.current
    var asking by rememberSaveable { mutableStateOf<Tool?>(null) }
    val doc = docId?.let { Store.doc(it) }
    if (docId != null && doc == null) { LaunchedEffect(Unit) { nav.leave("tools:$docId") }; return }
    Source(notes, { t, id -> nav.open("tool:$t:$id") }) { source ->
        Column(Modifier.fillMaxSize()) {
            TopRow(s.t("أدوات PDF", "PDF tools"), doc?.name ?: s.t("لأي ملف على هاتفك أو في مستنداتك", "For any file on your phone or in your documents"), { nav.back() })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(10.dp)) {
                val titles = listOf(s.t("تحويل إلى", "Convert to"), s.t("الكتابة على الملف", "Write on it"), s.t("الصفحات", "Pages"), s.t("الحجم والحماية", "Size and protection"))
                groups.forEachIndexed { i, g ->
                    Label(titles[i])
                    // A document of ours has no password to take off.
                    Keys(g.filter { doc == null || it != Tool.UNLOCK }.map { t ->
                        Triple(toolIcon(t), toolName(t, s)) {
                            if (doc != null) source.take(t, doc) else if (t == Tool.UNLOCK) source.phone(t) else asking = t
                        }
                    })
                }
                if (doc == null) {
                    Label(s.t("في نسخ", "In Naskh"))
                    Keys(listOf(
                        Triple(Icons.Rounded.FileOpen, s.t("إضافة ملف PDF", "Add a PDF"), pickPdf),
                        Triple(Icons.Rounded.Gesture, s.t("توقيعاتي", "Signatures")) { nav.open("marks") },
                    ))
                }
            }
        }
        asking?.let { t -> SourceSheet(toolName(t, s), { asking = null }, { asking = null; source.phone(t) }) { asking = null; source.take(t, it) } }
    }
}

/** Three keys in a row, all equally wide. */
@Composable
private fun Keys(all: List<Triple<ImageVector, String, () -> Unit>>) = all.chunked(3).forEach { row ->
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { (icon, name, go) -> NamedKey(icon, name, Modifier.weight(1f), onClick = go) }
        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
    }
}

/** Ways to bring a file to the desk. */
private class Sources(val phone: (Tool) -> Unit, val take: (Tool, Doc) -> Unit)

/** [content] with ways to bring in a file; [got] is told its id. Asks for a password where one is needed. */
@Composable
private fun Source(notes: Notes, got: (Tool, String) -> Unit, content: @Composable (Sources) -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current.applicationContext
    var tool by rememberSaveable { mutableStateOf(Tool.WORD) }
    var locked by remember { mutableStateOf<Uri?>(null) }
    val once = rememberOnce()
    val bad = s.t("تعذّر فتح الملف", "The file could not be opened")
    fun open(uri: Uri, password: String? = null) = once {
        try { got(tool, Desk.take(context, uri, password)) } catch (e: CancellationException) { throw e } catch (_: PdfIn.Locked) {
            if (password != null) notes.say(s.t("كلمة السر غير صحيحة", "Wrong password"))
            locked = uri
        } catch (_: PdfEdit.Mixed) { notes.say(mixed(s)); locked = uri } catch (_: Exception) { notes.say(bad) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) open(it) }
    Box(Modifier.fillMaxSize()) {
        content(Sources({ t -> tool = t; pick.launch(arrayOf("application/pdf")) }) { t, d ->
            when {
                d.pages.isEmpty() -> notes.say(s.t("المستند فارغ", "The document is empty"))
                d.pages.any { !it.ready } -> notes.say(s.t("تُجهَّز الصفحات، حاول بعد لحظات", "The pages are being made; try again in a moment"))
                else -> once { val id = Desk.take(context, d); if (id != null) got(t, id) else notes.say(bad) }
            }
        })
        if (once.busy) Busy(s.t("يُفتح الملف…", "Opening the file…"))
    }
    locked?.let { u -> AskDialog(s.t("كلمة سر الملف", "The file's password"), "", s.t("فتح", "Open"), { locked = null }) { locked = null; open(u, it) } }
}

internal fun mixed(s: Strings) = s.t("كلمة السر العربية يجب أن تبدأ وتنتهي بحرف عربي. الأسهل حروف إنجليزية وأرقام.", "An Arabic password has to begin and end with an Arabic letter. English letters and digits are easier.")

/** Covers the screen while something is done that must not be disturbed. */
@Composable
private fun Busy(text: String) = Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Tint.Lcd).padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(22.dp), color = Tint.OnLcd, strokeWidth = 2.5.dp)
        Text(text, color = Tint.OnLcd, style = MaterialTheme.typography.titleMedium)
    }
}

/** Where the file comes from: the phone, or a document of ours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceSheet(title: String, onClose: () -> Unit, onPhone: () -> Unit, onDoc: (Doc) -> Unit) {
    val s = LocalStrings.current
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = Tint.Ground) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.padding(horizontal = 20.dp), color = Tint.Ink, style = MaterialTheme.typography.headlineSmall)
            PillButton(s.t("ملف PDF من الهاتف", "A PDF on the phone"), Icons.Rounded.PhoneAndroid, Modifier.fillMaxWidth().padding(horizontal = 20.dp), onClick = onPhone)
            // Papers of a locked folder do not show here.
            val docs = Store.docs.filter { it.pages.isNotEmpty() && !Folders.isLocked(it) }
            if (docs.isNotEmpty()) Text(s.t("أو من مستنداتك", "Or one of your documents"), Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp), color = Tint.Ink, style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                items(docs, key = { it.id }) { d -> DocRow(d, Modifier.clip(KeyShape).clickable(role = Role.Button) { onDoc(d) }) }
            }
        }
    }
}

/** A document in a list: its first page, and beside it the name, when it was made and how many pages it has. */
@Composable
fun DocRow(d: Doc, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    val s = LocalStrings.current
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        PagePicture(d.pages.firstOrNull(), Modifier.size(52.dp, 68.dp).border(1.dp, Color(0xFFB9C1BF), RoundedCornerShape(3.dp)))
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(d.name, color = Tint.Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(moment(d.time, s), color = Tint.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text(if (d.card) s.t("بطاقة، ", "Card, ") + s.pages(d.pages.size) else s.pages(d.pages.size), color = Tint.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        end()
    }
}

/** A file on the desk whose pages can be looked at, one after the other. */
private class Peek(file: File) {
    private val pdf = PdfIn.of(file)
    private val one = Mutex()
    private var open = true
    val pages = pdf.pages

    suspend fun page(i: Int): Bitmap? = withContext(Dispatchers.IO) { one.withLock { if (open) runCatching { pdf.page(i, 420) }.getOrNull() else null } }

    suspend fun close() = withContext(Dispatchers.IO) { one.withLock { open = false; pdf.close() } }
}

/** One tool with the file it works on. [first] is its id on the desk. */
@Composable
fun ToolScreen(tool: Tool, first: String, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var ids by rememberSaveable { mutableStateOf(listOf(first)) }
    val file = remember(first) { Desk.file(context, first) }
    if (file == null) { LaunchedEffect(Unit) { nav.leave("tool:") }; return }
    var name by rememberSaveable { mutableStateOf(file.nameWithoutExtension) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val peek by produceState<Peek?>(null, first) {
        value = withContext(Dispatchers.IO) { runCatching { Peek(file) }.getOrNull() }
        if (value == null) { notes.say(s.t("تعذّر فتح الملف", "The file could not be opened")); nav.leave("tool:") }
    }
    DisposableEffect(peek) { val p = peek; onDispose { if (p != null) Jobs.launch { p.close() } } }

    val one = tool == Tool.TEXT || tool == Tool.SIGN
    // Page numbers from 0. Empty until the file is open.
    var order by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    var chosen by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    var turns by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(peek) {
        val n = peek?.pages ?: return@LaunchedEffect
        if (order.isEmpty()) {
            order = List(n) { it }
            turns = List(n) { 0 }
            chosen = if (tool == Tool.EXTRACT) emptyList() else if (one || tool == Tool.ORDER) listOf(0) else order
        }
    }
    var text by rememberSaveable { mutableStateOf("") }
    var quality by rememberSaveable { mutableStateOf(Quality.MEDIUM) }
    var done by remember { mutableIntStateOf(0) }
    var out by remember { mutableStateOf<List<File>>(emptyList()) }
    val once = rememberOnce()
    val pages = if (tool == Tool.ORDER) order else order.filter { it in chosen }
    val picks = tool in setOf(Tool.WORD, Tool.EXCEL, Tool.SLIDES, Tool.PICTURES, Tool.LONG, Tool.EXTRACT)
    val counted = tool in setOf(Tool.WORD, Tool.EXCEL, Tool.SLIDES, Tool.PICTURES, Tool.LONG)

    if (out.isNotEmpty()) return ToolOut(tool, out, name, file.length(), notes, peek, if (tool == Tool.MERGE) 0 else pages.firstOrNull() ?: 0, nav) { out = emptyList() }

    /** The page as a page of a document of ours, where it can be written on. */
    suspend fun write(i: Int) {
        val kept = Desk.doc(context, first)?.let { Store.doc(it) }
        val id = kept?.id ?: Store.create(name).also { d -> withContext(Dispatchers.Main) { PdfIn.of(file).use { Store.addPdf(d, it) } } }
        val page = Store.doc(id)?.pages?.getOrNull(i) ?: return notes.say(s.t("تعذّرت قراءة الصفحة", "The page could not be read"))
        while (Store.page(id, page.id)?.let { !it.ready && !Store.broken(it) } == true) delay(100)
        nav.via("doc:$id", "${if (tool == Tool.SIGN) "sign" else "edit"}:$id:${page.id}")
    }

    fun go() {
        val why = when {
            order.isEmpty() -> s.t("يُفتح الملف…", "Opening the file…")
            pages.isEmpty() -> s.t("اختر صفحة واحدة أو أكثر", "Choose one page or more")
            tool == Tool.MERGE && ids.size < 2 -> s.t("أضف ملفًا آخر لدمجه", "Add another file to merge")
            tool == Tool.LOCK && text.trim().length < 4 -> s.t("اكتب كلمة سر من 4 أحرف على الأقل", "Type a password of 4 characters or more")
            tool == Tool.WATER && text.isBlank() -> s.t("اكتب نص العلامة أولًا", "Type the watermark first")
            else -> null
        }
        if (why != null) return notes.say(why)
        once {
            done = 0
            try {
                if (one) return@once write(chosen.first())
                val o = Desk.Order(pages, order.associateWith { turns.getOrElse(it) { 0 } }, text.trim(), quality) { s.t("صفحة $it", "Page $it") }
                out = Desk.run(context.applicationContext, tool, ids, name, o) { done = it }
                if (tool == Tool.SHRINK && out[0].length() >= file.length() * 0.97) notes.say(s.t("الملف صغير بالفعل، ولم يتغير حجمه", "The file is small already; its size did not change"))
            } catch (e: CancellationException) { throw e } catch (_: PdfEdit.Mixed) { notes.say(mixed(s)) } catch (_: Throwable) {
                notes.say(s.t("تعذّر إتمام العملية. جرّب صفحات أقل، وتأكد من وجود مساحة على الهاتف.", "That did not work. Try fewer pages and check the free space on your phone."))
            }
        }
    }

    Source(notes, { _, id -> ids = ids + id }) { source ->
        var asking by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            TopRow(toolName(tool, s), name, { nav.back() }, if (one) null else ({ naming = true }))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (tool != Tool.MERGE) Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 12.dp)) {
                        LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                            itemsIndexed(order, key = { _, p -> p }) { at, p ->
                                val on = p in chosen
                                Thumb(peek, p, turns.getOrElse(p) { 0 }, at + 1, on, picks || one || tool == Tool.ORDER) {
                                    chosen = if (one || tool == Tool.ORDER) listOf(p) else if (on) chosen - p else chosen + p
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Hint(if (picks) s.t("${pages.size} من ${order.size}", "${pages.size} of ${order.size}") else s.pages(order.size), Modifier.padding(vertical = 13.dp))
                            Box(Modifier.weight(1f))
                            val all = pages.size == order.size
                            if (picks && order.size > 1) Text(
                                if (all) s.t("إلغاء التحديد", "Choose none") else s.t("تحديد الكل", "Choose all"), color = Tint.Glow, style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clip(KeyShape).clickable(role = Role.Button) { chosen = if (all) emptyList() else order }.padding(horizontal = 10.dp, vertical = 13.dp),
                            )
                        }
                    }
                }
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp)) {
                    toolHint(tool, s)?.let { Hint(it, Modifier.fillMaxWidth()) }
                    when (tool) {
                        Tool.ORDER -> {
                            val p = chosen.firstOrNull()
                            val at = order.indexOf(p)
                            fun move(by: Int) { if (at >= 0 && at + by in order.indices) order = order.toMutableList().also { it.add(at + by, it.removeAt(at)) } }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NamedKey(Icons.Rounded.KeyboardArrowUp, s.t("قدّمها", "Earlier"), Modifier.weight(1f)) { move(-1) }
                                NamedKey(Icons.Rounded.KeyboardArrowDown, s.t("أخّرها", "Later"), Modifier.weight(1f)) { move(1) }
                                NamedKey(Icons.Rounded.RotateRight, s.t("تدوير", "Rotate"), Modifier.weight(1f)) { if (p != null) turns = turns.mapIndexed { i, t -> if (i == p) (t + 1) % 4 else t } }
                                NamedKey(Icons.Rounded.Delete, s.t("حذف", "Delete"), Modifier.weight(1f)) {
                                    if (order.size < 2) notes.say(s.t("لا بد أن تبقى صفحة واحدة", "One page has to stay")) else if (at >= 0) {
                                        val before = order
                                        order = order - order[at]
                                        chosen = listOf(order[at.coerceAtMost(order.lastIndex)])
                                        notes.say(s.t("حُذفت الصفحة", "Page deleted"), s.t("تراجع", "Undo")) { order = before }
                                    }
                                }
                            }
                        }
                        Tool.MERGE -> {
                            Board {
                                ids.forEachIndexed { i, id ->
                                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                        Text("${i + 1}", color = Tint.GreenText, style = MaterialTheme.typography.titleMedium)
                                        Text(remember(id) { Desk.file(context, id)?.nameWithoutExtension.orEmpty() }, Modifier.weight(1f), color = Tint.Ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (i > 0) RoundButton(Icons.Rounded.KeyboardArrowUp, s.t("قدّم الملف", "Move up")) { ids = ids.toMutableList().also { it.add(i - 1, it.removeAt(i)) } }
                                        if (ids.size > 1) RoundButton(Icons.Rounded.Close, s.t("إزالة الملف", "Take out")) { ids = ids - id }
                                    }
                                }
                            }
                            PillButton(s.t("إضافة ملف", "Add a file"), Icons.Rounded.Add, Modifier.fillMaxWidth(), dark = false) { asking = true }
                        }
                        Tool.LOCK -> {
                            Field(text, s.t("اكتب كلمة السر", "Type the password")) { text = it.take(60) }
                            Hint(s.t("لا يُفتح الملف بدونها، ولا يمكن استعادتها إن نُسيت.", "The file cannot be opened without it, and it cannot be recovered if forgotten."), Modifier.fillMaxWidth())
                        }
                        Tool.WATER -> Field(text, s.t("مثل: نسخة للبنك فقط", "Such as: copy for the bank only")) { text = it.take(60) }
                        Tool.SHRINK -> Board { ChoiceRow(s.t("الحجم", "Size"), quality, listOf(Quality.MEDIUM to s.t("متوسط، صور أوضح", "Medium, clearer pictures"), Quality.SMALL to s.t("أصغر حجم", "Smallest")), true) { quality = it } }
                        else -> {}
                    }
                }
            }
            Panel(Modifier.imePadding()) {
                PillButton(
                    when (tool) {
                        Tool.TEXT -> s.t("تعديل هذه الصفحة", "Edit this page")
                        Tool.SIGN -> s.t("توقيع هذه الصفحة", "Sign this page")
                        Tool.MERGE -> s.t("دمج الملفات", "Merge the files")
                        in setOf(Tool.WORD, Tool.EXCEL, Tool.SLIDES, Tool.PICTURES, Tool.LONG) -> s.t("تحويل", "Convert")
                        else -> s.t("إخراج الملف", "Make the file")
                    },
                    toolIcon(tool), Modifier.fillMaxWidth(), busy = once.busy,
                ) { go() }
            }
        }
        if (once.busy) Busy(if (counted && pages.size > 1) s.t("الصفحة ${done + 1} من ${pages.size}", "Page ${done + 1} of ${pages.size}") else s.t("لحظات…", "One moment…"))
        if (asking) SourceSheet(toolName(tool, s), { asking = false }, { asking = false; source.phone(tool) }) { asking = false; source.take(tool, it) }
    }
    if (naming) AskDialog(s.t("اسم الملف", "File name"), name, s.t("حفظ", "Save"), { naming = false }) { name = it }
    remember(first) { Desk.doc(context, first) }?.let { LockCover(it, nav, notes) }
}

/** A page of the file on the glass. */
@Composable
private fun Thumb(peek: Peek?, page: Int, turns: Int, number: Int, on: Boolean, can: Boolean, onClick: () -> Unit) {
    val s = LocalStrings.current
    val pic by produceState<Bitmap?>(null, peek, page) { value = peek?.page(page) }
    Box(Modifier.size(104.dp, 140.dp).clickable(enabled = can, role = Role.Checkbox, onClick = onClick).semantics { selected = on; contentDescription = s.t("صفحة $number", "Page $number") }) {
        Box(Modifier.size(104.dp, 128.dp).clip(RoundedCornerShape(4.dp)).then(if (on && can) Modifier.border(3.dp, Tint.Green, RoundedCornerShape(4.dp)) else Modifier).padding(5.dp), contentAlignment = Alignment.Center) {
            val b = pic
            if (b == null) CircularProgressIndicator(Modifier.size(24.dp), color = Tint.Glow, strokeWidth = 2.5.dp)
            else Image(b.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { rotationZ = turns * 90f; if (turns % 2 == 1) { scaleX = 0.8f; scaleY = 0.8f } }, contentScale = ContentScale.Fit)
        }
        Box(Modifier.align(Alignment.BottomCenter).size(26.dp).clip(CircleShape).background(if (on && can) Tint.Green else Tone.ON_GLASS.colors.face), contentAlignment = Alignment.Center) {
            Text("$number", color = Tint.OnGlass, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** What came out of a tool, and what to do with it. */
@Composable
private fun ToolOut(tool: Tool, files: List<File>, name: String, was: Long, notes: Notes, peek: Peek?, page: Int, nav: Nav, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val once = rememberOnce()
    val photos = tool.mime == Export.JPEG
    val failed = s.t("تعذّر الحفظ. تأكد من وجود مساحة على الهاتف.", "It could not be saved. Check the free space on your phone.")
    val saved = s.t("حُفظ في هاتفك", "Saved on your phone")
    val pic by produceState<Bitmap?>(null, peek, page) { value = peek?.page(page) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(tool.mime)) { to: Uri? -> if (to != null) once { notes.say(if (Export.copy(context, files[0], to)) saved else failed) } }
    fun gallery() = once { notes.say(if (Export.gallery(context.applicationContext, files)) s.t("في المعرض، في ألبوم Naskh", "In your gallery, in the Naskh album") else failed) }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) gallery() else notes.say(s.t("اسمح بالوصول إلى التخزين لحفظ الصور", "Allow storage access to save pictures")) }
    val now = remember(files) { files.sumOf { it.length() } }
    val line = when {
        photos && files.size > 1 -> s.t("${files.size} صور، ", "${files.size} pictures, ") + bytes(now, s)
        tool == Tool.SHRINK && now < was -> s.t("من ${bytes(was, s)} إلى ${bytes(now, s)}", "${bytes(was, s)} to ${bytes(now, s)}")
        else -> files[0].extension.uppercase() + s.t("، ", ", ") + bytes(now, s)
    }
    OutScreen(name, line, s.t("احفظها أو أرسلها الآن", "Save it or send it now"), files, tool.mime, notes, onClose, { m ->
        Box(m.background(Color.White)) { pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) } }
    }) {
        PillButton(if (photos) s.t("حفظ في المعرض", "Save to gallery") else s.t("حفظ في الهاتف", "Save to phone"), Icons.Rounded.SaveAlt, Modifier.fillMaxWidth(), busy = once.busy) {
            if (!photos) save.launch(files[0].name)
            else if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) allow.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else gallery()
        }
        if (tool.mime == Export.PDF && tool != Tool.LOCK) PillButton(s.t("إضافته إلى مستنداتي", "Add to my documents"), Icons.Rounded.Check, Modifier.fillMaxWidth(), dark = false, busy = once.busy) {
            once {
                val id = Store.create(name)
                val ok = runCatching { PdfIn.of(files[0]).use { Store.addPdf(id, it) } }.isSuccess
                if (ok) nav.swap("doc:$id") else { Store.delete(id); notes.say(failed) }
            }
        }
    }
}
