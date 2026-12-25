package com.lensscan.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lensscan.app.core.Quad
import com.lensscan.app.data.Marks
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Photos
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Hint
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.theme.Bam
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The two ways to make a new signature or stamp. */
class Make(val draw: () -> Unit, val photo: () -> Unit)

private val Inks = listOf(Color(0xFF1B2A6B), Color(0xFF15171A), Color(0xFFB3261E))

/** [content], covered by the drawing pad or the photo cutter while a new mark is being made. */
@Composable
fun MarkMaker(notes: Notes, onMade: (File) -> Unit = {}, content: @Composable (Make) -> Unit) {
    var pad by rememberSaveable { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { photo = it }
    Box(Modifier.fillMaxSize()) {
        val from = photo
        when {
            pad -> Pad({ pad = false; onMade(it) }) { pad = false }
            from != null -> Cutter(from, notes, { photo = null; onMade(it) }) { photo = null }
            else -> content(Make({ pad = true }) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        }
    }
}

/** All kept signatures and stamps. */
@Composable
fun MarksScreen(nav: Nav, notes: Notes) = MarkMaker(notes) { make ->
    val s = LocalStrings.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopRow(s.t("توقيعاتي", "Signatures"), s.t("تبقى على هذا الهاتف", "They stay on this phone"), { nav.back() })
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(Marks.all, key = { it.name }) { f ->
                Box(Modifier.animateItem()) {
                    MarkPicture(f, Modifier.fillMaxWidth().aspectRatio(1.3f))
                    RoundButton(Icons.Rounded.Close, s.t("حذف", "Delete"), Modifier.align(Alignment.TopEnd).padding(8.dp), Tone.FLOAT, 34.dp) {
                        notes.say(s.t("حُذف التوقيع. الصفحات الموقّعة لم تتغيّر.", "Deleted. Signed pages did not change."), s.t("تراجع", "Undo"), Marks.remove(f))
                    }
                }
            }
        }
        if (Marks.all.isEmpty()) Hint(
            s.t("ارسم توقيعك مرة واحدة، أو خذ ختمًا من صورة، ثم ضعه على أي صفحة من زر «توقيع»", "Draw your signature once, or take a stamp from a photo, then put it on any page with its Sign button"),
            Modifier.fillMaxWidth().padding(32.dp),
        )
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            PillButton(s.t("رسم توقيع", "Draw"), Icons.Rounded.Draw, Modifier.weight(1f), onClick = make.draw)
            PillButton(s.t("من صورة", "From a photo"), Icons.Rounded.PhotoLibrary, Modifier.weight(1f), dark = false, onClick = make.photo)
        }
    }
}

/** The kept marks in a row, after the buttons for new ones. */
@Composable
fun MarkStrip(make: Make, onPick: (File) -> Unit) {
    val s = LocalStrings.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        item { Chip(s.t("رسم توقيع", "Draw"), false, Icons.Rounded.Draw, make.draw) }
        item { Chip(s.t("من صورة", "From a photo"), false, Icons.Rounded.PhotoLibrary, make.photo) }
        items(Marks.all, key = { it.name }) { f ->
            MarkPicture(f, Modifier.size(96.dp, 64.dp).clickable { onPick(f) }.semantics { contentDescription = s.t("ضع على الصفحة", "Put on the page") })
        }
    }
}

@Composable
private fun MarkPicture(f: File, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    // Always on white: that is what it will lie on.
    Box(Modifier.clip(shape).then(modifier).background(Color.White).border(1.dp, Bam.Stroke, shape).padding(10.dp)) { AsyncImage(f, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

/** White paper to sign on with a finger. */
@Composable
private fun Pad(onMade: (File) -> Unit, onClose: () -> Unit) {
    val s = LocalStrings.current
    val lines = remember { mutableStateListOf<List<Offset>>() }
    var line by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var ink by rememberSaveable { mutableIntStateOf(0) }
    var room by remember { mutableStateOf(IntSize.Zero) }
    val once = rememberOnce()
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopRow(s.t("ارسم توقيعك", "Draw your signature"), s.t("بإصبعك داخل المساحة البيضاء", "With your finger on the white area"), onClose)
        Canvas(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).onSizeChanged { room = it }
                .semantics { contentDescription = s.t("مساحة التوقيع", "Signing area") }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown()
                        d.consume()
                        line = listOf(d.position)
                        drag(d.id) { c -> c.consume(); line = line + c.position }
                        lines += line
                        line = emptyList()
                    }
                },
        ) {
            val w = 4.5.dp.toPx()
            drawLine(Color(0xFFDDD8CF), Offset(size.width * 0.1f, size.height * 0.68f), Offset(size.width * 0.9f, size.height * 0.68f), 1.5.dp.toPx())
            for (l in lines + listOf(line)) if (l.isNotEmpty()) drawPath(smooth(l), Inks[ink], style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            val names = listOf(s.t("أزرق", "Blue"), s.t("أسود", "Black"), s.t("أحمر", "Red"))
            Inks.forEachIndexed { i, c ->
                Box(Modifier.size(40.dp).clip(CircleShape).border(if (ink == i) 3.dp else 0.dp, if (ink == i) Bam.Coral else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(c).clickable { ink = i }.semantics { contentDescription = names[i] })
            }
            Box(Modifier.weight(1f))
            Chip(s.t("مسح", "Clear"), false) { lines.clear() }
        }
        val density = androidx.compose.ui.platform.LocalDensity.current
        PillButton(s.t("حفظ التوقيع", "Save signature"), Icons.Rounded.Check, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), busy = once.busy) {
            if (lines.isNotEmpty()) once {
                val all = lines.map { smooth(it).asAndroidPath() }
                val w = with(density) { 4.5.dp.toPx() }
                val b = withContext(Dispatchers.Default) { paint(all, w, Inks[ink].toArgb(), room) }
                if (b != null) onMade(Marks.add(b))
            }
        }
    }
}

/** Curves through the middles between the finger's points, so the line has no corners. */
private fun smooth(p: List<Offset>) = Path().apply {
    moveTo(p[0].x, p[0].y)
    if (p.size == 1) lineTo(p[0].x + 0.1f, p[0].y)
    for (i in 1 until p.size) { val m = (p[i - 1] + p[i]) / 2f; quadraticTo(p[i - 1].x, p[i - 1].y, m.x, m.y) }
    if (p.size > 1) lineTo(p.last().x, p.last().y)
}

/** The lines on nothing, cut to their size. */
private fun paint(lines: List<android.graphics.Path>, width: Float, color: Int, room: IntSize): Bitmap? {
    val all = android.graphics.RectF()
    for (l in lines) { val r = android.graphics.RectF(); l.computeBounds(r, true); if (all.isEmpty && all.left == 0f) all.set(r) else { all.left = minOf(all.left, r.left); all.top = minOf(all.top, r.top); all.right = maxOf(all.right, r.right); all.bottom = maxOf(all.bottom, r.bottom) } }
    all.inset(-width, -width)
    all.left = all.left.coerceAtLeast(0f)
    all.top = all.top.coerceAtLeast(0f)
    all.right = all.right.coerceAtMost(room.width.toFloat())
    all.bottom = all.bottom.coerceAtMost(room.height.toFloat())
    if (all.width() < 4 || all.height() < 4) return null
    val b = Bitmap.createBitmap(all.width().toInt(), all.height().toInt(), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    c.translate(-all.left, -all.top)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = width
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    for (l in lines) c.drawPath(l, p)
    return b
}

/** Takes a signature or stamp out of a photo of paper. */
@Composable
private fun Cutter(from: Uri, notes: Notes, onMade: (File) -> Unit, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val once = rememberOnce()
    var bad by remember { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, from) {
        value = withContext(Dispatchers.IO) { runCatching { Photos.read(context, PhotoSource.Link(from), 2400) }.getOrNull() }
        bad = value == null
    }
    var quad by remember { mutableStateOf(Quad(listOf(0.2f, 0.3f, 0.8f, 0.3f, 0.8f, 0.7f, 0.2f, 0.7f))) }
    LaunchedEffect(bad) { if (bad) { notes.say(s.t("تعذّرت قراءة الصورة", "The photo could not be read")); onClose() } }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopRow(s.t("حدد الختم أو التوقيع", "Mark the stamp or signature"), s.t("اجعل الإطار حوله وحده", "Put the frame around it alone"), onClose)
        QuadEditor(photo, quad, Modifier.weight(1f).fillMaxWidth()) { quad = it }
        PillButton(s.t("حفظ", "Save"), Icons.Rounded.Check, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), busy = once.busy) {
            photo?.let { b ->
                once {
                    val ink = try { Marks.lift(b, quad) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                    if (ink == null) notes.say(s.t("لم يظهر حبر واضح داخل الإطار", "No clear ink inside the frame")) else onMade(Marks.add(ink))
                }
            }
        }
    }
}
