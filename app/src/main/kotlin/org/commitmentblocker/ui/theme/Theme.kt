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
    val ObsidianBg = Color(0xFF000000)       // X Lights-Out pure OLED black
    val GlassSurface = Color(0xFF16181C)     // X charcoal card surface
    val GlassElevated = Color(0xFF202327)    // Elevated slate surface
    val GlassBorder = Color(0xFF2F3336)      // Crisp X hairline border
    val TextPrimary = Color(0xFFE7E9EA)      // X crisp off-white text
    val TextSecondary = Color(0xFF71767B)    // X steel-grey metadata
    val TextMuted = Color(0xFF53585E)        // Muted caption grey
    val LimeAccent = Color(0xFF1D9BF0)       // X Electric Blue (meters, switches, splines, rings, heatmap)
    val AccentLight = Color(0xFF38AEFF)      // Bright X blue highlight
    val AccentDeep = Color(0xFF1682CC)       // Deep X blue edge
    val PrimaryCtaBg = Color(0xFFEFF3F4)     // X high-contrast solid white CTA pill
    val PrimaryCtaFg = Color(0xFF0F1419)     // Deep ink text on white CTA pill
    val OnAccent = Color(0xFFFFFFFF)         // White foreground on blue accent
    val IndigoGlassTint = Color(0xFF16181C)  // Neutral X dark charcoal card tint
    val PlumGlassTint = Color(0xFF16181C)    // Neutral X dark charcoal hero tint
    val AmberGlassTint = Color(0xFF1B1F26)   // Subtle elevated cool-slate tint
    val Danger = Color(0xFFF4212E)           // X crimson red
    val Success = Color(0xFF00BA7C)          // X green
}

private val NerdGlassColorScheme = darkColorScheme(
    primary = NerdPalette.PrimaryCtaBg,
    onPrimary = NerdPalette.PrimaryCtaFg,
    primaryContainer = NerdPalette.GlassElevated,
    onPrimaryContainer = NerdPalette.TextPrimary,
    secondary = NerdPalette.LimeAccent,
    onSecondary = NerdPalette.OnAccent,
    secondaryContainer = Color(0xFF122638),
    onSecondaryContainer = NerdPalette.LimeAccent,
    tertiary = NerdPalette.TextSecondary,
    onTertiary = NerdPalette.ObsidianBg,
    error = NerdPalette.Danger,
    onError = Color.White,
    errorContainer = Color(0xFF331418),
    onErrorContainer = Color(0xFFFFC1C6),
    background = NerdPalette.ObsidianBg,
    onBackground = NerdPalette.TextPrimary,
    surface = NerdPalette.GlassSurface,
    onSurface = NerdPalette.TextPrimary,
    surfaceVariant = NerdPalette.GlassElevated,
    onSurfaceVariant = NerdPalette.TextSecondary,
    outline = NerdPalette.GlassBorder,
    outlineVariant = Color(0xFF23272A)
)

private val NerdTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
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
