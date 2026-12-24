package com.lensscan.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lensscan.app.core.Quad
import com.lensscan.app.data.Photos
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Bam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

private val QuadSaver = listSaver<androidx.compose.runtime.MutableState<Quad>, Float>({ it.value.pts }, { mutableStateOf(Quad(it)) })

/** Moves the four corners by hand, with a magnifier that shows what is under the finger. */
@Composable
fun CropScreen(docId: String, pageId: String, nav: Nav) {
    val s = LocalStrings.current
    val page = Store.page(docId, pageId)
    if (page == null) { LaunchedEffect(Unit) { nav.leave("crop:$docId") }; return }
    val photo by produceState<Bitmap?>(null, pageId) { value = withContext(Dispatchers.IO) { Photos.read(Store.photo(pageId), 1800) } }
    var quad by rememberSaveable(saver = QuadSaver) { mutableStateOf(page.quad) }
    val once = rememberOnce()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopRow(s.t("حدود الورقة", "Edges of the sheet"), s.t("اسحب الزوايا أو الأضلاع", "Drag the corners or the sides"), { nav.back() })
        QuadEditor(photo, quad, Modifier.weight(1f).fillMaxWidth()) { quad = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            var missed by remember { mutableStateOf(false) }
            Chip(if (missed) s.t("غير واضحة", "Not clear") else s.t("تلقائي", "Auto"), false, Icons.Rounded.AutoFixHigh) {
                val b = photo
                if (b != null) once {
                    val q = withContext(Dispatchers.Default) { Photos.find(b) }
                    missed = q == null
                    if (q != null) quad = q
                }
            }
            Chip(s.t("الصورة كلها", "Whole photo"), false, Icons.Rounded.CropFree) { quad = Quad.FULL }
            PillButton(s.t("تم", "Done"), Icons.Rounded.Check, Modifier.weight(1f)) {
                Store.edit(docId, pageId) { it.copy(quad = quad) }
                nav.back()
            }
        }
    }
}

/** A photo with a four-sided shape over it, moved by its corners and sides. */
@Composable
fun QuadEditor(photo: Bitmap?, quad: Quad, modifier: Modifier = Modifier, onQuad: (Quad) -> Unit) {
    val now by rememberUpdatedState(quad)
    // 0..3 are corners, 4..7 the middles of the sides after them.
    var grip by remember { mutableIntStateOf(-1) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val b = photo
        if (b == null) { CircularProgressIndicator(color = Bam.Coral); return@BoxWithConstraints }
        val img = remember(b) { b.asImageBitmap() }
        val accent = Bam.Coral
        fun box(size: Size, margin: Float): Rect {
            val k = min((size.width - 2 * margin) / b.width, (size.height - 2 * margin) / b.height)
            val w = b.width * k
            val h = b.height * k
            return Rect(Offset((size.width - w) / 2, (size.height - h) / 2), Size(w, h))
        }
        fun Rect.at(x: Float, y: Float) = Offset(left + x * width, top + y * height)
        fun grips(r: Rect, q: Quad) = List(8) { i ->
            if (i < 4) r.at(q.x(i), q.y(i)) else { val a = i - 4; val c = (a + 1) % 4; r.at((q.x(a) + q.x(c)) / 2, (q.y(a) + q.y(c)) / 2) }
        }
        Canvas(
            Modifier.fillMaxSize().pointerInput(b) {
                val r = box(Size(size.width.toFloat(), size.height.toFloat()), 26.dp.toPx())
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val g = grips(r, now)
                    // Corners win over sides when both are near.
                    val i = g.indices.minBy { (g[it] - down.position).getDistance() + if (it > 3) 14.dp.toPx() else 0f }
                    if ((g[i] - down.position).getDistance() > 56.dp.toPx()) return@awaitEachGesture
                    grip = i
                    down.consume()
                    var last = down.position
                    var want = now
                    drag(down.id) { c ->
                        val dx = (c.position.x - last.x) / r.width
                        val dy = (c.position.y - last.y) / r.height
                        last = c.position
                        c.consume()
                        for (k in if (i < 4) listOf(i) else listOf(i - 4, (i - 3) % 4)) want = want.with(k, want.x(k) + dx, want.y(k) + dy)
                        if (want.convex) onQuad(want) else want = now
                    }
                    grip = -1
                }
            },
        ) {
            val r = box(size, 26.dp.toPx())
            drawImage(img, dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt()), filterQuality = FilterQuality.Medium)
            val g = grips(r, quad)
            val shape = Path().apply { moveTo(g[0].x, g[0].y); for (i in 1..3) lineTo(g[i].x, g[i].y); close() }
            drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(r); addPath(shape) }, Color.Black.copy(alpha = 0.5f))
            drawPath(shape, accent, style = Stroke(2.5.dp.toPx()))
            for (i in 0..3) {
                // Side grips are short bars along their side.
                val d = (g[(i + 1) % 4] - g[i]).let { it / it.getDistance().coerceAtLeast(1f) } * 11.dp.toPx()
                drawLine(Color.White, g[i + 4] - d, g[i + 4] + d, 9.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(accent, g[i + 4] - d, g[i + 4] + d, 5.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(Color.White, 12.dp.toPx(), g[i])
                drawCircle(accent, 8.5.dp.toPx(), g[i])
            }
            if (grip in 0..3) {
                val rad = 58.dp.toPx()
                val p = g[grip]
                val c = Offset(if (p.x < size.width / 2) size.width - rad - 14.dp.toPx() else rad + 14.dp.toPx(), rad + 10.dp.toPx())
                val lens = Path().apply { addOval(Rect(c, rad)) }
                val zoom = 2.6f
                drawCircle(Color.Black, rad, c)
                clipPath(lens) {
                    val o = c - (p - r.topLeft) * zoom
                    drawImage(img, dstOffset = IntOffset(o.x.toInt(), o.y.toInt()), dstSize = IntSize((r.width * zoom).toInt(), (r.height * zoom).toInt()), filterQuality = FilterQuality.Medium)
                    for (n in listOf((grip + 1) % 4, (grip + 3) % 4)) drawLine(accent, c, c + (g[n] - p) * zoom, 2.dp.toPx())
                    drawCircle(accent, 3.dp.toPx(), c)
                }
                drawCircle(Color.White, rad, c, style = Stroke(3.dp.toPx()))
            }
        }
    }
}
