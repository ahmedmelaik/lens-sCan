package com.lensscan.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lensscan.app.ui.theme.Tint

/** True for everything that lies on the black glass. */
val LocalOnGlass = staticCompositionLocalOf { false }

/** How one kind of key looks. [edge] is its side, seen below it. */
class ToneLook(val face: Color, val fg: Color, val edge: Color?)

/** KEY: any key, PICKED: the chosen one of several, GO: the main action, GLASS: a dark plate, ON_GLASS: a key on the glass, SHEET: a dialog. */
enum class Tone {
    KEY, PICKED, GO, GLASS, ON_GLASS, SHEET;

    val colors: ToneLook
        get() = when (this) {
            KEY -> ToneLook(Tint.Key, Tint.Ink, Tint.Edge)
            PICKED -> ToneLook(Tint.Picked, Tint.Key, Tint.PickedEdge)
            GO -> ToneLook(Tint.Green, Color.White, Tint.GreenEdge)
            GLASS -> ToneLook(Tint.Glass, Tint.OnGlass, null)
            ON_GLASS -> ToneLook(Color(0xFF26353A), Tint.OnGlass, Color(0xFF050A0B))
            SHEET -> ToneLook(Tint.Ground, Tint.Ink, null)
        }
}

val KeyShape = RoundedCornerShape(14.dp)

/** Background of a key or plate. [down] keys are pressed: their side is gone. */
fun Modifier.plate(tone: Tone, shape: Shape, depth: Dp = 3.dp, down: Boolean = false): Modifier {
    val c = tone.colors
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind {
            if (c.edge != null && !down) translate(top = depth.toPx()) { drawOutline(outline, c.edge) }
            drawOutline(outline, c.face)
        }
    }.clip(shape)
}

/** A key that goes down under the finger. */
@Composable
fun Key(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = if (LocalOnGlass.current) Tone.ON_GLASS else Tone.KEY,
    shape: Shape = KeyShape,
    depth: Dp = 3.dp,
    enabled: Boolean = true,
    chosen: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    Box(
        // The room below is for the key's side.
        modifier.padding(bottom = depth).graphicsLayer { translationY = if (down) depth.toPx() else 0f }.plate(tone, shape, depth, down)
            .clickable(touch, null, enabled, role = Role.Button, onClick = onClick).then(if (chosen != null) Modifier.semantics { selected = chosen } else Modifier),
        contentAlignment = Alignment.Center,
    ) { CompositionLocalProvider(LocalContentColor provides tone.colors.fg.copy(alpha = if (enabled) 1f else 0.38f)) { content() } }
}

/** A key with a sign above its name. */
@Composable
fun NamedKey(icon: ImageVector, name: String, modifier: Modifier = Modifier, tone: Tone = Tone.KEY, chosen: Boolean? = null, onClick: () -> Unit) = Key(onClick, modifier, tone, chosen = chosen) {
    Column(Modifier.heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(24.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A key with a sign only. On the glass it is the sign alone. */
@Composable
fun RoundButton(
    icon: ImageVector,
    label: String?,
    modifier: Modifier = Modifier,
    tone: Tone? = null,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val named = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    if (tone == null && LocalOnGlass.current) Box(modifier.size(size).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).then(named), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Tint.OnGlass.copy(alpha = if (enabled) 1f else 0.38f), modifier = Modifier.size(24.dp))
    } else Key(onClick, modifier.then(named), tone ?: Tone.KEY, enabled = enabled) { Box(Modifier.size(size, size - 3.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) } }
}

/** The big round start button in its ring. */
@Composable
fun GoButton(icon: ImageVector, text: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ring = Tint.Dent
    Box(modifier.drawBehind { drawCircle(ring) }.padding(9.dp)) {
        Key(onClick, Modifier.semantics { contentDescription = label }, Tone.GO, CircleShape, 5.dp) {
            Column(Modifier.size(94.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(icon, null, Modifier.size(32.dp))
                Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
        }
    }
}

/** The black glass. What lies on it is light. */
@Composable
fun Glass(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(modifier.background(Tint.Glass)) {
    CompositionLocalProvider(LocalOnGlass provides true, LocalContentColor provides Tint.OnGlass) { content() }
}

/** The part of the machine with the keys, at the bottom of a screen. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val rim = Tint.Rim
    Column(modifier.fillMaxWidth().background(Tint.Panel).drawBehind { drawRect(rim, size = Size(size.width, 2.dp.toPx())) }.navigationBarsPadding().padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** A screen's glass or paper above its keys. Held sideways, the keys lie beside it instead. */
@Composable
fun Machine(modifier: Modifier = Modifier, keys: @Composable ColumnScope.() -> Unit, main: @Composable (Modifier) -> Unit) {
    if (LocalConfiguration.current.screenHeightDp < 520) Row(modifier) {
        main(Modifier.weight(1f).fillMaxHeight())
        Panel(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()), keys)
    } else Column(modifier) {
        main(Modifier.weight(1f).fillMaxWidth())
        Panel(content = keys)
    }
}

/** The scanner's light at [at] of the height: a glow that ends in a bright line. */
fun Modifier.beam(at: () -> Float): Modifier = drawBehind {
    val y = size.height * at()
    val tail = 72.dp.toPx()
    drawRect(
        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Tint.Beam.copy(alpha = 0f), Tint.Beam.copy(alpha = 0.33f), Color(0xFFEAFFF7)), y - tail, y),
        androidx.compose.ui.geometry.Offset(0f, y - tail), Size(size.width, tail), alpha = 0.9f,
    )
    drawRect(Color.White, androidx.compose.ui.geometry.Offset(0f, y), Size(size.width, 3.dp.toPx()))
}

/** A slider from 0 to 1 with a white knob. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, label: String? = null) {
    Slider(
        value = value.coerceIn(0f, 1f), onValueChange = onChange, onValueChangeFinished = onDone, modifier = if (label != null) modifier.semantics { contentDescription = label } else modifier,
        thumb = { Box(Modifier.size(26.dp).drawBehind { drawCircle(Color(0x55000000), center = center.copy(y = center.y + 2.dp.toPx())); drawCircle(Color.White) }) },
        track = { st ->
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Tint.Edge)) {
                Box(Modifier.fillMaxWidth(st.value.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(Tint.Green))
            }
        },
    )
}
