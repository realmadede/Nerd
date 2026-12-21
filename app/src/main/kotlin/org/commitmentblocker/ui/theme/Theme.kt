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
    val ObsidianBg = Color(0xFF111214)       // Deep matte architectural obsidian
    val GlassSurface = Color(0xFF212327)     // Smoked charcoal glass card
    val GlassElevated = Color(0xFF2A2C31)    // Elevated smoked slate surface
    val GlassBorder = Color(0x28FFFFFF)      // Specular 1px glass edge catchlight
    val TextPrimary = Color(0xFFF5F5F5)      // Crisp architectural off-white
    val TextSecondary = Color(0xFF9A9DA4)    // Cool architectural grey
    val TextMuted = Color(0xFF6B6E75)        // Smoked slate metadata
    val LimeAccent = Color(0xFFF2541B)       // Precision Signal Burnt Orange (CTAs, switches, meters, live dots)
    val AccentLight = Color(0xFFFA652C)      // Top sheen for glossy orange pills
    val AccentDeep = Color(0xFFDE4611)       // Deep edge for glossy orange pills
    val OnAccent = Color(0xFFFFFFFF)         // Crisp white foreground on orange pills
    val IndigoGlassTint = Color(0xFF26282D)  // Neutral smoked slate glass tint
    val PlumGlassTint = Color(0xFF28292E)    // Neutral smoked charcoal glass tint
    val AmberGlassTint = Color(0xFF2E2623)   // Whisper-warm smoked glass tint
    val Danger = Color(0xFFE5484D)           // Distinct crimson error red
    val Success = Color(0xFF4ADE80)          // Clean status green
}

private val NerdGlassColorScheme = darkColorScheme(
    primary = NerdPalette.TextPrimary,
    onPrimary = NerdPalette.ObsidianBg,
    primaryContainer = NerdPalette.GlassElevated,
    onPrimaryContainer = NerdPalette.TextPrimary,
    secondary = NerdPalette.LimeAccent,
    onSecondary = NerdPalette.OnAccent,
    secondaryContainer = Color(0xFF332018),
    onSecondaryContainer = NerdPalette.LimeAccent,
    tertiary = NerdPalette.TextSecondary,
    onTertiary = NerdPalette.ObsidianBg,
    error = NerdPalette.Danger,
    onError = Color.White,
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
