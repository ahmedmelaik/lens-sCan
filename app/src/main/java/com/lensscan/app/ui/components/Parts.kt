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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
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
import com.lensscan.app.ui.theme.Tint
import com.lensscan.app.ui.tr

/** One of several choices, or a small key. */
@Composable
fun Chip(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Key(onClick, tone = if (selected) (if (LocalOnGlass.current) Tone.GO else Tone.PICKED) else if (LocalOnGlass.current) Tone.ON_GLASS else Tone.KEY, chosen = selected) {
        Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A wide key. The green one is the screen's main action. */
@Composable
fun PillButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, dark: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Key(onClick, modifier, if (dark) Tone.GO else if (LocalOnGlass.current) Tone.ON_GLASS else Tone.KEY, depth = 4.dp, enabled = !busy) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp) else if (icon != null) Icon(icon, null, Modifier.size(22.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The glass at the top of a screen, up to the phone's own clock: the way back, a title and what else can be done. */
@Composable
fun TopRow(title: String, subtitle: String? = null, onBack: () -> Unit, onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = Glass(Modifier.fillMaxWidth()) {
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, tr("رجوع", "Back"), onClick = onBack)
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier).padding(horizontal = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, Modifier.padding(top = 3.dp), color = Tint.OnGlassMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** Lets a row reach the screen edges inside a parent that has [h] side padding. */
fun Modifier.bleed(h: Dp) = layout { measurable, c ->
    val extra = h.roundToPx()
    val p = measurable.measure(c.copy(minWidth = c.maxWidth + extra * 2, maxWidth = c.maxWidth + extra * 2))
    layout(c.maxWidth, p.height) { p.place(-extra, 0) }
}

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onChange: (String) -> Unit) {
    val glass = LocalOnGlass.current
    val quiet = if (glass) Tint.OnGlassMuted else Tint.Muted
    Row(modifier.fillMaxWidth().clip(KeyShape).background(if (glass) Tone.ON_GLASS.colors.face else Tint.Dent.copy(alpha = 0.55f)).heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = quiet, modifier = Modifier.padding(end = 10.dp).size(20.dp))
        BasicTextField(
            value, onChange, Modifier.weight(1f), singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (glass) Tint.OnGlass else Tint.Ink), cursorBrush = SolidColor(if (glass) Tint.Glow else Tint.GreenText),
        ) { inner ->
            // Inside the field, so that a screen reader says what belongs here.
            Box {
                if (value.isEmpty()) Text(hint, color = quiet, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        }
    }
}

/** A plate that holds rows of settings. */
@Composable
fun Board(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tint.Key), content = content)

/** One row on a [Board]: what it is, what is chosen now, and the list to choose from. */
@Composable
fun <T> ChoiceRow(name: String, now: T, all: List<Pair<T, String>>, first: Boolean = false, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    BoardRow(name, all.firstOrNull { it.first == now }?.second.orEmpty(), first, { open = true }) {
        DropdownMenu(open, { open = false }) {
            for ((v, text) in all) DropdownMenuItem(
                { Text(text, style = MaterialTheme.typography.bodyLarge) }, { open = false; onPick(v) }, Modifier.semantics { selected = v == now },
                trailingIcon = if (v == now) { { Icon(Icons.Rounded.Check, null, tint = Tint.GreenText) } } else null,
            )
        }
    }
}

@Composable
fun BoardRow(name: String, value: String, first: Boolean = false, onClick: () -> Unit, menu: @Composable () -> Unit = {}) {
    if (!first) Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Tint.Line))
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(name, color = Tint.Ink, style = MaterialTheme.typography.bodyLarge)
        // The list opens under the value.
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f, false), color = Tint.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(22.dp), Tint.Muted)
            }
            Box(Modifier.align(Alignment.BottomEnd)) { menu() }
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
            drawLine(Color(0xFFD9DEDC), Offset(size.width * (if (i == 0) 0.45f else 0.14f), y), Offset(size.width * (if (i == 7) 0.5f else 0.86f), y), s, StrokeCap.Round, alpha = a.value)
        }
    }
}

/** The finished page, the shape of one while the first is being made, or a quiet wheel over the old one. */
@Composable
fun PagePicture(page: Page?, modifier: Modifier = Modifier, radius: Dp = 3.dp, scale: ContentScale = ContentScale.Crop) {
    // On a tablet or a phone held sideways the small copy would look soft.
    var large by remember { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(radius)).background(Color.White).onSizeChanged { large = maxOf(it.width, it.height) > Store.THUMB * 1.3f }, contentAlignment = Alignment.Center) {
        val f = page?.let { if (large) Store.out(it) else Store.thumb(it) }
        if (f != null) AsyncImage(f, null, Modifier.fillMaxSize(), contentScale = scale, alignment = Alignment.TopCenter)
        if (page != null && Store.broken(page)) Icon(Icons.Rounded.BrokenImage, tr("تعذّر تجهيز الصفحة", "The page could not be made"), Modifier.size(26.dp), Tint.Green)
        else if (page != null && f == null) Lines()
        else if (page != null && !page.ready) CircularProgressIndicator(Modifier.size(26.dp), color = Tint.Green, strokeWidth = 2.5.dp)
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = if (LocalOnGlass.current) Tint.OnGlassMuted else Tint.Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
