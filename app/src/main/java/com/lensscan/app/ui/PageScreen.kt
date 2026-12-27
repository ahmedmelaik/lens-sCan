package com.lensscan.app.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.EditNote
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lensscan.app.core.Look
import com.lensscan.app.core.Looks
import com.lensscan.app.core.Warp
import com.lensscan.app.data.Page
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.Machine
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.ThinSlider
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.plate
import com.lensscan.app.ui.theme.Tint
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The order they are offered in: the ones for documents first. */
val shownLooks = listOf(Look.SCAN, Look.INK, Look.BW, Look.GRAY, Look.SCREEN, Look.SOFT, Look.PHOTO)

fun lookName(l: Look, s: Strings) = when (l) {
    Look.SCAN -> s.t("سكانر", "Scanner")
    Look.SOFT -> s.t("هادئ", "Soft")
    Look.GRAY -> s.t("رمادي", "Gray")
    Look.BW -> s.t("أبيض وأسود", "Black & white")
    Look.INK -> s.t("ختم وتوقيع", "Stamp & ink")
    Look.SCREEN -> s.t("شاشة", "Screen")
    Look.PHOTO -> s.t("الأصل", "Original")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    if (export) { ExportScreen(doc, notes, nav, page.id) { export = false }; return }
    var more by remember { mutableStateOf(false) }
    val before by before(page, doc.card)
    // The page whose photo was shown without being asked for.
    val met = remember { mutableSetOf<String>() }
    val done = { Store.edit(docId, page.id) { it.copy(light = light.roundToInt(), contrast = contrast.roundToInt()) } }
    Column(Modifier.fillMaxSize()) {
        TopRow(s.t("صفحة ${pager.currentPage + 1} من ${doc.pages.size}", "Page ${pager.currentPage + 1} of ${doc.pages.size}"), doc.name, { nav.back() }) {
            RoundButton(Icons.Rounded.Share, s.t("مشاركة وحفظ", "Share and save")) { export = true }
        }
        Machine(Modifier.fillMaxSize(), keys = {
            LookStrip(page, small) { l -> Store.edit(docId, page.id) { it.copy(look = l) } }
            // On a short screen the page itself needs the room; the light is then under "Adjust".
            val high = LocalConfiguration.current.screenHeightDp.let { it > 700 || it < 520 }
            if (high || tune) Slide(s.t("الإضاءة", "Light"), light, { light = it }, done)
            AnimatedVisibility(tune) {
                Column {
                    Slide(s.t("التباين", "Contrast"), contrast, { contrast = it }, done)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
                        if (page.look != Look.PHOTO && page.look != Look.SCREEN) Chip(s.t("إزالة الأصابع", "Remove fingers"), page.hands) { Store.edit(docId, page.id) { it.copy(hands = !it.hands) } }
                        Chip(s.t("فرد انحناء الكتاب", "Flatten book curve"), page.bend) {
                            if (page.marks.isNotEmpty() || page.traces.isNotEmpty()) notes.say(s.t("أزل الكتابة والتوقيع من الصفحة أولًا", "First remove the writing and signatures from the page"))
                            else Store.edit(docId, page.id) { it.copy(bend = !it.bend) }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val key = Modifier.weight(1f)
                NamedKey(Icons.Rounded.Crop, s.t("قص", "Crop"), key) { nav.via("page:$docId:${page.id}", "crop:$docId:${page.id}") }
                NamedKey(Icons.Rounded.RotateRight, s.t("تدوير", "Rotate"), key) { Store.edit(docId, page.id) { it.turned() } }
                NamedKey(Icons.Rounded.TextFields, s.t("النص", "Text"), key) { nav.via("page:$docId:${page.id}", "text:$docId:${page.id}") }
                NamedKey(Icons.Rounded.Draw, s.t("توقيع", "Sign"), key) { nav.via("page:$docId:${page.id}", "sign:$docId:${page.id}") }
                NamedKey(Icons.Rounded.MoreHoriz, s.t("المزيد", "More"), key) { more = true }
            }
            PillButton(s.t("تمّت الصفحة", "Page done"), Icons.Rounded.Check, Modifier.fillMaxWidth()) { nav.back() }
        }) { room ->
            Glass(room) {
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { doc.pages.getOrNull(it)?.id ?: it }, userScrollEnabled = !zoomed) { i ->
                    val p = doc.pages.getOrNull(i) ?: return@HorizontalPager
                    val mine = p.id == page.id
                    Sheet(p, if (mine) light else p.light.toFloat(), if (mine) contrast else p.contrast.toFloat(), zoomed && mine, small.takeIf { mine }.orEmpty(), before.takeIf { mine && p.look != Look.PHOTO }, met) { zoomed = it }
                }
            }
        }
    }
    if (more) ModalBottomSheet({ more = false }, sheetState = rememberModalBottomSheetState(true), containerColor = Tint.Ground) {
        FlowRow(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
            val key = Modifier.weight(1f)
            NamedKey(Icons.Rounded.EditNote, s.t("تعديل الكلام", "Edit text"), key) { nav.via("page:$docId:${page.id}", "edit:$docId:${page.id}") }
            NamedKey(Icons.Rounded.BorderColor, s.t("كتابة", "Write"), key) { nav.via("page:$docId:${page.id}", "draw:$docId:${page.id}") }
            NamedKey(Icons.Rounded.Tune, s.t("ضبط", "Adjust"), key, if (tune) Tone.PICKED else Tone.KEY, tune) { tune = !tune; more = false }
            if (!doc.card) NamedKey(Icons.Rounded.VerticalSplit, s.t("تقسيم", "Split"), key) {
                more = false
                // What was drawn belongs to one sheet, and halving that could uncover something hidden.
                if (page.marks.isNotEmpty() || page.traces.isNotEmpty()) notes.say(s.t("أزل الكتابة والتوقيع من الصفحة أولًا", "First remove the writing and signatures from the page"))
                else once {
                    val undo = Store.split(docId, page.id)
                    if (undo == null) notes.say(s.t("تعذّر تقسيم الصفحة", "The page could not be split")) else notes.say(s.t("صارت الصفحة صفحتين", "Now two pages"), s.t("تراجع", "Undo"), undo)
                }
            }
            if (doc.pages.size > 1) NamedKey(Icons.Rounded.DoneAll, s.t("للكل", "For all"), key) {
                more = false
                Store.editAll(docId) { it.copy(look = page.look, light = page.light, contrast = page.contrast, hands = page.hands) }
                notes.say(s.t("طُبّق الفلتر على كل الصفحات", "The filter is now on every page"))
            }
            NamedKey(Icons.Rounded.Delete, s.t("حذف", "Delete"), key) {
                more = false
                val undo = Store.deletePage(docId, page.id)
                notes.say(s.t("حُذفت الصفحة", "Page deleted"), s.t("تراجع", "Undo"), undo)
            }
        }
    }
}

/** The page as it was photographed, cut and turned like the finished one, to lay beside it. */
@Composable
private fun before(page: Page, card: Boolean): State<Bitmap?> = key(page.id) {
    produceState<Bitmap?>(null, page.place) {
        value = null
        value = withContext(Dispatchers.Default) { runCatching { Store.render(page.copy(hands = false), card, 1100, Look.PHOTO, 0, 0) }.getOrNull() }
    }
}

@Composable
private fun Sheet(p: Page, light: Float, contrast: Float, zoomed: Boolean, small: Map<Look, Bitmap>, before: Bitmap?, met: MutableSet<String>, onZoom: (Boolean) -> Unit) {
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
            ).padding(horizontal = 24.dp, vertical = 14.dp),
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
        if (before != null && f != null && !zoomed && p.ready && turn == 0) Reveal(before, p, met)
        if (!p.ready && !Store.broken(p)) Box(Modifier.size(52.dp).plate(Tone.GLASS, CircleShape), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), color = Tint.Glow, strokeWidth = 2.5.dp) }
    }
}

/** The photo over the finished page, up to a line the finger moves. On the first page the line shows once, by itself, what it is for. */
@Composable
private fun Reveal(before: Bitmap, p: Page, met: MutableSet<String>) {
    val s = LocalStrings.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    // How much of the page's width the photo still covers.
    val part = remember(p.id) { Animatable(0f) }
    LaunchedEffect(p.id) { if (met.isEmpty()) { met.add(p.id); part.animateTo(0.55f, tween(650, 200)); part.animateTo(0f, tween(900, 250)) } }
    var room by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { room = it }) {
        if (room == IntSize.Zero) return@Box
        val k = min(room.width / before.width.toFloat(), room.height / before.height.toFloat())
        val w = before.width * k
        val left = (room.width - w) / 2
        val top = (room.height - before.height * k) / 2
        // Reading starts at the photo's side.
        fun line() = if (rtl) left + w * (1 - part.value) else left + w * part.value
        Image(
            before.asImageBitmap(), null,
            Modifier.fillMaxSize().drawWithContent {
                val x = line()
                val low = top + before.height * k
                if (part.value > 0f) clipRect(if (rtl) x else left, top, if (rtl) left + w else x, low) { this@drawWithContent.drawContent() }
                if (part.value > 0.002f) drawLine(Tint.Glow, Offset(x, top), Offset(x, low), 2.5.dp.toPx())
            },
            contentScale = ContentScale.Fit,
        )
        val open by remember { derivedStateOf { part.value > 0.12f && part.value < 0.88f && !part.isRunning } }
        if (open) {
            val low = with(LocalDensity.current) { (room.height - top - before.height * k).toDp() } + 10.dp
            val side = with(LocalDensity.current) { left.toDp() } + 10.dp
            Tag(s.t("الصورة", "Photo"), Tint.Glass, Modifier.align(if (rtl) AbsoluteAlignment.BottomRight else AbsoluteAlignment.BottomLeft).absolutePadding(left = side, right = side, bottom = low))
            Tag(lookName(p.look, s), Tint.Green, Modifier.align(if (rtl) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight).absolutePadding(left = side, right = side, bottom = low))
        }
        val half = with(LocalDensity.current) { 24.dp.toPx() }
        Box(
            Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((line() - half).roundToInt(), (room.height / 2f - half).roundToInt()) }.size(48.dp)
                .draggable(rememberDraggableState { d -> scope.launch { part.snapTo((part.value + (if (rtl) -d else d) / w).coerceIn(0f, 1f)) } }, Orientation.Horizontal)
                .clip(CircleShape).clickable(role = Role.Button) { scope.launch { part.animateTo(if (part.value > 0.02f) 0f else 0.5f, tween(450)) } }
                .semantics { contentDescription = s.t("مقارنة بالصورة", "Compare with the photo") },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(36.dp).clip(CircleShape).background(Tint.Green), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Compare, null, Modifier.size(20.dp), Color.White) } }
    }
}

@Composable
private fun Tag(text: String, color: Color, modifier: Modifier) = Text(text, modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)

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

/** The filters in a groove; the chosen one is raised. */
@Composable
private fun LookStrip(page: Page, small: Map<Look, Bitmap>, onPick: (Look) -> Unit) {
    val s = LocalStrings.current
    // The chosen one can be far along the strip.
    val at = rememberLazyListState((shownLooks.indexOf(page.look) - 2).coerceAtLeast(0))
    LazyRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tint.Dent), at, contentPadding = PaddingValues(5.dp)) {
        items(shownLooks, key = { it.name }) { l ->
            val on = page.look == l
            Column(
                Modifier.width(88.dp).padding(bottom = 2.dp).then(if (on) Modifier.plate(Tone.KEY, RoundedCornerShape(12.dp), 2.dp) else Modifier.clip(RoundedCornerShape(12.dp)))
                    .clickable(role = Role.Button) { onPick(l) }.semantics { selected = on }.padding(horizontal = 4.dp, vertical = 7.dp),
                Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(56.dp, 48.dp).clip(RoundedCornerShape(3.dp)).background(Color.White)) {
                    small[l]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                }
                Text(lookName(l, s), color = if (on) Tint.GreenText else Tint.Ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Slide(label: String, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(66.dp), style = MaterialTheme.typography.labelMedium)
        ThinSlider((value + 50) / 100, { v -> onChange((v * 100 - 50).let { if (it in -3f..3f) 0f else it }) }, onDone, Modifier.weight(1f), label)
        Text((if (value >= 0.5f) "+" else "") + value.roundToInt(), Modifier.width(38.dp), color = Tint.Muted, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
