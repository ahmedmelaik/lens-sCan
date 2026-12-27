package com.lensscan.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Tip
import com.lensscan.app.core.Trace
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.NamedKey
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.ThinSlider
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Tint
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val markers = listOf(0xFFFFEB3B, 0xFFA5F28C, 0xFFFFB3D1, 0xFF9BE3FF).map { it.toInt() }
private val pens = listOf(0xFF1B1F1C, 0xFF1546B8, 0xFFC62828, 0xFF1B7A3D).map { it.toInt() }
private const val BLACK = 0xFF111111.toInt()

/** Marks, writes, hides and rubs out on a page. The page is made again from its photo, so all of it can be taken back later. */
@Composable
fun DrawScreen(docId: String, pageId: String, nav: Nav) {
    val s = LocalStrings.current
    val page = Store.page(docId, pageId)
    if (page == null) { LaunchedEffect(Unit) { nav.leave("draw:$docId") }; return }
    val card = Store.doc(docId)?.card == true
    val base by produceState<Bitmap?>(null, pageId) {
        value = withContext(Dispatchers.Default) { runCatching { Photos.finish(Store.render(page, card, 1800), page.copy(traces = emptyList())) }.getOrNull() }
    }
    var all by remember { mutableStateOf(page.traces) }
    var tip by rememberSaveable { mutableStateOf(Tip.MARKER) }
    var marker by rememberSaveable { mutableIntStateOf(markers[0]) }
    var pen by rememberSaveable { mutableIntStateOf(pens[0]) }
    // 0..1, one for each tool.
    var sizes by remember { mutableStateOf(mapOf(Tip.MARKER to 0.4f, Tip.PEN to 0.25f, Tip.ERASER to 0.4f)) }
    val color = when (tip) { Tip.MARKER -> marker; Tip.PEN -> pen; else -> BLACK }
    val size = (sizes[tip] ?: 0f).let { when (tip) { Tip.MARKER -> 0.01f + it * 0.03f; Tip.PEN -> 0.0012f + it * 0.008f; else -> 0.008f + it * 0.05f } }

    Column(Modifier.fillMaxSize()) {
        TopRow(s.t("الكتابة على الصفحة", "Write on the page"), s.t("كبّر بإصبعين", "Zoom with two fingers"), { nav.back() }) {
            RoundButton(Icons.AutoMirrored.Rounded.Undo, s.t("تراجع عن آخر خط", "Undo the last line"), enabled = all.isNotEmpty()) { all = all.dropLast(1) }
        }
        Glass(Modifier.weight(1f).fillMaxWidth()) {
            val b = base
            if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Tint.Glow) else Sheet(b, all, tip, color, size) { all = all + it }
        }
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NamedKey(Icons.Rounded.BorderColor, s.t("تظليل", "Highlight"), Modifier.weight(1f), if (tip == Tip.MARKER) Tone.PICKED else Tone.KEY, tip == Tip.MARKER) { tip = Tip.MARKER }
                NamedKey(Icons.Rounded.VisibilityOff, s.t("إخفاء", "Hide"), Modifier.weight(1f), if (tip == Tip.HIDE) Tone.PICKED else Tone.KEY, tip == Tip.HIDE) { tip = Tip.HIDE }
                NamedKey(Icons.Rounded.Edit, s.t("قلم", "Pen"), Modifier.weight(1f), if (tip == Tip.PEN) Tone.PICKED else Tone.KEY, tip == Tip.PEN) { tip = Tip.PEN }
                NamedKey(Icons.Rounded.CleaningServices, s.t("ممحاة", "Eraser"), Modifier.weight(1f), if (tip == Tip.ERASER) Tone.PICKED else Tone.KEY, tip == Tip.ERASER) { tip = Tip.ERASER }
            }
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                if (tip == Tip.HIDE) Hint(s.t("ارسم مربعًا فوق ما تريد إخفاءه. يُحذف من الصورة ومن النص عند المشاركة.", "Draw a box over what to hide. It is removed from the picture and the text you share."))
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tip != Tip.ERASER) (if (tip == Tip.MARKER) markers else pens).forEachIndexed { i, c ->
                        val on = c == color
                        Box(
                            Modifier.size(34.dp).border(if (on) 3.dp else 1.dp, if (on) Tint.GreenText else Tint.Edge, CircleShape).padding(5.dp).clip(CircleShape).background(Color(c))
                                .clickable { if (tip == Tip.MARKER) marker = c else pen = c }.semantics { contentDescription = s.t("لون ${i + 1}", "Color ${i + 1}") },
                        )
                    }
                    ThinSlider(sizes[tip] ?: 0f, { sizes = sizes + (tip to it) }, {}, Modifier.weight(1f), s.t("السُّمك", "Width"))
                }
            }
            PillButton(s.t("تم", "Done"), Icons.Rounded.Check, Modifier.fillMaxWidth()) {
                if (all != page.traces) Store.edit(docId, pageId) { it.copy(traces = all) }
                nav.back()
            }
        }
    }
}

/** One finger draws, two move and zoom the page. */
@Composable
private fun Sheet(page: Bitmap, all: List<Trace>, tip: Tip, color: Int, size: Float, onDone: (Trace) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    var fresh by remember { mutableStateOf<Trace?>(null) }
    // The gesture code lives longer than one drawing of the screen, so it asks for the newest choices.
    val new by rememberUpdatedState { p: Offset -> Trace(tip, color, size, page.width.toFloat() / page.height, listOf(p.x, p.y)) }
    val done by rememberUpdatedState(onDone)
    val papers = remember(page, all) { all.map { if (it.tip == Tip.ERASER) Photos.paper(page, it) else 0 } }
    val called = LocalStrings.current.t("الصفحة", "The page")
    fun box(s: Size): Rect {
        val k = min((s.width - 40) / page.width, (s.height - 40) / page.height)
        return Rect(Offset((s.width - page.width * k) / 2, (s.height - page.height * k) / 2), Size(page.width * k, page.height * k))
    }
    Canvas(
        Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = called }.pointerInput(page) {
            val area = Size(this.size.width.toFloat(), this.size.height.toFloat())
            val r = box(area)
            val mid = Offset(area.width / 2, area.height / 2)
            fun at(p: Offset): Offset {
                val q = (p - mid - move) / scale + mid
                return Offset(((q.x - r.left) / r.width).coerceIn(0f, 1f), ((q.y - r.top) / r.height).coerceIn(0f, 1f))
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                var t: Trace? = new(at(down.position))
                fresh = t
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } > 1) {
                        // A second finger: this was never meant to be a line.
                        t = null
                        fresh = null
                        val c = e.calculateCentroid() - mid
                        val z = (scale * e.calculateZoom()).coerceIn(1f, 8f)
                        val m = c + (move - c) * (z / scale) + e.calculatePan()
                        scale = z
                        move = Offset(m.x.coerceIn(-mid.x * (z - 1), mid.x * (z - 1)), m.y.coerceIn(-mid.y * (z - 1), mid.y * (z - 1)))
                    } else t?.let { now ->
                        val p = at(e.changes[0].position)
                        val x = now.pts[now.pts.size - 2]
                        val y = now.pts.last()
                        t = if (now.tip == Tip.HIDE) now.copy(pts = now.pts.take(2) + p.x + p.y)
                        else if (abs(p.x - x) + abs(p.y - y) > 0.0025f / scale) now.copy(pts = now.pts + p.x + p.y) else now
                        fresh = t
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
                // A touch without a drag makes no box.
                t?.takeIf { it.tip != Tip.HIDE || it.pts.size == 4 && it.box.let { (l, u, right, b) -> right - l > 0.004f && b - u > 0.003f } }?.let { done(it) }
                fresh = null
            }
        },
    ) {
        val r = box(this.size)
        drawIntoCanvas {
            val c = it.nativeCanvas
            c.save()
            c.translate(this.size.width / 2 + move.x, this.size.height / 2 + move.y)
            c.scale(scale, scale)
            c.translate(r.left - this.size.width / 2, r.top - this.size.height / 2)
            c.clipRect(0f, 0f, r.width, r.height)
            c.drawBitmap(page, null, android.graphics.RectF(0f, 0f, r.width, r.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            all.forEachIndexed { i, t -> if (t.tip != Tip.HIDE) Photos.trace(c, t, r.width, r.height, papers[i]) }
            fresh?.let { t -> if (t.tip != Tip.HIDE || t.pts.size == 4) Photos.trace(c, t, r.width, r.height, if (t.tip == Tip.ERASER) Photos.paper(page, t) else 0) }
            all.forEach { t -> if (t.tip == Tip.HIDE) Photos.trace(c, t, r.width, r.height, 0) }
            c.restore()
        }
    }
}
