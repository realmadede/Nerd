package org.commitmentblocker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.commitmentblocker.R

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold)
)

val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_bold, FontWeight.Bold)
)

object NerdPalette {
    val ObsidianBg = Color(0xFF0E0E11)
    val GlassSurface = Color(0xFF1A1A20)
    val GlassElevated = Color(0xFF23232B)
    val GlassBorder = Color(0x28FFFFFF)
    val TextPrimary = Color(0xFFF5F5F2)
    val TextSecondary = Color(0xFFA7A7B2)
    val TextMuted = Color(0xFF6F6F7A)
    val LimeAccent = Color(0xFFD4EE46)       // Signature lime pill & indicator accent
    val IndigoGlassTint = Color(0xFF39428A)  // Focus card refractive glass depth
    val PlumGlassTint = Color(0xFF5D2A52)    // Shield/Hero card refractive depth
    val AmberGlassTint = Color(0xFF7B3C22)   // Warm glass accent card
    val Danger = Color(0xFFEF6C67)
    val Success = Color(0xFF7CE089)
}

private val NerdGlassColorScheme = darkColorScheme(
    primary = NerdPalette.TextPrimary,
    onPrimary = NerdPalette.ObsidianBg,
    primaryContainer = NerdPalette.GlassElevated,
    onPrimaryContainer = NerdPalette.TextPrimary,
    secondary = NerdPalette.LimeAccent,
    onSecondary = NerdPalette.ObsidianBg,
    secondaryContainer = Color(0xFF282D18),
    onSecondaryContainer = NerdPalette.LimeAccent,
    tertiary = NerdPalette.TextSecondary,
    onTertiary = NerdPalette.ObsidianBg,
    error = NerdPalette.Danger,
    onError = NerdPalette.ObsidianBg,
    errorContainer = Color(0xFF3A1B1D),
    onErrorContainer = Color(0xFFFFC1BE),
    background = NerdPalette.ObsidianBg,
    onBackground = NerdPalette.TextPrimary,
    surface = NerdPalette.GlassSurface,
    onSurface = NerdPalette.TextPrimary,
    surfaceVariant = NerdPalette.GlassElevated,
    onSurfaceVariant = NerdPalette.TextSecondary,
    outline = NerdPalette.GlassBorder,
    outlineVariant = Color(0x18FFFFFF)
)

private val NerdTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun CommitmentBlockerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NerdGlassColorScheme,
        typography = NerdTypography,
        content = content
    )
}
