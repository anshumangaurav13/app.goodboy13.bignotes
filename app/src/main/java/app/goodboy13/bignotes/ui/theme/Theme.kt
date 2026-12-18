package app.goodboy13.bignotes.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.R

data class ThemeConfig(
    val isDark: Boolean = false
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

@OptIn(ExperimentalTextApi::class)
val InterTightFontFamily = FontFamily(
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Light,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(300))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.inter_tight,
        weight = FontWeight.ExtraBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(800))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.inter_tight_italic,
        weight = FontWeight.SemiBold,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    )
)

/**
 * Pure Apple iOS 18 / iPadOS 18 System Color Tokens.
 */
object AppleColors {
    // System Accent & Semantic Colors
    val SystemBlueLight = Color(0xFF007AFF)
    val SystemBlueDark = Color(0xFF0A84FF)

    val SystemIndigoLight = Color(0xFF5856D6)
    val SystemIndigoDark = Color(0xFF5E5CE6)

    val SystemGreenLight = Color(0xFF34C759)
    val SystemGreenDark = Color(0xFF30D158)

    val SystemOrangeLight = Color(0xFFFF9500)
    val SystemOrangeDark = Color(0xFFFF9F0A)

    val SystemRedLight = Color(0xFFFF3B30)
    val SystemRedDark = Color(0xFFFF453A)

    val SystemYellowLight = Color(0xFFFFCC00)
    val SystemYellowDark = Color(0xFFFFD60A)

    val SystemTealLight = Color(0xFF30B0C7)
    val SystemTealDark = Color(0xFF40C8E0)

    // Grouped Backgrounds
    val GroupedBgLight = Color(0xFFF2F2F7)
    val GroupedBgDark = Color(0xFF000000)

    val SecondaryGroupedBgLight = Color(0xFFFFFFFF)
    val SecondaryGroupedBgDark = Color(0xFF1C1C1E)

    val TertiaryGroupedBgLight = Color(0xFFE5E5EA)
    val TertiaryGroupedBgDark = Color(0xFF2C2C2E)

    val FillTertiaryLight = Color(0x1E767680) // 12% iOS search/segmented track
    val FillTertiaryDark = Color(0x3D767680)  // 24% iOS dark search/segmented track

    fun systemBlue(isDark: Boolean) = if (isDark) SystemBlueDark else SystemBlueLight
    fun systemGreen(isDark: Boolean) = if (isDark) SystemGreenDark else SystemGreenLight
    fun systemRed(isDark: Boolean) = if (isDark) SystemRedDark else SystemRedLight
    fun systemOrange(isDark: Boolean) = if (isDark) SystemOrangeDark else SystemOrangeLight
    fun groupedBackground(isDark: Boolean) = if (isDark) GroupedBgDark else GroupedBgLight
    fun secondaryGroupedBackground(isDark: Boolean) = if (isDark) SecondaryGroupedBgDark else SecondaryGroupedBgLight
    fun tertiaryGroupedBackground(isDark: Boolean) = if (isDark) TertiaryGroupedBgDark else TertiaryGroupedBgLight
    fun fillTertiary(isDark: Boolean) = if (isDark) FillTertiaryDark else FillTertiaryLight
    fun separator(isDark: Boolean) = if (isDark) Color(0xFF545458).copy(alpha = 0.36f) else Color(0xFF3C3C43).copy(alpha = 0.15f)
}

private val AppleDarkColorScheme = darkColorScheme(
    primary = AppleColors.SystemBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A3058),
    onPrimaryContainer = Color(0xFF70B8FF),
    secondary = AppleColors.SystemIndigoDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF28275E),
    onSecondaryContainer = Color(0xFFB3B2FF),
    tertiary = AppleColors.SystemGreenDark,
    onTertiary = Color.White,
    error = AppleColors.SystemRedDark,
    onError = Color.White,
    background = AppleColors.GroupedBgDark,
    surface = AppleColors.SecondaryGroupedBgDark,
    surfaceVariant = AppleColors.TertiaryGroupedBgDark,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFF98989D),
    outline = Color(0xFF38383A),
    outlineVariant = Color(0xFF2C2C2E),
    inverseSurface = Color(0xFF2C2C2E),
    inverseOnSurface = Color.White
)

private val AppleLightColorScheme = lightColorScheme(
    primary = AppleColors.SystemBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF0051B3),
    secondary = AppleColors.SystemIndigoLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5E5FF),
    onSecondaryContainer = Color(0xFF3634A3),
    tertiary = AppleColors.SystemGreenLight,
    onTertiary = Color.White,
    error = AppleColors.SystemRedLight,
    onError = Color.White,
    background = AppleColors.GroupedBgLight,
    surface = AppleColors.SecondaryGroupedBgLight,
    surfaceVariant = AppleColors.GroupedBgLight,
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE5E5EA),
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White
)

private val DefaultTypography = Typography()

private val AppleTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = InterTightFontFamily),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = InterTightFontFamily),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = InterTightFontFamily),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = InterTightFontFamily, fontWeight = FontWeight.Bold),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = InterTightFontFamily, fontWeight = FontWeight.Bold),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = InterTightFontFamily, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = InterTightFontFamily),
    bodyMedium = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.15).sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.08).sp
    ),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = InterTightFontFamily, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InterTightFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.05.sp
    )
)

fun getThemeColorScheme(config: ThemeConfig): ColorScheme {
    return if (config.isDark) AppleDarkColorScheme else AppleLightColorScheme
}

@Composable
fun BigNotesTheme(
    themeConfig: ThemeConfig,
    content: @Composable () -> Unit
) {
    val colorScheme = getThemeColorScheme(themeConfig)

    CompositionLocalProvider(LocalIsDarkTheme provides themeConfig.isDark) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppleTypography
        ) {
            ProvideTextStyle(value = AppleTypography.bodyMedium) {
                content()
            }
        }
    }
}
