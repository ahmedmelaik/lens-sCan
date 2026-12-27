package com.lensscan.app.ui

import com.lensscan.app.data.PdfEdit
import com.lensscan.app.data.Tool
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lensscan.app.data.Folders
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.PdfIn
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.ui.theme.Tint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the user is. Addresses are plain text ("doc:id", "page:id:page"), so Android can keep them when it closes the app. */
class Nav(start: List<String>) {
    var stack by mutableStateOf(start)
        private set

    fun open(to: String) { if (stack.last() != to) stack = stack + to }

    fun swap(to: String) { stack = stack.dropLast(1) + to }

    /** Leaves [from], unless the user is already somewhere else. */
    fun leave(from: String) { if (stack.last().startsWith(from)) back() }

    /** Opens [to] so that going back lands on [here]. */
    fun via(here: String, to: String) { stack = stack.dropLast(1) + here + to }

    /** Leaves the camera for the document it filled. */
    fun finish(doc: String) { if (stack.getOrNull(stack.size - 2) == "doc:$doc") back() else swap("doc:$doc") }

    fun back() { if (stack.size > 1) stack = stack.dropLast(1) }

    companion object {
        val Saver = listSaver<Nav, String>({ it.stack }, { Nav(it) })
    }
}

/** The short message on the display. */
class Notes {
    class Note(val text: String, val action: String?, val run: () -> Unit)

    var note by mutableStateOf<Note?>(null)

    fun say(text: String, action: String? = null, run: () -> Unit = {}) { note = Note(text, action, run) }
}

fun newName(s: Strings, card: Boolean = false): String {
    val day = SimpleDateFormat(if (s.isAr) "d MMMM، HH:mm" else "d MMMM, HH:mm", Locale.forLanguageTag(if (s.isAr) "ar-EG-u-nu-latn" else "en")).format(Date())
    return (if (card) s.t("بطاقة ", "Card ") else s.t("مستند ", "Document ")) + day
}

@Composable
fun Root(incoming: MutableState<List<Uri>>) {
    val s = remember(Settings.lang) { Strings(Settings.lang) }
    val nav = rememberSaveable(saver = Nav.Saver) { Nav(listOf("home")) }
    val notes = remember { Notes() }
    val kept = rememberSaveableStateHolder()
    val context = LocalContext.current

    /** Adds pictures to a document, or to a new one when [doc] is null. */
    fun bring(uris: List<Uri>, doc: String?) {
        if (uris.isEmpty()) return
        Jobs.launch {
            val id = doc ?: Store.create(newName(s), own = true)
            val fresh = "doc:$id"
            if (nav.stack.last() != fresh) nav.open(fresh)
            var bad = 0
            var last: String? = null
            for (u in uris) Store.add(context.applicationContext, id, PhotoSource.Link(u))?.let { last = it } ?: bad++
            if (bad > 0) notes.say(s.t("تعذّرت قراءة بعض الصور ($bad)", "Some pictures could not be read ($bad)"))
            if (doc == null && Store.doc(id)?.pages.isNullOrEmpty()) { Store.delete(id); if (nav.stack.last() == fresh) nav.back() } else if (uris.size == 1 && last != null && nav.stack.last() == fresh) nav.open("page:$id:$last")
        }
    }
    // A file waiting for its password, with the document it is meant for.
    var locked by remember { mutableStateOf<Pair<Uri, String?>?>(null) }

    /** Adds the pages of a PDF file to a document, or to a new one when [doc] is null. */
    fun bringPdf(uri: Uri, doc: String?, password: String? = null) {
        Jobs.launch {
            val app = context.applicationContext
            val pdf = try { PdfIn.open(app, uri, password) } catch (_: PdfEdit.Mixed) { notes.say(mixed(s)); locked = uri to doc; return@launch } catch (e: PdfIn.Locked) {
                if (password != null) notes.say(s.t("كلمة السر غير صحيحة", "Wrong password"))
                locked = uri to doc
                return@launch
            } catch (e: Exception) { notes.say(s.t("تعذّر فتح الملف", "The file could not be opened")); return@launch }
            val id = doc ?: Store.create(PdfIn.name(app, uri) ?: newName(s))
            nav.open("doc:$id")
            val ok = runCatching { pdf.use { Store.addPdf(id, it) } }
            if (ok.isFailure) notes.say(s.t("تعذّرت قراءة بعض الصفحات", "Some pages could not be read"))
            else if (ok.getOrThrow() > PdfIn.MOST) notes.say(s.t("أُضيفت أول ${PdfIn.MOST} صفحة فقط", "Only the first ${PdfIn.MOST} pages were added"))
        }
    }
    LaunchedEffect(incoming.value) {
        val list = incoming.value
        if (list.isNotEmpty()) {
            incoming.value = emptyList()
            val (files, pictures) = list.partition { PdfIn.isPdf(context, it) }
            bring(pictures, null)
            files.forEach { bringPdf(it, null) }
        }
    }

    LaunchedEffect(Store.failed) {
        if (Store.failed.isNotEmpty()) notes.say(s.t("تعذّر تجهيز بعض الصفحات. أغلق التطبيقات الأخرى وحاول مرة أخرى.", "Some pages could not be made. Close other apps and try again."), s.t("إعادة", "Retry")) { Store.again() }
    }

    CompositionLocalProvider(
        LocalStrings provides s,
        LocalLayoutDirection provides if (s.isAr) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalContentColor provides Tint.Ink,
    ) {
        Box(Modifier.fillMaxSize().background(Tint.Ground)) {
            BackHandler(nav.stack.size > 1) { nav.back() }
            AnimatedContent(nav.stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { at ->
                val p = at.split(':')
                when (p[0]) {
                    "camera" -> CameraScreen(p[1].ifEmpty { null }, Shot.valueOf(p[2]), nav, notes)
                    "doc" -> DocScreen(p[1], nav, notes, picker { bring(it, p[1]) }, pdfPicker { bringPdf(it, p[1]) })
                    "page" -> PageScreen(p[1], p[2], nav, notes)
                    "crop" -> CropScreen(p[1], p[2], nav)
                    "text" -> TextScreen(p[1], p[2], nav, notes)
                    "sign" -> SignScreen(p[1], p[2], nav, notes)
                    "edit" -> EditScreen(p[1], p[2], nav, notes)
                    "tools" -> ToolsScreen(p.getOrNull(1), nav, notes, pdfPicker { bringPdf(it, null) })
                    "tool" -> ToolScreen(Tool.valueOf(p[1]), p[2], nav, notes)
                    "draw" -> DrawScreen(p[1], p[2], nav)
                    "marks" -> MarksScreen(nav, notes)
                    "settings" -> SettingsScreen(nav, notes)
                    // The list keeps its place while a document is open.
                    else -> kept.SaveableStateProvider("home") { HomeScreen(nav, notes, picker { bring(it, null) }) }
                }
            }
            // Addresses of a document's screens carry its id second.
            val doc = nav.stack.last().split(':').getOrNull(1).orEmpty()
            Private(Folders.open.isNotEmpty() || Store.doc(doc)?.let { Folders.isLocked(it) } == true)
            if (doc.isNotEmpty()) LockCover(doc, nav, notes)
            locked?.let { (uri, doc) -> AskDialog(s.t("كلمة سر الملف", "The file's password"), "", s.t("فتح", "Open"), { locked = null }) { bringPdf(uri, doc, it) } }
            NoteBar(notes, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** Opens Android's photo picker, which needs no permission. */
@Composable
private fun picker(got: (List<Uri>) -> Unit): () -> Unit {
    val l = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { got(it) }
    return { l.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Opens Android's file picker for one PDF file. */
@Composable
private fun pdfPicker(got: (Uri) -> Unit): () -> Unit {
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) got(it) }
    return { l.launch(arrayOf("application/pdf")) }
}

@Composable
private fun NoteBar(notes: Notes, modifier: Modifier) {
    val now = notes.note
    var shown by remember { mutableStateOf(now) }
    LaunchedEffect(now) {
        if (now != null) { shown = now; delay(if (now.action != null) 6000 else 3500); notes.note = null }
    }
    AnimatedVisibility(now != null, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        val n = shown ?: return@AnimatedVisibility
        Row(
            Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 66.dp).shadow(6.dp, RoundedCornerShape(10.dp)).background(Tint.Lcd).border(1.dp, Tint.OnLcd.copy(alpha = 0.35f), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(n.text, color = Tint.OnLcd, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, false).padding(vertical = 14.dp))
            if (n.action != null) Text(
                n.action, color = Tint.Lcd, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(8.dp)).background(Tint.OnLcd).clickable { n.run(); notes.note = null }.padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

/** Runs [block] once and ignores more taps until it ends. */
class Once(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    operator fun invoke(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }
}

@Composable
fun rememberOnce(): Once { val scope = rememberCoroutineScope(); return remember { Once(scope) } }
