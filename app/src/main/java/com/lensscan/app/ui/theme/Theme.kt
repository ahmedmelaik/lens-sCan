package com.lensscan.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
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
import com.lensscan.app.ui.AppLang

data class Palette(
    val cream: Color, val creamDeep: Color, val paper: Color, val forest: Color, val forestSoft: Color, val forestTint: Color,
    val coral: Color, val coralSoft: Color, val ink: Color, val muted: Color, val stroke: Color, val glass: Color, val dark: Boolean,
)

/** The two looks the user can switch between in Settings. */
enum class AppStyle {
    /** Same colour as the page, lifted by two soft shadows; coral accents; the ball hops along the bottom bar. */
    SOFT,

    /** Flat matte surfaces with black accents; a pill slides inside the bottom bar. */
    MATTE,

    /** «فجر»: a night sky in violet with stars and an orange glow; glass surfaces, the chosen one glows. Always dark. */
    AURORA,

    /** «لوتس»: a teal night with soft lights, waves and a flowering branch; frosted glass and pastel colours. Always dark. */
    LOTUS,
    ;

    /** Glass styles draw a picture behind every screen and ignore the light/dark switch. */
    val glass: Boolean get() = this == AURORA || this == LOTUS
}

val LightPalette = Palette(
    cream = Color(0xFFF1EDE6), creamDeep = Color(0xFFE6E0D5), paper = Color(0xFFF1EDE6), forest = Color(0xFF1F2321),
    forestSoft = Color(0xFF3A423D), forestTint = Color(0xFFE6E0D5), coral = Color(0xFFE8714F), coralSoft = Color(0xFFF8DDD2),
    ink = Color(0xFF232B27), muted = Color(0xFF7C827A), stroke = Color(0xFFE0D9CC), glass = Color(0xFFF1EDE6), dark = false,
)

val DarkPalette = Palette(
    cream = Color(0xFF1D2320), creamDeep = Color(0xFF2A322E), paper = Color(0xFF1D2320), forest = Color(0xFF2E3733),
    forestSoft = Color(0xFF46524C), forestTint = Color(0xFF2A322E), coral = Color(0xFFF07F5F), coralSoft = Color(0xFF43302A),
    ink = Color(0xFFECE6DC), muted = Color(0xFF98A198), stroke = Color(0xFF333C37), glass = Color(0xFF1D2320), dark = true,
)

private val MatteLight = LightPalette.copy(paper = Color(0xFFF9F6F1), glass = Color(0xFFF9F6F1))
private val MatteDark = DarkPalette.copy(
    cream = Color(0xFF121513), creamDeep = Color(0xFF262C29), paper = Color(0xFF1B201D), glass = Color(0xFF1B201D), forestTint = Color(0xFF262C29),
)

val AuroraPalette = Palette(
    cream = Color(0xFF0D0B20), creamDeep = Color(0xFF221C44), paper = Color(0xFF18143A), forest = Color(0xFF2B2356),
    forestSoft = Color(0xFF3C3370), forestTint = Color(0xFF221C44), coral = Color(0xFFFF9D4D), coralSoft = Color(0xFF3A2A3A),
    ink = Color(0xFFF3EEFC), muted = Color(0xFFB2A9CC), stroke = Color(0xFF2F2858), glass = Color(0xFF18143A), dark = true,
)

val LotusPalette = Palette(
    cream = Color(0xFF08151C), creamDeep = Color(0xFF163640), paper = Color(0xFF0F252C), forest = Color(0xFF1D4A4F),
    forestSoft = Color(0xFF2B5F63), forestTint = Color(0xFF163640), coral = Color(0xFF6CD3C1), coralSoft = Color(0xFF1E3D40),
    ink = Color(0xFFEAF6F3), muted = Color(0xFF9DB9B5), stroke = Color(0xFF1F3F47), glass = Color(0xFF0F252C), dark = true,
)

fun paletteFor(style: AppStyle, dark: Boolean): Palette = when (style) {
    AppStyle.SOFT -> if (dark) DarkPalette else LightPalette
    AppStyle.MATTE -> if (dark) MatteDark else MatteLight
    AppStyle.AURORA -> AuroraPalette
    AppStyle.LOTUS -> LotusPalette
}

/** Palette taken from the reference design: warm cream, deep forest green, coral accents. Switches for dark mode. */
object Bam {
    var palette by mutableStateOf(LightPalette)
    var style by mutableStateOf(AppStyle.SOFT)
    val Cream get() = palette.cream
    val CreamDeep get() = palette.creamDeep
    val Paper get() = palette.paper
    val Forest get() = palette.forest
    val ForestSoft get() = palette.forestSoft
    val ForestTint get() = palette.forestTint
    val Coral get() = palette.coral
    val CoralSoft get() = palette.coralSoft
    val Ink get() = palette.ink
    val Muted get() = palette.muted
    val Stroke get() = palette.stroke
    val Glass get() = palette.glass
    /** Text/icons drawn on the dark green surfaces, same in both modes. */
    val OnDark = Color(0xFFF4EFE7)
    /** Strong "ink capsule" accent from the new design: near-black in light mode, cream in dark mode. */
    val Accent get() = if (palette.dark) OnDark else Color(0xFF1B1F1C)
    val OnAccent get() = if (palette.dark) Color(0xFF1B1F1C) else Color.White

    /** Behind whole screens: see-through in the glass styles so their picture shows. */
    val Page get() = if (style.glass) Color.Transparent else palette.cream

    /** The greeting on the home screen. */
    val Greeting get() = when (style) {
        AppStyle.AURORA -> Color(0xFFFFB070)
        AppStyle.LOTUS -> Color(0xFF9FF3E0)
        else -> if (palette.dark) Color(0xFFF2876A) else Color(0xFFC9512F)
    }
}

@OptIn(ExperimentalTextApi::class)
private fun kufi(w: Int) = Font(
    R.font.noto_kufi_arabic, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** User's favourite fonts: Noto Kufi Arabic for Arabic, Ubuntu for English. */
val KufiFamily = FontFamily(kufi(300), kufi(400), kufi(500), kufi(600), kufi(700))
val UbuntuFamily = FontFamily(
    Font(R.font.ubuntu_regular, FontWeight.Normal),
    Font(R.font.ubuntu_medium, FontWeight.Medium),
    Font(R.font.ubuntu_medium, FontWeight.SemiBold),
    Font(R.font.ubuntu_bold, FontWeight.Bold),
)

/** Kept for call sites that want the "display" family; follows the UI language. */
var SerifDisplay: FontFamily = KufiFamily
    private set

private fun typography(f: FontFamily, ar: Boolean): Typography {
    // Kufi has tall Arabic glyphs, so give it a little more line height.
    val lh = if (ar) 1.12f else 1f
    return Typography(
        displaySmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = (42 * lh).sp),
        headlineMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = (36 * lh).sp),
        headlineSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = (30 * lh).sp),
        titleLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = (27 * lh).sp),
        titleMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = (23 * lh).sp),
        titleSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = (20 * lh).sp),
        bodyLarge = TextStyle(fontFamily = f, fontSize = 15.sp, lineHeight = (24 * lh).sp),
        bodyMedium = TextStyle(fontFamily = f, fontSize = 13.sp, lineHeight = (21 * lh).sp),
        bodySmall = TextStyle(fontFamily = f, fontSize = 11.sp, lineHeight = (17 * lh).sp),
        labelLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = (19 * lh).sp),
        labelMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = (17 * lh).sp),
        labelSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = (15 * lh).sp),
    )
}

@Composable
fun LensScanTheme(lang: AppLang = AppLang.AR, dark: Boolean = false, style: AppStyle = AppStyle.SOFT, content: @Composable () -> Unit) {
    @Suppress("NAME_SHADOWING") val dark = dark || style.glass
    Bam.palette = paletteFor(style, dark)
    Bam.style = style
    val family = if (lang == AppLang.AR) KufiFamily else UbuntuFamily
    SerifDisplay = family
    MaterialTheme(
        colorScheme = (if (dark) androidx.compose.material3.darkColorScheme() else lightColorScheme()).copy(
            primary = if (dark) Bam.OnDark else Bam.Forest,
            onPrimary = if (dark) Bam.Forest else Bam.OnDark,
            primaryContainer = Bam.ForestTint,
            onPrimaryContainer = Bam.Forest,
            secondary = Bam.Coral,
            onSecondary = Color.White,
            secondaryContainer = Bam.CoralSoft,
            onSecondaryContainer = Bam.Ink,
            background = Bam.Cream,
            onBackground = Bam.Ink,
            surface = Bam.Paper,
            onSurface = Bam.Ink,
            surfaceVariant = Bam.CreamDeep,
            onSurfaceVariant = Bam.Muted,
            surfaceContainer = Bam.Paper,
            surfaceContainerHigh = Bam.Paper,
            surfaceContainerHighest = Bam.CreamDeep,
            surfaceContainerLow = Bam.Paper,
            outline = Bam.Stroke,
            outlineVariant = Bam.Stroke,
        ),
        typography = typography(family, lang == AppLang.AR),
        content = content,
    )
}
