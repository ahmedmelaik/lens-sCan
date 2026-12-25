package com.lensscan.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import android.os.Build
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import com.lensscan.app.ui.theme.AppStyle
import com.lensscan.app.ui.theme.paletteFor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lensscan.app.ui.theme.Bam

enum class Surface { RAISED, INSET, FLAT, FLOAT, GLASS, GLOW }

/** How one kind of button looks in the current style. */
class ToneLook(val bg: Color, val fg: Color, val surface: Surface = Surface.FLAT)

private val Black = Color(0xFF1F2321)
private val CreamText = Color(0xFFECE6DC)

/**
 * LIGHT: normal button, CARD: list row, SELECTED: chosen filter, INK: main action, HOT: play, DEEP: dark panel (both modes),
 * NIGHT: button on a dark panel, FLOAT: button over a book page, the rest are status tints.
 */
enum class Tone {
    LIGHT, CARD, SELECTED, INK, HOT, DEEP, NIGHT, FLOAT, CORAL, SUN;

    val colors: ToneLook get() = look(Bam.style, Bam.palette.dark)

    fun look(style: AppStyle, dark: Boolean): ToneLook {
        val p = paletteFor(style, dark)
        val text = if (dark) CreamText else Color(0xFF2D3832)
        val strong = if (dark) ToneLook(CreamText, Black) else ToneLook(Black, Color.White)
        val soft = style == AppStyle.SOFT
        if (style.glass) return glassLook(style, p)
        return when (this) {
            LIGHT -> if (soft) ToneLook(p.cream, text, Surface.RAISED) else ToneLook(p.creamDeep, text)
            CARD -> if (soft) ToneLook(p.cream, text, Surface.RAISED) else ToneLook(p.paper, text)
            SELECTED -> if (soft) ToneLook(p.cream, if (dark) Color(0xFFF2876A) else Color(0xFFC9512F), Surface.INSET) else strong
            INK -> strong
            HOT -> if (soft) ToneLook(p.cream, p.coral, Surface.RAISED) else strong
            DEEP -> ToneLook(if (dark) Color(0xFF2A312E) else Black, Color.White, Surface.FLOAT)
            NIGHT -> ToneLook(if (dark) Color(0xFF3A433F) else Color(0xFF343A37), CreamText)
            FLOAT -> ToneLook(if (dark) Color(0xFF2A312E) else Color(0xFFF9F6F1), text, Surface.FLOAT)
            CORAL -> ToneLook(Color(0xFFF8D3C6), Color(0xFF93341B))
            SUN -> ToneLook(Color(0xFFF3E3B4), Color(0xFF6E5210))
        }
    }
}

/** The glass styles: see-through panels with a light edge; the chosen one glows (Aurora) or takes a gradient (Lotus). */
private fun Tone.glassLook(style: AppStyle, p: com.lensscan.app.ui.theme.Palette): ToneLook {
    val aurora = style == AppStyle.AURORA
    val text = p.ink
    val night = if (aurora) Color(0xFF120E2A) else Color(0xFF06181C)
    return when (this) {
        Tone.LIGHT, Tone.CARD -> ToneLook(Color.White, text, Surface.GLASS)
        Tone.FLOAT -> ToneLook(p.paper, text, Surface.FLOAT)
        Tone.SELECTED -> ToneLook(p.coral, if (aurora) Color(0xFFFFC08A) else Color.White, Surface.GLOW)
        Tone.INK -> ToneLook(p.coral, night)
        Tone.HOT -> ToneLook(p.coral, p.coral, Surface.GLOW)
        Tone.DEEP -> ToneLook(if (aurora) Color(0xFF1E1846) else Color(0xFF0E2A31), Color.White, Surface.FLOAT)
        Tone.NIGHT -> ToneLook(if (aurora) Color(0xFF2C2560) else Color(0xFF1A3E46), text)
        Tone.CORAL -> ToneLook(if (aurora) Color(0xFF4A2F3A) else Color(0xFF1E4A47), if (aurora) Color(0xFFFFC08A) else Color(0xFF9FF3E0))
        Tone.SUN -> ToneLook(Color(0xFF4A3F22), Color(0xFFF3D98A))
    }
}

/** A frosted panel: faint white fill brighter at the top, a thin light edge and a soft dark shadow. */
private fun Modifier.glassy(shape: Shape, elevation: Dp) = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = outline.toPath()
    val fill = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.04f)))
    val edge = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f)))
    // No blurred shadow: on the dark pictures it hardly shows and it is costly to draw while scrolling.
    onDrawBehind {
        drawPath(path, fill)
        drawPath(path, edge, style = Stroke(1.dp.toPx()))
    }
}

/** The chosen panel: in Aurora an orange edge that glows; in Lotus a teal-to-violet fill. */
private fun Modifier.glowing(shape: Shape, accent: Color) = drawWithCache {
    val path = shape.createOutline(size, layoutDirection, this).toPath()
    val aurora = Bam.style == AppStyle.AURORA
    val glow = shadowPaint(Color.Transparent, accent.copy(alpha = 0.75f), 12.dp.toPx(), 0f).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.5.dp.toPx()
        color = accent.toArgb()
    }
    val fill = if (aurora) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(accent.copy(alpha = 0.26f), Color.White.copy(alpha = 0.04f)))
    else androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xCC2F7C78), Color(0xCC5A4B8F)))
    onDrawBehind {
        drawPath(path, fill)
        if (aurora) drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), glow) }
        else drawPath(path, Color(0x559FF3E0), style = Stroke(1.dp.toPx()))
    }
}

private fun shadowPaint(fill: Color, shadow: Color, blur: Float, d: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    color = fill.toArgb()
    setShadowLayer(blur, d, d, shadow.toArgb())
}

private fun Outline.toPath(): Path = when (this) {
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Generic -> path
}

/** Two shadows, light from the top left and dark to the bottom right, around a surface of the page colour. */
private fun Modifier.raised(shape: Shape, fill: Color, elevation: Dp, dark: Boolean) = drawWithCache {
    val path = shape.createOutline(size, layoutDirection, this).toPath().asAndroidPath()
    val d = elevation.toPx()
    val low = shadowPaint(fill, if (dark) Color(0xFF111512) else Color(0xFFD0C8BB), d * 2.1f, d)
    val high = shadowPaint(fill, if (dark) Color(0xFF29322D) else Color.White, d * 2f, -d)
    onDrawBehind {
        drawIntoCanvas {
            it.nativeCanvas.drawPath(path, low)
            it.nativeCanvas.drawPath(path, high)
        }
    }
}

/** Pressed-in look: the same two shadows falling inside the shape. */
private fun Modifier.inset(shape: Shape, fill: Color, dark: Boolean) = drawWithCache {
    val hole = shape.createOutline(size, layoutDirection, this).toPath()
    val m = 40.dp.toPx()
    val frame = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(-m, -m, size.width + m, size.height + m))
        addPath(hole)
    }.asAndroidPath()
    val d = 3.dp.toPx()
    val low = shadowPaint(fill, if (dark) Color(0xFF0F1310) else Color(0xFFCBC2B4), d * 2.2f, d)
    val high = shadowPaint(fill, if (dark) Color(0xFF2E3833) else Color.White, d * 2.2f, -d)
    onDrawBehind {
        clipPath(hole) {
            drawRect(fill)
            drawIntoCanvas {
                it.nativeCanvas.drawPath(frame, low)
                it.nativeCanvas.drawPath(frame, high)
            }
        }
    }
}

/** Background of every button, card and panel; follows the chosen [AppStyle]. */
fun Modifier.soft(tone: Tone, shape: Shape, elevation: Dp = 5.dp, style: AppStyle = Bam.style, dark: Boolean = Bam.palette.dark): Modifier {
    val c = tone.look(style, dark)
    // Shadow layers on shapes need Android 9; older phones get the normal system shadow.
    val layers = Build.VERSION.SDK_INT >= 28
    return when {
        c.surface == Surface.GLASS -> glassy(shape, elevation).clip(shape)
        c.surface == Surface.GLOW -> glowing(shape, c.bg).clip(shape)
        c.surface == Surface.RAISED && layers -> raised(shape, c.bg, elevation, dark).clip(shape)
        c.surface == Surface.INSET && layers -> inset(shape, c.bg, dark).clip(shape)
        c.surface == Surface.INSET -> clip(shape).background(Bam.CreamDeep)
        c.surface == Surface.FLAT -> clip(shape).background(c.bg)
        else -> shadow(elevation, shape, ambientColor = Color(0x804A3D28), spotColor = Color(0x804A3D28)).clip(shape).background(c.bg)
    }
}

@Composable
fun RoundButton(
    icon: ImageVector,
    label: String?,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.LIGHT,
    size: Dp = 42.dp,
    tint: Color = tone.colors.fg,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).soft(tone, CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.3f), modifier = Modifier.size(size * 0.5f)) }
}

/** Wide main button with a round knob at the start, like a switch. */
@Composable
fun SwipeCapsule(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val soft = Bam.style == AppStyle.SOFT
    val tone = if (soft) Tone.LIGHT else Tone.DEEP
    Row(
        modifier.fillMaxWidth().height(62.dp).soft(tone, RoundedCornerShape(50), 7.dp).clickable(role = Role.Button, onClick = onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).soft(if (soft) Tone.DEEP else Tone.NIGHT, CircleShape, 2.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        Text(
            text, color = tone.colors.fg, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 15.dp),
        )
        Box(Modifier.padding(end = 22.dp).size(22.dp, 3.dp).clip(CircleShape).background(if (soft) Bam.Coral else Color.White.copy(alpha = 0.45f)))
    }
}

/** Lets a row reach the screen edges inside a parent that has [h] side padding. */
fun Modifier.bleed(h: Dp) = layout { measurable, c ->
    val extra = h.roundToPx()
    val p = measurable.measure(c.copy(minWidth = c.maxWidth + extra * 2, maxWidth = c.maxWidth + extra * 2))
    layout(c.maxWidth, p.height) { p.place(-extra, 0) }
}

/** Title + subtitle on one side and round buttons on the other. */
@Composable
fun ScreenHeader(title: String, subtitle: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Bam.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }
}

/** Thin slider (0..1) with a small round thumb, used by the player and the page sliders. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, track: Color = Bam.Stroke, bar: Color = Bam.Coral) {
    Slider(
        value = value.coerceIn(0f, 1f), onValueChange = onChange, onValueChangeFinished = onDone, modifier = modifier,
        thumb = { Box(Modifier.size(18.dp).clip(CircleShape).background(bar)) },
        track = { st ->
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(track)) {
                Box(Modifier.fillMaxWidth(st.value.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(bar))
            }
        },
    )
}
