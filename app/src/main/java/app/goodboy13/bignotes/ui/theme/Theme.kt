package app.goodboy13.bignotes.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.R

data class ThemeConfig(
    val isDark: Boolean = false
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * Alabaster & Charcoal — UI Design Baseline v1.0 Color Palette.
 * Strictly warm stone/charcoal ramp with zero cold blue-grays.
 */
@Immutable
data class AcPalette(
    val isDark: Boolean,
    val surface0: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val surface4: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val hairline: Color,
    val dot: Color,
    val accent: Color,
    val accentHover: Color,
    val onAccent: Color,
    val accentHalo: Color,
    val danger: Color,
    val dangerSoft: Color,
    val shadowLift: Color,
    val pigment1: Color,
    val pigment2: Color,
    val pigment3: Color,
    val pigment4: Color
) {
    val studioPigments: List<Color>
        get() = listOf(pigment1, pigment2, pigment3, pigment4)
}

/** Alabaster Stone (Default Light Mode) — (v1.0) */
val AlabasterStonePalette = AcPalette(
    isDark = false,
    surface0 = Color(0xFFFAF9F6),
    surface1 = Color(0xFFF3F1EC),
    surface2 = Color(0xFFECE9E2),
    surface3 = Color(0xFFE4E0D8),
    surface4 = Color(0xFFDBD7CE),
    ink = Color(0xFF1A1918),
    inkMuted = Color(0xFF5C5953),
    inkSubtle = Color(0xFF78746C),
    hairline = Color(0xFFDBD7CE),
    dot = Color(0xFFD1CCC1),
    accent = Color(0xFF0A66C2),
    accentHover = Color(0xFF0856A3),
    onAccent = Color(0xFFFFFFFF),
    accentHalo = Color(0x3D0A66C2), // rgba(10, 102, 194, 0.24)
    danger = Color(0xFFB42318),
    dangerSoft = Color(0x24B42318), // rgba(180, 35, 24, 0.14)
    shadowLift = Color(0x1F1A1918), // rgba(26, 25, 24, 0.12)
    pigment1 = Color(0xFF0A66C2),   // Cobalt
    pigment2 = Color(0xFF3D7A5A),   // Mineral Sage
    pigment3 = Color(0xFFC27A2C),   // Raw Ochre
    pigment4 = Color(0xFF8A4F4F)    // Burnt Umber
)

/** Warm Charcoal (Dark Mode) — (v1.0) */
val WarmCharcoalPalette = AcPalette(
    isDark = true,
    surface0 = Color(0xFF141413),
    surface1 = Color(0xFF1B1A18),
    surface2 = Color(0xFF22211E),
    surface3 = Color(0xFF292724),
    surface4 = Color(0xFF302E2A),
    ink = Color(0xFFF4F2EC),
    inkMuted = Color(0xFFB8B3A9),
    inkSubtle = Color(0xFF8C877E),
    hairline = Color(0xFF302E2A),
    dot = Color(0xFF383530),
    accent = Color(0xFF2574D4),
    accentHover = Color(0xFF3381DE),
    onAccent = Color(0xFFFFFFFF),
    accentHalo = Color(0x522574D4), // rgba(37, 116, 212, 0.32)
    danger = Color(0xFFE05246),
    dangerSoft = Color(0x33E05246), // rgba(224, 82, 70, 0.20)
    shadowLift = Color(0x6B000000), // rgba(0, 0, 0, 0.42)
    pigment1 = Color(0xFF2574D4),   // Studio Blue
    pigment2 = Color(0xFF5BA37C),   // Mineral Sage
    pigment3 = Color(0xFFDC9849),   // Raw Ochre
    pigment4 = Color(0xFFC2736D)    // Terracotta Umber
)

val LocalAcPalette = staticCompositionLocalOf { AlabasterStonePalette }

/** Concentric Geometry & Scale Constants — (v1.0) */
object AcTokens {
    val RadiusOuter: Dp = 6.dp
    val PadContainer: Dp = 4.dp
    val RadiusInner: Dp = 2.dp
    val HairlineWidth: Dp = 1.dp

    val ShapeOuter = RoundedCornerShape(RadiusOuter)
    val ShapeInner = RoundedCornerShape(RadiusInner)

    val ControlHeightDesktop: Dp = 36.dp
    val ControlHeightTouch: Dp = 44.dp
    val HeaderHeight: Dp = 44.dp
    val StatusBarHeight: Dp = 26.dp

    val HoldSweepMs: Int = 450
    val OverlayElevation: Dp = 6.dp
}

@Composable
fun acControlHeight(): Dp {
    // Android tablets/phones are primarily coarse-pointer touch/stylus surfaces;
    // keep >= 44dp minimum interactive target height on compact/touch devices.
    val config = LocalConfiguration.current
    val isTouchDevice = config.touchscreen != android.content.res.Configuration.TOUCHSCREEN_NOTOUCH
    return if (isTouchDevice) AcTokens.ControlHeightTouch else AcTokens.ControlHeightDesktop
}

/** Bundled offline variable fonts: Space Grotesk (Heading), Inter (Body), JetBrains Mono (Mono) */
@OptIn(ExperimentalTextApi::class)
object AcFonts {
    val Heading = FontFamily(
        Font(
            resId = R.font.space_grotesk,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))
        ),
        Font(
            resId = R.font.space_grotesk,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))
        ),
        Font(
            resId = R.font.space_grotesk,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))
        ),
        Font(
            resId = R.font.space_grotesk,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))
        )
    )

    val Body = FontFamily(
        Font(
            resId = R.font.inter,
            weight = FontWeight.Light,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(300))
        ),
        Font(
            resId = R.font.inter,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))
        ),
        Font(
            resId = R.font.inter,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))
        ),
        Font(
            resId = R.font.inter,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))
        ),
        Font(
            resId = R.font.inter,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))
        )
    )

    val Mono = FontFamily(
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Medium,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))
        )
    )
}

/** Semantic Alabaster & Charcoal Text Styles */
object AcType {
    val sectionLabel = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.06.em
    )

    val railMicroLabel = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 9.5.sp,
        lineHeight = 11.sp,
        letterSpacing = 0.06.em
    )

    val monoReadout = TextStyle(
        fontFamily = AcFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )

    val monoTelemetry = TextStyle(
        fontFamily = AcFonts.Mono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.04.em,
        fontFeatureSettings = "tnum"
    )

    val keycap = TextStyle(
        fontFamily = AcFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontFeatureSettings = "tnum"
    )

    val toast = TextStyle(
        fontFamily = AcFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.03.em,
        fontFeatureSettings = "tnum"
    )
}

private fun AcPalette.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = surface3,
        onPrimaryContainer = ink,
        secondary = pigment2,
        onSecondary = onAccent,
        secondaryContainer = surface2,
        onSecondaryContainer = ink,
        tertiary = pigment3,
        onTertiary = onAccent,
        error = danger,
        onError = onAccent,
        errorContainer = dangerSoft,
        onErrorContainer = danger,
        background = surface0,
        onBackground = ink,
        surface = surface1,
        onSurface = ink,
        surfaceVariant = surface2,
        onSurfaceVariant = inkMuted,
        outline = hairline,
        outlineVariant = surface3,
        inverseSurface = ink,
        inverseOnSurface = surface0,
        surfaceContainerLowest = surface0,
        surfaceContainerLow = surface1,
        surfaceContainer = surface2,
        surfaceContainerHigh = surface3,
        surfaceContainerHighest = surface4
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = surface3,
        onPrimaryContainer = ink,
        secondary = pigment2,
        onSecondary = onAccent,
        secondaryContainer = surface2,
        onSecondaryContainer = ink,
        tertiary = pigment3,
        onTertiary = onAccent,
        error = danger,
        onError = onAccent,
        errorContainer = dangerSoft,
        onErrorContainer = danger,
        background = surface0,
        onBackground = ink,
        surface = surface1,
        onSurface = ink,
        surfaceVariant = surface2,
        onSurfaceVariant = inkMuted,
        outline = hairline,
        outlineVariant = surface3,
        inverseSurface = ink,
        inverseOnSurface = surface0,
        surfaceContainerLowest = surface0,
        surfaceContainerLow = surface1,
        surfaceContainer = surface2,
        surfaceContainerHigh = surface3,
        surfaceContainerHighest = surface4
    )
}

private val AcTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.02).em
    ),
    displayMedium = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.02).em
    ),
    displaySmall = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.015).em
    ),
    headlineLarge = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.015).em
    ),
    headlineMedium = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.01).em
    ),
    headlineSmall = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.01).em
    ),
    titleLarge = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.015).em
    ),
    titleMedium = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.01).em
    ),
    titleSmall = TextStyle(
        fontFamily = AcFonts.Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.005).em
    ),
    bodyLarge = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.01.em
    ),
    labelMedium = TextStyle(
        fontFamily = AcFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.02.em
    ),
    labelSmall = TextStyle(
        fontFamily = AcFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

private val AcShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(6.dp)
)

fun getThemePalette(config: ThemeConfig): AcPalette =
    if (config.isDark) WarmCharcoalPalette else AlabasterStonePalette

fun getThemeColorScheme(config: ThemeConfig): ColorScheme =
    getThemePalette(config).toMaterialColorScheme()

@Composable
fun BigNotesTheme(
    themeConfig: ThemeConfig,
    content: @Composable () -> Unit
) {
    val palette = getThemePalette(themeConfig)
    val colorScheme = palette.toMaterialColorScheme()

    CompositionLocalProvider(
        LocalIsDarkTheme provides themeConfig.isDark,
        LocalAcPalette provides palette
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AcTypography,
            shapes = AcShapes
        ) {
            ProvideTextStyle(value = AcTypography.bodyMedium.copy(color = palette.ink)) {
                content()
            }
        }
    }
}

object AcTheme {
    val palette: AcPalette
        @Composable
        get() = LocalAcPalette.current
}
