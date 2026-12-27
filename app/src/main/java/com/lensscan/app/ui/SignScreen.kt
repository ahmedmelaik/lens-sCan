package com.lensscan.app.ui

import androidx.compose.foundation.gestures.waitForUpOrCancellation
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lensscan.app.data.Mark
import com.lensscan.app.data.Marks
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.Panel
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Tint
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Puts signatures and stamps on a page. They stay movable: the page is made again from its photo each time. */
@Composable
fun SignScreen(docId: String, pageId: String, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val page = Store.page(docId, pageId)
    if (page == null) { LaunchedEffect(Unit) { nav.leave("sign:$docId") }; return }
    val card = Store.doc(docId)?.card == true
    val scope = rememberCoroutineScope()
    val clean by produceState<Bitmap?>(null, pageId) { value = withContext(Dispatchers.Default) { runCatching { Photos.finish(Store.render(page, card, 1500), page.copy(marks = emptyList())) }.getOrNull() } }
    var marks by remember { mutableStateOf(page.marks) }
    var held by remember { mutableIntStateOf(page.marks.lastIndex) }
    val pics = remember { mutableStateMapOf<String, Bitmap>() }
    LaunchedEffect(marks.map { it.file }) {
        for (m in marks) if (m.file !in pics) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(Store.mark(m).path) }?.let { pics[m.file] = it }
    }

    fun put(f: java.io.File) { scope.launch { marks = marks + Marks.use(f); held = marks.lastIndex } }

    MarkMaker(notes, ::put) { make ->
        Column(Modifier.fillMaxSize()) {
            TopRow(s.t("التوقيع والختم", "Signature and stamp"), s.t("اسحبه، وكبّره من الدائرة", "Drag it; resize by the circle"), { nav.back() }) {
                RoundButton(Icons.Rounded.Delete, s.t("إزالة من الصفحة", "Remove from the page"), enabled = held in marks.indices) {
                    if (held in marks.indices) { marks = marks.filterIndexed { i, _ -> i != held }; held = marks.lastIndex }
                }
            }
            Glass(Modifier.weight(1f).fillMaxWidth()) {
                val b = clean
                if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Tint.Glow) else PageBoard(b, marks, pics, held, { held = it }) { i, m -> marks = marks.toMutableList().also { it[i] = m } }
            }
            Panel {
                MarkStrip(make) { put(it) }
                if (marks.isEmpty()) Hint(s.t("اختر توقيعًا أو ختمًا لوضعه على الصفحة", "Choose a signature or stamp to put on the page"), Modifier.fillMaxWidth())
                PillButton(s.t("تم", "Done"), Icons.Rounded.Check, Modifier.fillMaxWidth()) {
                    if (marks != page.marks) Store.edit(docId, pageId) { it.copy(marks = marks) }
                    nav.back()
                }
            }
        }
    }
}

/** The page with its marks; one finger moves the one finger moves the chosen one or the round grip resize and turn it. */
@Composable
internal fun PageBoard(page: Bitmap, marks: List<Mark>, pics: Map<String, Bitmap>, held: Int, onHold: (Int) -> Unit, onTap: (Float, Float) -> Unit = { _, _ -> }, onChange: (Int, Mark) -> Unit) {
    val img = remember(page) { page.asImageBitmap() }
    val accent = Tint.Green
    val called = LocalStrings.current.t("الصفحة", "The page")
    // The gesture code below lives longer than one drawing of the screen, so it asks for the newest values.
    val now by rememberUpdatedState(marks)
    val chosen by rememberUpdatedState(held)
    val tap by rememberUpdatedState(onTap)
    fun box(size: Size, margin: Float): Rect {
        val k = min((size.width - 2 * margin) / page.width, (size.height - 2 * margin) / page.height)
        return Rect(Offset((size.width - page.width * k) / 2, (size.height - page.height * k) / 2), Size(page.width * k, page.height * k))
    }
    fun place(m: Mark, p: Bitmap, r: Rect): Matrix = Photos.place(m, p.width, p.height, r.width, r.height).apply { postTranslate(r.left, r.top) }
    fun corners(m: Mark, r: Rect): List<Offset>? {
        val p = pics[m.file] ?: return null
        val a = floatArrayOf(0f, 0f, p.width.toFloat(), 0f, p.width.toFloat(), p.height.toFloat(), 0f, p.height.toFloat())
        place(m, p, r).mapPoints(a)
        return List(4) { Offset(a[it * 2], a[it * 2 + 1]) }
    }
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = called }.pointerInput(page) {
            val r = box(Size(size.width.toFloat(), size.height.toFloat()), 18.dp.toPx())
            awaitEachGesture {
                val down = awaitFirstDown()
                val at = down.position
                val grip = now.getOrNull(chosen)?.let { corners(it, r) }?.get(2)
                val byGrip = grip != null && (grip - at).getDistance() < 30.dp.toPx()
                var i = chosen
                if (!byGrip) {
                    // The topmost mark under the finger, with some room around small ones.
                    i = now.indices.lastOrNull { k -> corners(now[k], r)?.let { near(at, it, 12.dp.toPx()) } == true } ?: -1
                    onHold(i)
                }
                if (i !in now.indices) {
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    val x = (up.position.x - r.left) / r.width
                    val y = (up.position.y - r.top) / r.height
                    if (x in 0f..1f && y in 0f..1f) tap(x, y)
                    return@awaitEachGesture
                }
                var m = now[i]
                do {
                    val e = awaitPointerEvent()
                    if (byGrip) {
                        val c = Offset(r.left + m.x * r.width, r.top + m.y * r.height)
                        val a = e.changes[0].previousPosition - c
                        val b = e.changes[0].position - c
                        if (a.getDistance() > 1f && b.getDistance() > 1f) m = m.grown(b.getDistance() / a.getDistance(), degrees(b) - degrees(a))
                    } else {
                        val pan = e.calculatePan()
                        // Two fingers also move the mark around the point between them.
                        val z = e.calculateZoom()
                        val turn = e.calculateRotation()
                        val g = m.grown(z, turn)
                        var c = Offset(r.left + m.x * r.width, r.top + m.y * r.height) + pan
                        if (z != 1f && e.changes.count { it.pressed } > 1) { val o = e.calculateCentroid(); c = o + (c - o) * (g.size / m.size) }
                        m = g.copy(x = ((c.x - r.left) / r.width).coerceIn(0f, 1f), y = ((c.y - r.top) / r.height).coerceIn(0f, 1f))
                    }
                    onChange(i, m)
                    e.changes.forEach { if (it.positionChanged()) it.consume() }
                } while (e.changes.any { it.pressed })
            }
        },
    ) {
        val r = box(size, 18.dp.toPx())
        drawImage(img, dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt()), filterQuality = FilterQuality.Medium)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        clipRect(r.left, r.top, r.right, r.bottom) {
            for (m in marks) pics[m.file]?.let { p -> drawIntoCanvas { it.nativeCanvas.drawBitmap(p, place(m, p, r), paint) } }
        }
        marks.getOrNull(held)?.let { corners(it, r) }?.let { c ->
            val path = Path().apply { moveTo(c[0].x, c[0].y); for (k in 1..3) lineTo(c[k].x, c[k].y); close() }
            drawPath(path, accent, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))))
            drawCircle(Color.White, 12.dp.toPx(), c[2])
            drawCircle(accent, 8.5.dp.toPx(), c[2])
        }
    }
}

private fun degrees(o: Offset) = Math.toDegrees(atan2(o.y, o.x).toDouble()).toFloat()

private fun Mark.grown(by: Float, turn: Float): Mark {
    // Passing from 180 to -180 degrees is a small step, not a full turn.
    val t = if (turn > 180) turn - 360 else if (turn < -180) turn + 360 else turn
    return copy(size = (size * by).coerceIn(0.04f, 1f), angle = (angle + t) % 360)
}

/** Inside the four corners, or no farther than [room] from their middle lines. */
private fun near(p: Offset, c: List<Offset>, room: Float): Boolean {
    val o = (c[0] + c[2]) / 2f
    val u = (c[1] - c[0]).let { it / max(1f, it.getDistance()) }
    val v = (c[3] - c[0]).let { it / max(1f, it.getDistance()) }
    val d = p - o
    fun along(a: Offset) = kotlin.math.abs(d.x * a.x + d.y * a.y)
    return along(u) < hypot(c[1].x - c[0].x, c[1].y - c[0].y) / 2 + room && along(v) < hypot(c[3].x - c[0].x, c[3].y - c[0].y) / 2 + room
}
