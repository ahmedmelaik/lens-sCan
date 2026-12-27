package com.lensscan.app.ui

import com.lensscan.app.ui.components.Chip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.lensscan.app.core.Look
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as PhoneSettings
import android.util.Size
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lensscan.app.core.Finder
import com.lensscan.app.core.Frame
import com.lensscan.app.core.Quad
import com.lensscan.app.core.Warp
import com.lensscan.app.data.Jobs
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Settings
import com.lensscan.app.data.Store
import com.lensscan.app.ui.components.Glass
import com.lensscan.app.ui.components.Key
import com.lensscan.app.ui.components.KeyShape
import com.lensscan.app.ui.components.PagePicture
import com.lensscan.app.ui.components.PillButton
import com.lensscan.app.ui.components.RoundButton
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.theme.Tint
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.max
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** What lies in front of the camera. The names are parts of addresses. */
enum class Shot { DOC, BOOK, CARD, SCREEN, TEXT }

private fun shotName(m: Shot, s: Strings) = when (m) {
    Shot.DOC -> s.t("مستند", "Document")
    Shot.BOOK -> s.t("كتاب", "Book")
    Shot.CARD -> s.t("بطاقة", "ID card")
    Shot.SCREEN -> s.t("شاشة", "Screen")
    Shot.TEXT -> s.t("نص", "Text")
}

/** The camera with the sheet's outline drawn live. It stays open for page after page; [docId] is null for a new document. */
@Composable
fun CameraScreen(docId: String?, first: Shot, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var can by remember { mutableStateOf(allowed()) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { can = it; refused = !it }
    LaunchedEffect(Unit) { if (!can) ask.launch(Manifest.permission.CAMERA) }
    // Back from the phone's settings.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { can = allowed(); onPauseOrDispose { } }

    // This screen is always dark, so the clock and battery above it must be light.
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars to bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            before.first?.let { bars?.isAppearanceLightStatusBars = it }
            before.second?.let { bars?.isAppearanceLightNavigationBars = it }
        }
    }

    Glass(Modifier.fillMaxSize()) {
        if (can) Live(docId, first, nav, notes) else Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Text(s.t("اسمح باستخدام الكاميرا لتصوير المستندات", "Allow the camera to scan documents"), color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            PillButton(s.t("السماح", "Allow"), Icons.Rounded.CameraAlt) {
                // After two refusals Android no longer asks, so the app's page in the settings is the only way.
                if (refused) context.startActivity(Intent(PhoneSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) else ask.launch(Manifest.permission.CAMERA)
            }
            PillButton(s.t("رجوع", "Back"), null, dark = false) { nav.back() }
        }
    }
}

@Composable
private fun Live(docId: String?, first: Shot, nav: Nav, notes: Notes) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val once = rememberOnce()
    var doc by rememberSaveable { mutableStateOf(docId) }
    var taken by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(first) }
    val card = mode == Shot.CARD
    // Changes many times a second, so only [Outline] and [Tip] look at it while drawing.
    val sight = remember { mutableStateOf<Quad?>(null) }
    var seen by sight
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var dead by remember { mutableStateOf(false) }
    val steady = remember { Steady() }
    val flash = remember { Animatable(0f) }
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val shape = remember { ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95).setResolutionSelector(shape.build()).build() }

    val before = remember { docId?.let { Store.doc(it) }?.pages?.size ?: 0 }
    fun side(id: String?) = if (id == null) 0 else before + taken - 1

    fun shoot() = once shot@{
        val file = File(context.cacheDir, "shot-${System.nanoTime()}.jpg")
        // A card that was not found is taken to lie in the drawn frame.
        val now = mode
        val card = now == Shot.CARD
        val near = seen ?: if (card) CardFrame else null
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { flash.snapTo(0.7f); flash.animateTo(0f) }
        if (!capture.take(context, file)) {
            file.delete()
            notes.say(s.t("لم تُلتقط الصورة، حاول مرة أخرى", "The photo was not taken; try again"))
            return@shot
        }
        val id = doc ?: Store.create(newName(s, card), card, !card).also { doc = it }
        taken++
        if (now == Shot.TEXT) {
            val page = Store.add(context.applicationContext, id, PhotoSource.Local(file), near)
            file.delete()
            if (page != null) nav.via("doc:$id", "text:$id:$page") else {
                notes.say(s.t("تعذّرت قراءة الصورة", "The photo could not be read"))
                if (docId == null) Store.delete(id)
                doc = docId
                taken = 0
            }
            return@shot
        }
        val whole = card && side(id) % 2 == 1
        // Read in the background, so the next sheet can be photographed at once.
        Jobs.launch {
            if (Store.add(context.applicationContext, id, PhotoSource.Local(file), near, now == Shot.BOOK, if (now == Shot.SCREEN) Look.SCREEN else Settings.look) == null) notes.say(s.t("تعذّرت قراءة الصورة", "The photo could not be read"))
            file.delete()
        }
        // Both sides are there: nothing more to photograph.
        if (whole) nav.finish(id)
    }

    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null
        val job = scope.launch {
            runCatching {
                val p = ProcessCameraProvider.awaitInstance(context)
                provider = p
                val preview = Preview.Builder().setResolutionSelector(shape.build()).build().also { it.surfaceProvider = view.surfaceProvider }
                val watch = ImageAnalysis.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)).setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                watch.setAnalyzer(worker) { proxy ->
                    val hit = proxy.use { runCatching { Finder.find(small(it)) }.getOrNull() }
                    main.execute {
                        seen = hit?.quad?.let { q -> seen?.let { old -> if (old.moved(q) < 0.12f) Quad(old.pts.zip(q.pts) { a, b -> a + (b - a) * 0.55f }) else q } ?: q }
                        if (steady.next(hit) && Settings.auto && mode != Shot.TEXT && !once.busy) shoot()
                    }
                }
                p.unbindAll()
                camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, watch)
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) dead = true }
        }
        onDispose { job.cancel(); provider?.unbindAll(); worker.shutdown() }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RoundButton(Icons.Rounded.Close, s.t("إغلاق", "Close"), ) { nav.back() }
            Box(Modifier.weight(1f))
            if (mode != Shot.TEXT) Switch(if (Settings.auto) s.t("التقاط تلقائي", "Auto capture") else s.t("التقاط يدوي", "Manual capture"), Settings.auto) { Settings.chooseAuto(it) }
            if (camera?.cameraInfo?.hasFlashUnit() == true) RoundButton(if (torch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, s.t("الإضاءة", "Light")) {
                torch = !torch
                camera?.cameraControl?.enableTorch(torch)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp))) {
                AndroidView({ view }, Modifier.fillMaxSize())
                Outline(sight, card)
                Canvas(Modifier.fillMaxSize()) { if (flash.value > 0f) drawRect(Color.White, alpha = flash.value) }
            }
            Tip(sight, dead, card, front = (before + taken) % 2 == 0, mode, Modifier.align(Alignment.BottomCenter))
        }
        // Once there are pages, only what can go into the same document is offered.
        val modes = when { doc == null -> Shot.entries; card -> emptyList(); else -> listOf(Shot.DOC, Shot.BOOK, Shot.SCREEN) }
        if (modes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(8.dp)) {
            modes.forEach { m -> Chip(shotName(m, s), m == mode) { mode = m } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                val last = doc?.let { Store.doc(it) }?.pages?.lastOrNull()
                // The last page: a tap opens it with its filters and tools, and the way back leads here again.
                if (last != null || taken > 0) Box(Modifier.clickable(enabled = last != null, role = Role.Button) { nav.via("camera:$doc:$mode", "page:$doc:${last?.id}") }.semantics { contentDescription = s.t("فتح آخر صفحة", "Open the last page") }) {
                    PagePicture(last, Modifier.size(56.dp, 72.dp))
                    Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Tint.Green), contentAlignment = Alignment.Center) { Text("${before + taken}", color = Color.White, style = MaterialTheme.typography.labelSmall) }
                }
            }
            Box(
                Modifier.size(88.dp).border(4.dp, Color.White, CircleShape).padding(9.dp).clip(CircleShape).background(if (once.busy) Tint.GreenEdge else Tint.Green)
                    .clickable(enabled = !once.busy && camera != null) { shoot() }.semantics { contentDescription = s.t("التقاط", "Take photo") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(32.dp), Color.White) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (before + taken > 0) Key({ doc?.let { nav.finish(it) } }) {
                    Text(s.t("تم", "Done"), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** Something about the camera that is on or off. */
@Composable
private fun Switch(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Text(
    text, color = Color.White, style = MaterialTheme.typography.labelMedium,
    modifier = Modifier.clip(KeyShape).background(if (on) Tint.Green else Tone.ON_GLASS.colors.face).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 14.dp, vertical = 13.dp),
)

/** The found sheet's edges, or the frame a card should be put in. */
@Composable
private fun Outline(sight: State<Quad?>, card: Boolean) = Canvas(Modifier.fillMaxSize()) {
    val q = sight.value
    if (q != null) {
        val p = Path().apply { for (i in 0..3) Offset(q.x(i) * size.width, q.y(i) * size.height).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }; close() }
        drawPath(p, Tint.Glow.copy(alpha = 0.2f))
        drawPath(p, Tint.Glow, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
    } else if (card) {
        val w = size.width * (CardFrame.x(1) - CardFrame.x(0))
        val h = size.height * (CardFrame.y(2) - CardFrame.y(0))
        drawRoundRect(Color.White, Offset((size.width - w) / 2, (size.height - h) / 2), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()), Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12.dp.toPx(), 9.dp.toPx()))))
    }
}

/** What to do now, in a few words. [front]: the card's first side comes next. */
@Composable
private fun Tip(sight: State<Quad?>, dead: Boolean, card: Boolean, front: Boolean, mode: Shot, modifier: Modifier) {
    val s = LocalStrings.current
    val none by remember { derivedStateOf { sight.value == null } }
    val tip = when {
        dead -> s.t("تعذّر تشغيل الكاميرا. أغلق أي تطبيق آخر يستخدمها وحاول مرة أخرى.", "The camera did not start. Close other apps that use it and try again.")
        card && front -> s.t("ضع الوجه الأمامي للبطاقة داخل الإطار", "Fit the front of the card in the frame")
        card -> s.t("اقلب البطاقة وصوّر الوجه الخلفي", "Turn the card over and photograph the back")
        mode == Shot.TEXT -> s.t("قرّب الكاميرا من الكلام ثم صوّر، وسيظهر النص لتنسخه", "Move close to the words and take the photo; the text appears, ready to copy")
        mode == Shot.SCREEN && none -> s.t("ضع الشاشة كلها داخل الإطار، وابتعد عن انعكاس الضوء", "Fit the whole screen in the frame, away from reflections")
        mode == Shot.BOOK && none -> s.t("ضع الكتاب مفتوحًا داخل الإطار، وسيصير صفحتين", "Fit the open book in the frame; it becomes two pages")
        none -> s.t("ضع الورقة كلها داخل الإطار", "Fit the whole sheet in the frame")
        Settings.auto -> s.t("ثبّت الهاتف", "Hold still")
        else -> null
    }
    if (tip != null) Text(tip, color = Color.White, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = modifier.padding(18.dp).clip(RoundedCornerShape(10.dp)).background(Tint.Glass.copy(alpha = 0.75f)).padding(horizontal = 16.dp, vertical = 9.dp))
}

/** Where a card is expected: the middle of a 3:4 photo, in the card's own shape. */
private val CardFrame = (0.86f * 0.75f / Warp.CARD.toFloat() / 2).let { h -> Quad(listOf(0.07f, 0.5f - h, 0.93f, 0.5f - h, 0.93f, 0.5f + h, 0.07f, 0.5f + h)) }

/** Decides when the sheet has been still for long enough, once for each sheet. */
internal class Steady {
    private var base: Quad? = null
    private var since = 0L
    private var shot: Quad? = null

    fun next(hit: Finder.Hit?, now: Long = System.currentTimeMillis()): Boolean {
        val q = hit?.quad
        if (q == null || hit.score < 0.85f) { base = null; if (q == null) lost++ ; if (lost > 6) shot = null; return false }
        lost = 0
        val b = base
        if (b == null || b.moved(q) > 0.022f) { base = q; since = now; return false }
        // The same sheet is not taken twice: it has to leave or move first.
        shot?.let { if (it.moved(q) < 0.07f) return false }
        if (now - since < 1100) return false
        shot = q
        base = null
        return true
    }

    private var lost = 0
}

private suspend fun ImageCapture.take(context: Context, file: File): Boolean = suspendCancellableCoroutine { c ->
    takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(r: ImageCapture.OutputFileResults) { if (c.isActive) c.resume(true) }

        override fun onError(e: ImageCaptureException) { if (c.isActive) c.resume(false) }
    })
}

/** An upright picture of [Finder.SIDE] points from a camera frame, each point the mean of the ones it covers. */
private fun small(p: ImageProxy): Frame {
    val plane = p.planes[0]
    val buf = plane.buffer
    val row = plane.rowStride
    val dot = plane.pixelStride
    val k = max(p.width, p.height) / Finder.SIDE.toFloat()
    val w = (p.width / k).toInt()
    val h = (p.height / k).toInt()
    val n = max(1, k.toInt())
    val turn = p.imageInfo.rotationDegrees
    val W = if (turn % 180 == 0) w else h
    val H = if (turn % 180 == 0) h else w
    val out = IntArray(W * H)
    for (y in 0 until h) for (x in 0 until w) {
        var r = 0
        var g = 0
        var b = 0
        val sx = (x * k).toInt()
        val sy = (y * k).toInt()
        for (j in 0 until n) for (i in 0 until n) {
            val o = minOf(sy + j, p.height - 1) * row + minOf(sx + i, p.width - 1) * dot
            r += buf.get(o).toInt() and 255
            g += buf.get(o + 1).toInt() and 255
            b += buf.get(o + 2).toInt() and 255
        }
        val m = n * n
        val nx = when (turn) { 90 -> h - 1 - y; 180 -> w - 1 - x; 270 -> y; else -> x }
        val ny = when (turn) { 90 -> x; 180 -> h - 1 - y; 270 -> w - 1 - x; else -> y }
        out[ny * W + nx] = (255 shl 24) or (r / m shl 16) or (g / m shl 8) or b / m
    }
    return Frame(out, W, H)
}
