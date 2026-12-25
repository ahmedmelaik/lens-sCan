package com.lensscan.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lensscan.app.data.Page
import com.lensscan.app.data.Store
import com.lensscan.app.ui.theme.Bam
import com.lensscan.app.ui.tr

/** Filter pill. */
@Composable
fun Chip(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val on = selected
    val t = if (on) Tone.SELECTED else Tone.LIGHT
    Row(
        Modifier.soft(t, RoundedCornerShape(50), 4.dp).clickable(role = Role.Button, onClick = onClick).semantics { this.selected = on }.padding(horizontal = 17.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = t.colors.fg, modifier = Modifier.size(17.dp))
        Text(text, color = t.colors.fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, dark: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    val tone = if (dark) Tone.INK else Tone.LIGHT
    val fg = tone.colors.fg
    Row(
        modifier.soft(tone, RoundedCornerShape(50)).clickable(enabled = !busy, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = fg, strokeWidth = 2.dp) else if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Back button, a title and round buttons at the end. */
@Composable
fun TopRow(title: String, subtitle: String? = null, onBack: () -> Unit, onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back"), onClick = onBack)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).then(if (onTitle != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onTitle) else Modifier)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Bam.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        actions()
    }
}

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(modifier.fillMaxWidth().soft(if (Bam.style.glass) Tone.LIGHT else Tone.SELECTED.takeIf { Bam.style == com.lensscan.app.ui.theme.AppStyle.SOFT } ?: Tone.LIGHT, shape).padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = Bam.Muted, modifier = Modifier.padding(end = 10.dp).size(20.dp))
        BasicTextField(
            value, onChange, Modifier.weight(1f), singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Bam.Ink), cursorBrush = SolidColor(Bam.Coral),
        ) { inner ->
            // Inside the field, so that a screen reader says what belongs here.
            Box {
                if (value.isEmpty()) Text(hint, color = Bam.Muted, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                inner()
            }
        }
    }
}

/** Where a new page will be: pale lines of writing that slowly come and go. */
@Composable
private fun Lines() {
    val a = rememberInfiniteTransition(label = "lines").animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "lines")
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width * 0.05f
        for (i in 0..7) {
            val y = size.height * (0.14f + i * 0.105f)
            drawLine(Color(0xFFDDDAD3), Offset(size.width * (if (i == 0) 0.45f else 0.14f), y), Offset(size.width * (if (i == 7) 0.5f else 0.86f), y), s, StrokeCap.Round, alpha = a.value)
        }
    }
}

/** The finished page, the shape of one while the first is being made, or a quiet wheel over the old one. */
@Composable
fun PagePicture(page: Page?, modifier: Modifier = Modifier, radius: Dp = 14.dp, scale: ContentScale = ContentScale.Crop) {
    // On a tablet or a phone held sideways the small copy would look soft.
    var large by remember { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(radius)).background(Color.White).onSizeChanged { large = maxOf(it.width, it.height) > Store.THUMB * 1.3f }, contentAlignment = Alignment.Center) {
        val f = page?.let { if (large) Store.out(it) else Store.thumb(it) }
        if (f != null) AsyncImage(f, null, Modifier.fillMaxSize(), contentScale = scale, alignment = Alignment.TopCenter)
        if (page != null && Store.broken(page)) Icon(Icons.Rounded.BrokenImage, tr("تعذّر تجهيز الصفحة", "The page could not be made"), Modifier.size(26.dp), Bam.Coral)
        else if (page != null && f == null) Lines()
        else if (page != null && !page.ready) CircularProgressIndicator(Modifier.size(26.dp), color = Bam.Coral, strokeWidth = 2.5.dp)
    }
}

/** For the empty home screen: a sheet on a soft blob between the corners of a viewfinder, with the scanner's light across it. */
@Composable
fun ScanArt(modifier: Modifier = Modifier) {
    val coral = Bam.Coral
    val blobColor = Bam.CoralSoft
    val ink = Bam.Ink
    val line = Color(0xFFB9BDB6)
    Canvas(modifier.size(230.dp, 190.dp)) {
        val w = size.width
        val h = size.height
        val blob = Path().apply {
            moveTo(w * 0.12f, h * 0.55f)
            cubicTo(w * 0.02f, h * 0.2f, w * 0.42f, h * 0.0f, w * 0.7f, h * 0.12f)
            cubicTo(w * 1.0f, h * 0.26f, w * 0.96f, h * 0.82f, w * 0.68f, h * 0.93f)
            cubicTo(w * 0.4f, h * 1.02f, w * 0.2f, h * 0.88f, w * 0.12f, h * 0.55f)
            close()
        }
        drawPath(blob, blobColor)
        val pw = w * 0.36f
        val ph = pw * 1.36f
        val o = Offset((w - pw) / 2, (h - ph) / 2)
        rotate(-7f) {
            drawRoundRect(ink.copy(alpha = 0.12f), o + Offset(5.dp.toPx(), 6.dp.toPx()), Size(pw, ph), CornerRadius(7.dp.toPx()))
            drawRoundRect(Color.White, o, Size(pw, ph), CornerRadius(7.dp.toPx()))
            drawRoundRect(ink, o, Size(pw, ph), CornerRadius(7.dp.toPx()), Stroke(2.dp.toPx()))
            for (i in 0..5) {
                val y = o.y + ph * (0.2f + i * 0.12f)
                drawLine(if (i == 0) ink else line, Offset(o.x + pw * (if (i == 0) 0.45f else 0.14f), y), Offset(o.x + pw * (if (i == 5) 0.5f else 0.86f), y), (if (i == 0) 4 else 2).dp.toPx(), StrokeCap.Round)
            }
        }
        val l = w * 0.24f
        val r = w * 0.76f
        val t = h * 0.08f
        val b = h * 0.92f
        val k = 20.dp.toPx()
        val s = 3.5.dp.toPx()
        for ((x, y) in listOf(l to t, r to t, l to b, r to b)) {
            drawLine(ink, Offset(x, y), Offset(x + if (x == l) k else -k, y), s, StrokeCap.Round)
            drawLine(ink, Offset(x, y), Offset(x, y + if (y == t) k else -k), s, StrokeCap.Round)
        }
        drawLine(coral.copy(alpha = 0.25f), Offset(l, h * 0.56f), Offset(r, h * 0.56f), 12.dp.toPx(), StrokeCap.Round)
        drawLine(coral, Offset(l, h * 0.56f), Offset(r, h * 0.56f), 3.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Bam.Muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
