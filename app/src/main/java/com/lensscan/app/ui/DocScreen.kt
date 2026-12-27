package com.lensscan.app.ui

import androidx.compose.material.icons.rounded.PictureAsPdf
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.lensscan.app.core.PaperSize
import com.lensscan.app.core.Pdf
import com.lensscan.app.data.Doc
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.plate
import com.lensscan.app.ui.theme.Tint
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DocScreen(id: String, nav: Nav, notes: Notes, pick: () -> Unit, pickPdf: () -> Unit) {
    val s = LocalStrings.current
    val doc = Store.doc(id)
    if (doc == null) { LaunchedEffect(Unit) { nav.leave("doc:$id") }; return }
    var naming by remember { mutableStateOf(false) }
    var part by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    // The page being dragged, and how far the finger has taken it from its place.
    var held by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    if (export) { ExportScreen(doc, notes, nav) { export = false }; return }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f)) {
            TopRow(doc.name, s.pages(doc.pages.size), { nav.back() }, { naming = true }) {
                if (doc.pages.size > 1) RoundButton(Icons.Rounded.ContentCut, s.t("تقسيم المستند", "Split the document")) { part = true }
                RoundButton(Icons.Rounded.Edit, s.t("تغيير الاسم", "Rename")) { naming = true }
                RoundButton(Icons.Rounded.Delete, s.t("حذف المستند", "Delete document")) {
                    nav.back()
                    notes.say(s.t("حُذف المستند", "Document deleted"), s.t("تراجع", "Undo"), Store.delete(id))
                }
            }
            LazyVerticalGrid(
                GridCells.Fixed(2),
                Modifier.fillMaxSize().pointerInput(id, rtl) {
                    // Offsets of grid items run from the right in Arabic; the finger's from the left.
                    fun left(x: Int, w: Int) = if (rtl) size.width - x - w else x
                    fun at(p: Offset) = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.key is String && p.x.toInt() - left(it.offset.x, it.size.width) in 0..it.size.width && p.y.toInt() - it.offset.y in 0..it.size.height
                    }
                    detectDragGesturesAfterLongPress(
                        onDragStart = { held = at(it)?.key as? String; shift = Offset.Zero },
                        onDragEnd = { held = null },
                        onDragCancel = { held = null },
                    ) { change, by ->
                        val key = held ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        shift += by
                        val me = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@detectDragGesturesAfterLongPress
                        val over = at(change.position)
                        if (over != null && over.key != key) {
                            val a = Offset(left(me.offset.x, me.size.width).toFloat(), me.offset.y.toFloat())
                            val b = Offset(left(over.offset.x, over.size.width).toFloat(), over.offset.y.toFloat())
                            shift += a - b
                            Store.change(id) { d ->
                                val l = d.pages.toMutableList()
                                val from = l.indexOfFirst { it.id == key }
                                val to = l.indexOfFirst { it.id == over.key }
                                if (from >= 0 && to >= 0) l.add(to, l.removeAt(from))
                                d.copy(pages = l)
                            }
                        }
                        val edge = change.position.y
                        if (edge < 70.dp.toPx()) scope.launch { grid.scrollBy(-14.dp.toPx()) }
                        if (edge > size.height - 70.dp.toPx()) scope.launch { grid.scrollBy(14.dp.toPx()) }
                    }
                },
                grid, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (doc.card && doc.pages.isNotEmpty()) item(span = { GridItemSpan(2) }) { CardSheet(doc) }
                itemsIndexed(doc.pages, key = { _, p -> p.id }) { i, p ->
                    val mine = held == p.id
                    Box(
                        Modifier.then(if (mine) Modifier.zIndex(1f).graphicsLayer { translationX = shift.x; translationY = shift.y; scaleX = 1.04f; scaleY = 1.04f } else Modifier.animateItem())
                            .fillMaxWidth().aspectRatio(0.72f).shadow(if (mine) 14.dp else 2.dp, RoundedCornerShape(3.dp)).clickable { nav.open("page:$id:${p.id}") },
                    ) {
                        PagePicture(p, Modifier.fillMaxSize())
                        Box(Modifier.align(Alignment.BottomStart).padding(8.dp).plate(Tone.GLASS, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                            Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (Store.busy > 0) item(span = { GridItemSpan(2) }) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.padding(2.dp), color = Tint.GreenText, strokeWidth = 2.5.dp)
                        Hint(s.t("تُضاف الصفحات…", "Adding pages…"))
                    }
                } else if (doc.pages.isEmpty()) item(span = { GridItemSpan(2) }) { Hint(s.t("أضف صفحة بالكاميرا أو من الصور", "Add a page with the camera or from your photos"), Modifier.padding(40.dp)) }
                if (doc.pages.size > 1) item(span = { GridItemSpan(2) }) { Hint(s.t("اضغط مطولًا على صفحة واسحبها لتغيير ترتيبها", "Long-press a page and drag it to change its place"), Modifier.fillMaxWidth().padding(6.dp)) }
            }
        }
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NamedKey(Icons.Rounded.AddAPhoto, s.t("إضافة بالكاميرا", "Add by camera"), Modifier.weight(1f)) { nav.open("camera:$id:${if (doc.card) "CARD" else "DOC"}") }
                NamedKey(Icons.Rounded.PhotoLibrary, s.t("من الصور", "From photos"), Modifier.weight(1f), onClick = pick)
                NamedKey(Icons.Rounded.UploadFile, s.t("من PDF", "From a PDF"), Modifier.weight(1f), onClick = pickPdf)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(s.t("مشاركة وحفظ", "Share and save"), Icons.Rounded.Share, Modifier.weight(1.2f)) { if (doc.pages.isNotEmpty()) export = true }
                PillButton(s.t("أدوات PDF", "PDF tools"), Icons.Rounded.PictureAsPdf, Modifier.weight(1f), dark = false) { if (doc.pages.isNotEmpty()) nav.open("tools:$id") }
            }
        }
    }
    if (naming) NameDialog(doc) { naming = false }
    if (part) PartSheet(doc, notes, { nav.leave("doc:$id") }) { part = false }
}

/** How a card's two sides will lie on the A4 sheet. */
@Composable
private fun CardSheet(doc: Doc) {
    val s = LocalStrings.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth(0.62f).aspectRatio(210f / 297f).shadow(8.dp, RoundedCornerShape(3.dp)).background(Color.White)) {
            val files = doc.pages.take(2).mapNotNull { Store.out(it) }
            // The very places the PDF will use.
            val laid by produceState<Pair<List<File>, Pdf.Sheet?>>(emptyList<File>() to null, files) {
                value = withContext(Dispatchers.IO) {
                    files to Pdf.lay(files.map { f ->
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.path, o)
                        Pdf.Pic(o.outWidth.coerceAtLeast(1), o.outHeight.coerceAtLeast(1)) { ByteArray(0) }
                    }, PaperSize.A4, true).firstOrNull()
                }
            }
            val (shown, sheet) = laid
            sheet?.items?.forEachIndexed { i, p ->
                val k = maxWidth / sheet.w
                AsyncImage(shown[i], null, Modifier.absoluteOffset(k * p.x, k * p.y).size(k * p.w, k * p.h).align(AbsoluteAlignment.TopLeft), contentScale = ContentScale.FillBounds)
            }
            if (files.size < 2) Text(s.t("الوجه الخلفي", "Back"), color = Color(0xFF5F6B69), style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = maxHeight * 0.23f))
        }
        Hint(if (doc.pages.size < 2) s.t("أضف الوجه الخلفي لتكتمل الورقة", "Add the back to complete the sheet") else s.t("هكذا ستخرج الورقة في ملف PDF", "This is how the sheet will look in the PDF"))
    }
}
