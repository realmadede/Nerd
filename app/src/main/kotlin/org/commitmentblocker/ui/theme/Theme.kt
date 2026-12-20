package org.commitmentblocker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Nerd Design System — derived from the Unslop methodology (Damir Sokolovsky, CC-BY-4.0):
 * - World: Matte anodized graphite instrument (dark) / warm paper (light)
 * - Quiet neutral chrome, single restrained accent, hairline borders, zero neon glows
 * - Weights capped at 400-600, tabular figures, sentence case everywhere
 */
object NerdPalette {
    // Dark Graphite Ramp
    val GraphiteBg = Color(0xFF121214)
    val GraphiteSurface = Color(0xFF1B1B1E)
    val GraphiteElevated = Color(0xFF232327)
    val GraphiteHairline = Color(0x18FFFFFF)
    val GraphiteTextPrimary = Color(0xFFF2F2EE)
    val GraphiteTextSecondary = Color(0xFFA0A0A8)
    val GraphiteTextMuted = Color(0xFF6B6B73)
    val GraphiteAccent = Color(0xFFC8E055) // High-contrast instrument chartreuse (dark text on accent)

    // Light Warm Paper Ramp (inspired by reference image 2)
    val PaperBg = Color(0xFFF6F5F1)
    val PaperSurface = Color(0xFFFFFFFF)
    val PaperElevated = Color(0xFFECEAE3)
    val PaperHairline = Color(0x14161614)
    val PaperTextPrimary = Color(0xFF181816)
    val PaperTextSecondary = Color(0xFF5D5C57)
    val PaperTextMuted = Color(0xFF8C8B84)
    val PaperAccent = Color(0xFF8C6B14) // Warm ochre with >= 4.5:1 contrast on paper
    val PaperChartHighlight = Color(0xFFE7D793)

    // Restrained Semantic Colors
    val SemanticDangerDark = Color(0xFFE06C65)
    val SemanticDangerLight = Color(0xFFB33932)
    val SemanticSuccessDark = Color(0xFF7BC47F)
    val SemanticSuccessLight = Color(0xFF2D6A3E)
}

private val NerdDarkColors = darkColorScheme(
    primary = NerdPalette.GraphiteTextPrimary,       // Off-white primary button on dark
    onPrimary = NerdPalette.GraphiteBg,
    primaryContainer = NerdPalette.GraphiteElevated,
    onPrimaryContainer = NerdPalette.GraphiteTextPrimary,
    secondary = NerdPalette.GraphiteAccent,          // Single restrained accent for key moments
    onSecondary = NerdPalette.GraphiteBg,
    secondaryContainer = Color(0xFF262A1B),
    onSecondaryContainer = NerdPalette.GraphiteAccent,
    tertiary = NerdPalette.GraphiteTextSecondary,
    onTertiary = NerdPalette.GraphiteBg,
    error = NerdPalette.SemanticDangerDark,
    onError = NerdPalette.GraphiteBg,
    errorContainer = Color(0xFF331D1C),
    onErrorContainer = Color(0xFFF5B8B4),
    background = NerdPalette.GraphiteBg,
    onBackground = NerdPalette.GraphiteTextPrimary,
    surface = NerdPalette.GraphiteSurface,
    onSurface = NerdPalette.GraphiteTextPrimary,
    surfaceVariant = NerdPalette.GraphiteElevated,
    onSurfaceVariant = NerdPalette.GraphiteTextSecondary,
    outline = NerdPalette.GraphiteHairline,
    outlineVariant = NerdPalette.GraphiteHairline
)

private val NerdLightColors = lightColorScheme(
    primary = NerdPalette.PaperTextPrimary,
    onPrimary = NerdPalette.PaperSurface,
    primaryContainer = NerdPalette.PaperElevated,
    onPrimaryContainer = NerdPalette.PaperTextPrimary,
    secondary = NerdPalette.PaperAccent,
    onSecondary = Color.White,
    secondaryContainer = NerdPalette.PaperChartHighlight,
    onSecondaryContainer = NerdPalette.PaperTextPrimary,
    tertiary = NerdPalette.PaperTextSecondary,
    onTertiary = Color.White,
    error = NerdPalette.SemanticDangerLight,
    onError = Color.White,
    errorContainer = Color(0xFFF7E2E0),
    onErrorContainer = Color(0xFF5A1612),
    background = NerdPalette.PaperBg,
    onBackground = NerdPalette.PaperTextPrimary,
    surface = NerdPalette.PaperSurface,
    onSurface = NerdPalette.PaperTextPrimary,
    surfaceVariant = NerdPalette.PaperElevated,
    onSurfaceVariant = NerdPalette.PaperTextSecondary,
    outline = NerdPalette.PaperHairline,
    outlineVariant = NerdPalette.PaperHairline
)

private val NerdTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun CommitmentBlockerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) NerdDarkColors else NerdLightColors,
        typography = NerdTypography,
        content = content
    )
}
