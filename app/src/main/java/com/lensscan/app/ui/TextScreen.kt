package com.lensscan.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.lensscan.app.data.Export
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.Bam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The words read from a page, or from the whole document, to select, copy or share. */
@Composable
fun TextScreen(docId: String, pageId: String, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val doc = Store.doc(docId)
    val page = Store.page(docId, pageId)
    if (doc == null || page == null) { LaunchedEffect(Unit) { nav.leave("text:$docId") }; return }
    val once = rememberOnce()
    var whole by rememberSaveable { mutableStateOf(false) }
    val pages = if (whole) doc.pages else listOf(page)
    LaunchedEffect(pages.map { it.id + it.place }) { pages.asReversed().forEach { Texts.ask(it) } }
    val read = pages.map { Texts.of(it) }
    // Null until it has been put together in the background.
    val parts by produceState<List<String>?>(null, read) { value = withContext(Dispatchers.Default) { read.mapNotNull { it?.text?.ifEmpty { null } } } }
    val text = remember(parts) { parts.orEmpty().joinToString("\n\n") }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopRow(s.t("النص", "Text"), doc.name, { nav.back() })
        if (doc.pages.size > 1) Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
            Chip(s.t("هذه الصفحة", "This page"), !whole) { whole = false }
            Chip(s.t("كل الصفحات", "All pages"), whole) { whole = true }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).soft(Tone.CARD, RoundedCornerShape(24.dp))) {
            // A long document's text is laid out a few pages at a time, as it comes into view.
            val some = remember(parts) { parts.orEmpty().chunked(5).map { it.joinToString("\n\n") } }
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Each line takes the direction of its own language.
                    items(some) { Text(it, color = Bam.Ink, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), modifier = Modifier.fillMaxWidth()) }
                    if (null in read || parts == null) item { DisableSelection { Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Bam.Coral, strokeWidth = 2.5.dp)
                        Hint(s.t("يُقرأ النص…", "Reading the text…"))
                    } } } else if (text.isEmpty()) item { DisableSelection { Hint(s.t("لم يظهر نص مطبوع واضح في الصفحة. خط اليد لا يُقرأ.", "No clear printed text was found. Handwriting is not read."), Modifier.fillMaxWidth().padding(24.dp)) } }
                }
            }
        }
        if (text.isNotEmpty()) {
            Hint(s.t("راجع الأرقام والأسماء قبل استخدامها، فقد تقع أخطاء في القراءة", "Check numbers and names before using them; reading can go wrong"), Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
                PillButton(s.t("نسخ الكل", "Copy all"), Icons.Rounded.ContentCopy, Modifier.weight(1f)) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(doc.name, text))
                    // Newer phones show a message of their own.
                    if (Build.VERSION.SDK_INT < 33) notes.say(s.t("نُسخ النص", "Text copied"))
                }
                PillButton(s.t("مشاركة", "Share"), Icons.Rounded.Share, Modifier.weight(1f), dark = false) { Export.shareText(context, text, doc.name) }
            }
            PillButton(s.t("ملف Word", "Word file"), Icons.Rounded.Description, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 14.dp), dark = false, busy = once.busy || null in read) {
                once {
                    val f = Export.word(context, pages, doc.name)
                    if (f != null) Export.share(context, listOf(f), Export.WORD, doc.name) else notes.say(s.t("تعذّر إنشاء الملف", "The file could not be made"))
                }
            }
        }
    }
}
