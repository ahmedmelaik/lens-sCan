package com.lensscan.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.Warp
import com.lensscan.app.data.Page
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.ThinSlider
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.Bam
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The order they are offered in: the ones for documents first. */
val shownLooks = listOf(Look.SCAN, Look.INK, Look.BW, Look.GRAY, Look.SOFT, Look.PHOTO)

fun lookName(l: Look, s: Strings) = when (l) {
    Look.SCAN -> s.t("سكانر", "Scanner")
    Look.SOFT -> s.t("هادئ", "Soft")
    Look.GRAY -> s.t("رمادي", "Gray")
    Look.BW -> s.t("أبيض وأسود", "Black & white")
    Look.INK -> s.t("ختم وتوقيع", "Stamp & ink")
    Look.PHOTO -> s.t("الأصل", "Original")
}

@Composable
fun PageScreen(docId: String, first: String, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val doc = Store.doc(docId)
    if (doc == null || doc.pages.isEmpty()) { LaunchedEffect(Unit) { nav.leave("page:$docId") }; return }
    val pager = rememberPagerState(doc.pages.indexOfFirst { it.id == first }.coerceAtLeast(0)) { Store.doc(docId)?.pages?.size ?: 0 }
    val page = doc.pages[pager.currentPage.coerceIn(doc.pages.indices)]
    var export by remember { mutableStateOf(false) }
    var tune by remember { mutableStateOf(false) }
    // Slider places while a finger is on them; the page itself is made again when it lifts.
    var light by remember(page.id, page.light) { mutableFloatStateOf(page.light.toFloat()) }
    var contrast by remember(page.id, page.contrast) { mutableFloatStateOf(page.contrast.toFloat()) }
    var zoomed by remember { mutableStateOf(false) }
    val once = rememberOnce()
    LaunchedEffect(pager.currentPage) { zoomed = false }
    val small by smallLooks(page)

    if (export) ExportSheet(doc, notes, page.id) { export = false }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopRow(s.t("صفحة ${pager.currentPage + 1} من ${doc.pages.size}", "Page ${pager.currentPage + 1} of ${doc.pages.size}"), doc.name, { nav.back() }) {
            RoundButton(Icons.Rounded.Share, s.t("مشاركة وحفظ", "Share and save")) { export = true }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { doc.pages.getOrNull(it)?.id ?: it }, userScrollEnabled = !zoomed) { i ->
            val p = doc.pages.getOrNull(i) ?: return@HorizontalPager
            val mine = p.id == page.id
            Sheet(p, if (mine) light else p.light.toFloat(), if (mine) contrast else p.contrast.toFloat(), zoomed && mine, small.takeIf { mine }.orEmpty()) { zoomed = it }
        }
        AnimatedVisibility(tune) {
            Column(Modifier.padding(horizontal = 26.dp)) {
                val done = { Store.edit(docId, page.id) { it.copy(light = light.roundToInt(), contrast = contrast.roundToInt()) } }
                Slide(s.t("الإضاءة", "Light"), light, { light = it }, done)
                Slide(s.t("التباين", "Contrast"), contrast, { contrast = it }, done)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
                    if (page.look != Look.PHOTO) Chip(s.t("إزالة الأصابع", "Remove fingers"), page.hands) { Store.edit(docId, page.id) { it.copy(hands = !it.hands) } }
                    Chip(s.t("فرد انحناء الكتاب", "Flatten book curve"), page.bend) {
                        if (page.marks.isNotEmpty() || page.traces.isNotEmpty()) notes.say(s.t("أزل الكتابة والتوقيع من الصفحة أولًا", "First remove the writing and signatures from the page"))
                        else Store.edit(docId, page.id) { it.copy(bend = !it.bend) }
                    }
                }
            }
        }
        LookStrip(page, small) { l -> Store.edit(docId, page.id) { it.copy(look = l) } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
            Tool(Icons.Rounded.Crop, s.t("قص", "Crop")) { nav.via("page:$docId:${page.id}", "crop:$docId:${page.id}") }
            Tool(Icons.Rounded.RotateRight, s.t("تدوير", "Rotate")) { Store.edit(docId, page.id) { it.turned() } }
            Tool(Icons.Rounded.TextFields, s.t("النص", "Text")) { nav.via("page:$docId:${page.id}", "text:$docId:${page.id}") }
            Tool(Icons.Rounded.Draw, s.t("توقيع", "Sign")) { nav.via("page:$docId:${page.id}", "sign:$docId:${page.id}") }
            Tool(Icons.Rounded.BorderColor, s.t("كتابة", "Write")) { nav.via("page:$docId:${page.id}", "draw:$docId:${page.id}") }
            Tool(Icons.Rounded.Tune, s.t("ضبط", "Adjust"), tune) { tune = !tune }
            if (!doc.card) Tool(Icons.Rounded.VerticalSplit, s.t("تقسيم", "Split")) {
                // What was drawn belongs to one sheet, and halving that could uncover something hidden.
                if (page.marks.isNotEmpty() || page.traces.isNotEmpty()) notes.say(s.t("أزل الكتابة والتوقيع من الصفحة أولًا", "First remove the writing and signatures from the page"))
                else once {
                    val undo = Store.split(docId, page.id)
                    if (undo == null) notes.say(s.t("تعذّر تقسيم الصفحة", "The page could not be split")) else notes.say(s.t("صارت الصفحة صفحتين", "Now two pages"), s.t("تراجع", "Undo"), undo)
                }
            }
            if (doc.pages.size > 1) Tool(Icons.Rounded.DoneAll, s.t("للكل", "For all")) {
                Store.editAll(docId) { it.copy(look = page.look, light = page.light, contrast = page.contrast, hands = page.hands) }
                notes.say(s.t("طُبّق الفلتر على كل الصفحات", "The filter is now on every page"))
            }
            Tool(Icons.Rounded.Delete, s.t("حذف", "Delete")) {
                val undo = Store.deletePage(docId, page.id)
                notes.say(s.t("حُذفت الصفحة", "Page deleted"), s.t("تراجع", "Undo"), undo)
            }
        }
    }
}

@Composable
private fun Sheet(p: Page, light: Float, contrast: Float, zoomed: Boolean, small: Map<Look, Bitmap>, onZoom: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(zoomed) { if (!zoomed) { scale = 1f; move = Offset.Zero } }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(p.id) { detectTapGestures(onDoubleTap = { if (scale > 1f) onZoom(false) else { scale = 2.5f; move = (Offset(size.width / 2f, size.height / 2f) - it) * 1.5f; onZoom(true) } }) }
            .then(
                if (!zoomed) Modifier else Modifier.pointerInput(p.id) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        val x = size.width * (scale - 1) / 2
                        val y = size.height * (scale - 1) / 2
                        move = Offset((move.x + pan.x).coerceIn(-x, x), (move.y + pan.y).coerceIn(-y, y))
                        if (scale <= 1.01f) onZoom(false)
                    }
                },
            ).padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val f = Store.out(p)
        // The picture already holds the saved light and contrast, so only the difference is shown on top.
        val (k0, a0) = Looks.line(p.light, p.contrast)
        val (k1, a1) = Looks.line(light.roundToInt(), contrast.roundToInt())
        val k = k1 / k0
        val add = a1 - a0 * k
        val filter = if (k == 1f && add == 0f) null else ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, add, 0f, k, 0f, 0f, add, 0f, 0f, k, 0f, add, 0f, 0f, 0f, 1f, 0f)))
        // The last finished picture stays on screen until the new one is read, so nothing blinks. A turn shows on it at once.
        var shown by remember(p.id) { mutableStateOf<Shown?>(null) }
        val turn = shown?.turns?.let { (p.turns - it + 4) % 4 } ?: 0
        if (f != null) AsyncImage(
            coil.request.ImageRequest.Builder(LocalContext.current).data(f).memoryCacheKey(p.id + f.name).build(), null,
            Modifier.fillMaxSize().graphicsLayer {
                val k = scale * if (turn % 2 == 1) shown!!.sideways(size) else 1f
                scaleX = k; scaleY = k; translationX = move.x; translationY = move.y; rotationZ = turn * 90f
            },
            placeholder = shown?.pic, onSuccess = { shown = Shown(p.madeTurns, it.painter) },
            contentScale = ContentScale.Fit, colorFilter = filter,
        )
        // Another filter shows at once too, roughly. Not over writing or hidden parts, which the small picture lacks.
        val soon = small[p.look]?.takeIf { !p.ready && p.madeLook != p.look && turn == 0 && p.marks.isEmpty() && p.traces.isEmpty() }
        if (soon != null) Image(soon.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = move.x; translationY = move.y }, contentScale = ContentScale.Fit)
        if (!p.ready && !Store.broken(p)) Box(Modifier.size(52.dp).soft(Tone.FLOAT, RoundedCornerShape(50)), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), color = Bam.Coral, strokeWidth = 2.5.dp) }
    }
}

/** The picture on screen and how it lies. */
private class Shown(val turns: Int?, val pic: Painter) {
    /** How much smaller or larger it gets when it lies on its side in [box]. */
    fun sideways(box: Size): Float {
        val p = pic.intrinsicSize
        if (p == Size.Unspecified || p.width <= 0 || p.height <= 0) return 1f
        return min(box.width / p.height, box.height / p.width) / min(box.width / p.width, box.height / p.height)
    }
}

/** This very page in each look, small. */
@Composable
private fun smallLooks(page: Page): State<Map<Look, Bitmap>> = key(page.id) {
    produceState(emptyMap(), page.quad, page.turns, page.hands) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val f = Photos.frame(Photos.read(Store.photo(page.id), 900)!!)
                val flat = Warp.rotate(Warp.flatten(f, page.quad, 360), page.turns)
                Look.entries.associateWith { Photos.bitmap(Looks.apply(flat, it, hands = page.hands)) }
            }.getOrDefault(emptyMap())
        }
    }
}

@Composable
private fun LookStrip(page: Page, small: Map<Look, Bitmap>, onPick: (Look) -> Unit) {
    val s = LocalStrings.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(shownLooks, key = { it.name }) { l ->
            val on = page.look == l
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.width(76.dp).clip(shape).clickable(role = Role.Button) { onPick(l) }.semantics { selected = on }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.9f).clip(shape).background(Color.White).border(if (on) 3.dp else 1.dp, if (on) Bam.Coral else Bam.Stroke, shape)) {
                    small[l]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(if (on) 3.dp else 1.dp).clip(RoundedCornerShape(13.dp)), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                }
                Text(lookName(l, s), color = if (on) Tone.SELECTED.colors.fg.takeIf { it != Color.White } ?: Bam.Ink else Bam.Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 5.dp, bottom = 3.dp))
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    // The label is part of the button too.
    Column(Modifier.width(66.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick).semantics { selected = on }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RoundButton(icon, null, Modifier.clearAndSetSemantics { }, tone = if (on) Tone.SELECTED else Tone.LIGHT, size = 48.dp, onClick = onClick)
        Text(label, color = Bam.Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun Slide(label: String, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(66.dp), style = MaterialTheme.typography.labelLarge)
        ThinSlider((value + 50) / 100, { v -> onChange((v * 100 - 50).let { if (it in -3f..3f) 0f else it }) }, onDone, Modifier.weight(1f))
        Text("${value.roundToInt()}", Modifier.width(36.dp), color = Bam.Muted, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
