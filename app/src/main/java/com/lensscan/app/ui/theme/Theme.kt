package com.lensscan.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lensscan.app.R

/** The parts of a copying machine: its body, the panel with the keys, the keys and their lower edge. */
data class Palette(
    val ground: Color, val panel: Color, val rim: Color, val key: Color, val edge: Color, val dent: Color,
    val ink: Color, val muted: Color, val line: Color, val greenText: Color, val picked: Color, val pickedEdge: Color, val dark: Boolean,
)

private val Day = Palette(
    ground = Color(0xFFD3D7D6), panel = Color(0xFFC4CAC8), rim = Color(0xFFE9EDEC), key = Color(0xFFEEF1F0), edge = Color(0xFFA0A8A6), dent = Color(0xFFB2BAB8),
    ink = Color(0xFF17201F), muted = Color(0xFF46514F), line = Color(0xFFC3CAC8), greenText = Color(0xFF00693D), picked = Color(0xFF2B3637), pickedEdge = Color(0xFF0C1213), dark = false,
)

/** The same machine in a room with the lights off. */
private val Night = Palette(
    ground = Color(0xFF1D2625), panel = Color(0xFF263130), rim = Color(0xFF3A4745), key = Color(0xFF364240), edge = Color(0xFF111817), dent = Color(0xFF182120),
    ink = Color(0xFFE9F3F1), muted = Color(0xFFAEBDBA), line = Color(0xFF44524F), greenText = Color(0xFF5DE6A9), picked = Color(0xFFE3EBE9), pickedEdge = Color(0xFF8E9A97), dark = true,
)

object Tint {
    private var now by mutableStateOf(Day)

    fun use(dark: Boolean) { now = if (dark) Night else Day }

    val dark get() = now.dark
    val Ground get() = now.ground
    val Panel get() = now.panel

    /** The light upper edge of the panel. */
    val Rim get() = now.rim
    val Key get() = now.key
    val Edge get() = now.edge

    /** A groove that keys lie in. */
    val Dent get() = now.dent
    val Ink get() = now.ink
    val Muted get() = now.muted
    val Line get() = now.line
    val Picked get() = now.picked
    val PickedEdge get() = now.pickedEdge

    /** Green writing on the keys; [Green] itself is too light for that. */
    val GreenText get() = now.greenText

    /** The start button and everything that is switched on. White can be read on it. */
    val Green = Color(0xFF008A50)
    val GreenEdge = Color(0xFF005C35)

    /** The glass a sheet is laid on. The same by day and night. */
    val Glass = Color(0xFF101A1C)
    val OnGlass = Color(0xFFE9F3F1)
    val OnGlassMuted = Color(0xFFA9BAB7)

    /** Green that shines on the glass. */
    val Glow = Color(0xFF2FD48F)

    /** The scanner's light. */
    val Beam = Color(0xFF8DFFD4)

    /** The small display that says what happened. */
    val Lcd = Color(0xFF0B2A20)
    val OnLcd = Color(0xFF7DFFC8)
}

@OptIn(ExperimentalTextApi::class)
private fun alexandria(w: Int) = Font(R.font.alexandria, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

/** One family for Arabic and English, in two weights and four sizes. */
private val Alexandria = FontFamily(alexandria(400), alexandria(600))

private fun style(size: Int, line: Int, strong: Boolean) = TextStyle(fontFamily = Alexandria, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, fontSize = size.sp, lineHeight = line.sp)

private val Letters = Typography(
    displaySmall = style(28, 40, true), headlineMedium = style(28, 40, true), headlineSmall = style(18, 28, true),
    titleLarge = style(18, 28, true), titleMedium = style(15, 24, true), titleSmall = style(13, 20, true),
    bodyLarge = style(15, 25, false), bodyMedium = style(15, 24, false), bodySmall = style(13, 21, false),
    labelLarge = style(15, 22, true), labelMedium = style(13, 18, true), labelSmall = style(13, 18, true),
)

@Composable
fun LensScanTheme(dark: Boolean, content: @Composable () -> Unit) {
    Tint.use(dark)
    MaterialTheme(
        colorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = Tint.GreenText, onPrimary = Tint.Key, primaryContainer = Tint.Panel, onPrimaryContainer = Tint.Ink,
            secondary = Tint.Green, onSecondary = Color.White, secondaryContainer = Tint.Panel, onSecondaryContainer = Tint.Ink,
            background = Tint.Ground, onBackground = Tint.Ink, surface = Tint.Ground, onSurface = Tint.Ink,
            surfaceVariant = Tint.Panel, onSurfaceVariant = Tint.Muted, surfaceContainer = Tint.Key, surfaceContainerHigh = Tint.Key,
            surfaceContainerHighest = Tint.Panel, surfaceContainerLow = Tint.Ground, outline = Tint.Line, outlineVariant = Tint.Line,
        ),
        typography = Letters,
        content = content,
    )
}
