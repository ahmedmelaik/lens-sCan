package com.lensscan.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.lensscan.app.core.Reading
import com.lensscan.app.core.Trace
import com.lensscan.app.core.Word
import com.lensscan.app.data.Mark
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.data.Typed
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.KeyShape
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.plate
import com.lensscan.app.ui.theme.Tint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the dialog is open for: new text, the text of the mark at [at], or the printed words [old]. */
private class Ask(val text: String, val style: Typed.Style, val at: Int = -1, val old: List<Word> = emptyList())

private val inks = listOf(Color(0xFF15171A), Color(0xFF1B3FA0), Color(0xFFB3261E), Color(0xFF0B6B3A), Color.White)

/** Types on a page, changes what is printed there, and lays pictures on it. */
@Composable
fun EditScreen(docId: String, pageId: String, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val page = Store.page(docId, pageId)
    if (page == null) { LaunchedEffect(Unit) { nav.leave("edit:$docId") }; return }
    val card = Store.doc(docId)?.card == true
    val scope = rememberCoroutineScope()
    val once = rememberOnce()
    var marks by remember { mutableStateOf(page.marks) }
    var traces by remember { mutableStateOf(page.traces) }
    // As it was before each step.
    var steps by remember { mutableStateOf(emptyList<Pair<List<Mark>, List<Trace>>>()) }
    var held by remember { mutableIntStateOf(-1) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val pics = remember { mutableStateMapOf<String, Bitmap>() }
    val styles = remember { mutableMapOf<String, Typed.Style>() }
    val bare by produceState<Bitmap?>(null, pageId) { value = withContext(Dispatchers.Default) { runCatching { Store.render(page, card, 1500) }.getOrNull() } }
    val clean by produceState<Bitmap?>(null, bare, traces) {
        val b = bare ?: return@produceState
        value = withContext(Dispatchers.Default) { Photos.finish(b.copy(Bitmap.Config.ARGB_8888, false), page.copy(marks = emptyList(), traces = traces)) }
    }
    LaunchedEffect(marks.map { it.file }) {
        for (m in marks) if (m.file !in pics) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(Store.mark(m).path) }?.let { pics[m.file] = it }
    }
    LaunchedEffect(page.place) { Texts.ask(page) }
    // Without what is typed here: that is a mark and is changed as one.
    val read = Texts.of(page.copy(marks = emptyList(), traces = traces))

    fun step() { steps = steps + (marks to traces) }

    fun tapped(x: Float, y: Float) {
        val pic = clean ?: return
        if (read == null) return notes.say(s.t("يُقرأ نص الصفحة، حاول بعد لحظات", "Reading the page; try again in a moment"))
        scope.launch {
            val run = withContext(Dispatchers.IO) { Reading.run(read.words, x, y, pic.width / pic.height.toFloat()) }
            if (run.isEmpty()) notes.say(s.t("لا كلام مقروءًا هنا. استخدم «إضافة كلام».", "No readable text here. Use “Add text”.")) else ask = Ask(Reading.text(run).replace('\n', ' '), Typed.Style(), old = run)
        }
    }

    fun answered(a: Ask, text: String, style: Typed.Style) = once {
        val pic = clean ?: return@once
        val done = runCatching {
            if (a.old.isNotEmpty()) {
                val swap = Typed.swap(pic, a.old, text)
                step()
                traces = traces + swap.patch
                if (swap.mark != null) { styles[swap.mark.file] = swap.style; marks = marks + swap.mark; held = marks.lastIndex }
            } else if (a.at >= 0) {
                val was = marks[a.at]
                val new = Typed.put(text, style, was.x, was.y)
                // The side where reading starts stays in its place.
                val shift = (new.size - was.size) / 2 * Store.PAGE / (pic.width * Store.PAGE / maxOf(pic.width, pic.height).toFloat()) * if (Reading.isArabic(text)) -1 else 1
                styles[new.file] = style
                step()
                marks = marks.toMutableList().also { it[a.at] = new.copy(x = if (was.angle == 0f) (was.x + shift).coerceIn(0f, 1f) else was.x, angle = was.angle) }
            } else {
                val new = Typed.put(text, style, 0.5f, 0.4f)
                styles[new.file] = style
                step()
                marks = marks + new
                held = marks.lastIndex
            }
        }
        if (done.isFailure) notes.say(s.t("تعذّرت إضافة الكلام", "The text could not be added"))
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) once {
            val new = withContext(Dispatchers.IO) {
                runCatching {
                    val b = Photos.read(context, PhotoSource.Link(uri), 1200)!!
                    val m = Mark(Store.newMark(), 0.5f, 0.5f, 0.35f)
                    Store.mark(m).outputStream().use { check(b.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    m
                }.getOrNull()
            }
            if (new == null) notes.say(s.t("تعذّرت قراءة الصورة", "The picture could not be read")) else { step(); marks = marks + new; held = marks.lastIndex }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopRow(s.t("تعديل الكلام", "Edit text"), s.t("اضغط على كلام مطبوع لتغييره", "Tap printed text to change it"), { nav.back() }) {
            RoundButton(Icons.AutoMirrored.Rounded.Undo, s.t("تراجع", "Undo"), enabled = steps.isNotEmpty()) {
                steps.lastOrNull()?.let { (m, t) -> marks = m; traces = t; steps = steps.dropLast(1); held = -1 }
            }
            RoundButton(Icons.Rounded.Delete, s.t("إزالة من الصفحة", "Remove from the page"), enabled = held in marks.indices) {
                if (held in marks.indices) { step(); marks = marks.filterIndexed { i, _ -> i != held }; held = -1 }
            }
        }
        Glass(Modifier.weight(1f).fillMaxWidth()) {
            val b = clean
            if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Tint.Glow)
            else PageBoard(b, marks, pics, held, { held = it }, ::tapped) { i, m -> marks = marks.toMutableList().also { it[i] = m } }
            if (once.busy) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Tint.Green)
        }
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NamedKey(Icons.Rounded.TextFields, s.t("إضافة كلام", "Add text"), Modifier.weight(1f)) { ask = Ask("", Typed.Style()) }
                NamedKey(Icons.Rounded.AddPhotoAlternate, s.t("إضافة صورة", "Add picture"), Modifier.weight(1f)) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                val now = marks.getOrNull(held)?.takeIf { it.text.isNotEmpty() }
                NamedKey(Icons.Rounded.Edit, s.t("تغيير المحدد", "Change it"), Modifier.weight(1f)) {
                    val pic = now?.let { pics[it.file] }
                    if (now == null || pic == null) notes.say(s.t("حدّد كلامًا أضفته أولًا", "First choose text you added")) else ask = Ask(now.text, styles[now.file] ?: Typed.style(now, pic), held)
                }
            }
            if (read == null) Hint(s.t("يُقرأ نص الصفحة…", "Reading the page…"), Modifier.fillMaxWidth())
            PillButton(s.t("تم", "Done"), Icons.Rounded.Check, Modifier.fillMaxWidth(), busy = once.busy) {
                if (marks != page.marks || traces != page.traces) Store.edit(docId, pageId) { it.copy(marks = marks, traces = traces) }
                nav.back()
            }
        }
    }
    ask?.let { a -> TextDialog(a, { ask = null }) { t, st -> ask = null; answered(a, t, st) } }
}

/** Asks for the text and, unless it takes the place of print, how it looks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextDialog(a: Ask, onClose: () -> Unit, onDone: (String, Typed.Style) -> Unit) {
    val s = LocalStrings.current
    var text by rememberSaveable { mutableStateOf(a.text) }
    var color by rememberSaveable { mutableIntStateOf(a.style.color) }
    var bold by rememberSaveable { mutableStateOf(a.style.bold) }
    val print = a.old.isNotEmpty()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onClose) {
        Column(Modifier.plate(Tone.SHEET, RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(16.dp)) {
            Text(if (print) s.t("تغيير الكلام", "Change the text") else s.t("كلام على الصفحة", "Text on the page"), color = Tint.Ink, style = MaterialTheme.typography.titleLarge)
            BasicTextField(
                text, { text = it.take(600) },
                Modifier.fillMaxWidth().clip(KeyShape).background(Tint.Dent.copy(alpha = 0.55f)).heightIn(min = 90.dp, max = 220.dp).padding(16.dp).focusRequester(focus).semantics { contentDescription = s.t("الكلام", "Text") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Tint.Ink, textDirection = TextDirection.Content), cursorBrush = SolidColor(Tint.GreenText),
            )
            if (print) Hint(s.t("يأخذ حجم الكلام القديم ولونه، وقد يختلف شكل الخط. اترك المساحة فارغة لمسح الكلام.", "It takes the old size and colour; the typeface may differ. Leave it empty to erase the text."))
            else FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                inks.forEachIndexed { i, c ->
                    val on = color == c.toArgb()
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).border(if (on) 3.dp else 1.dp, if (on) Tint.Green else Tint.Line, CircleShape).padding(5.dp).clip(CircleShape).background(c)
                            .clickable(role = Role.RadioButton) { color = c.toArgb() }.semantics { selected = on; contentDescription = s.t("لون ${i + 1}", "Color ${i + 1}") },
                    )
                }
                Chip(s.t("عريض", "Bold"), bold) { bold = !bold }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(s.t("وضع", "Place"), null, Modifier.weight(1f)) { if (print || text.isNotBlank()) onDone(if (print) text.trim().replace(Regex("\\s*\n\\s*"), " ") else text.trim(), a.style.copy(color = color, bold = bold)) else onClose() }
                PillButton(s.t("إلغاء", "Cancel"), null, Modifier.weight(1f), dark = false, onClick = onClose)
            }
        }
    }
}
