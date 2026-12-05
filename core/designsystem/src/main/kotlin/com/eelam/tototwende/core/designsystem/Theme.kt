package com.eelam.tototwende.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Brand colours (logo/BRAND-GUIDE.md §3, handbook §9.3) and the extra kiosk colours of
 * the bus-mode mockups (mockups/styles.css). The theme never uses dynamic (wallpaper)
 * colour, so status colours mean the same on every device.
 */
object BrandColors {
    val TwendeGreen = Color(0xFF22A861)
    val NightNavy = Color(0xFF1E2A4A)
    val BusYellow = Color(0xFFFFC72C)
    val Mint = Color(0xFF5FE09A) // "twende" green on dark backgrounds
    val Error = Color(0xFFE5484D)
    val Amber = Color(0xFFF59E0B) // "carry on, the school will check" (handbook §9.3)
    val Blue = Color(0xFF3B82F6) // card issue mode and other non-trip tools
    val SoftRed = Color(0xFFFF8A8D) // failed figures in tables on navy
    val MapLand = Color(0xFFEEF1E8)
}

/**
 * Poppins for headings and big numbers (handbook §9.1). Bundled, not downloaded: bus
 * tablets may be offline at first boot. Only Regular and Bold ship with the brand kit,
 * so SemiBold uses the Bold file.
 */
val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_bold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

private val LightColors = lightColorScheme(
    primary = BrandColors.TwendeGreen,
    onPrimary = Color.White,
    secondary = BrandColors.BusYellow,
    onSecondary = BrandColors.NightNavy,
    tertiary = BrandColors.NightNavy,
    onTertiary = Color.White,
    error = BrandColors.Error,
    onError = Color.White,
    background = Color(0xFFF7F8FA),
    onBackground = BrandColors.NightNavy,
    surface = Color.White,
    onSurface = BrandColors.NightNavy,
)

/** Bus mode: the dark navy, high-contrast kiosk theme of mockups/tablet.html. */
private val KioskColors = darkColorScheme(
    primary = BrandColors.Mint,
    onPrimary = BrandColors.NightNavy,
    secondary = BrandColors.BusYellow,
    onSecondary = BrandColors.NightNavy,
    tertiary = BrandColors.TwendeGreen,
    onTertiary = Color.White,
    error = BrandColors.Error,
    onError = Color.White,
    background = BrandColors.NightNavy,
    onBackground = Color.White,
    surface = BrandColors.NightNavy,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2E3957),
    onSurfaceVariant = Color(0xFFC9D2E8),
    surfaceContainerLowest = Color(0xFF18223C),
    surfaceContainerLow = Color(0xFF243052),
    surfaceContainer = Color(0xFF26335A),
    surfaceContainerHigh = Color(0xFF2B3862),
    surfaceContainerHighest = Color(0xFF33416D),
    outline = Color(0x99FFFFFF),
    outlineVariant = Color(0x33FFFFFF),
)

/**
 * Status colours. Always paired with an icon and words, never colour alone, because
 * handlers may be colour-blind and screens get washed out in sunlight (handbook §9.3).
 * [ok]/[warn]/[bad] fill circles and badges; [okText]/[warnText]/[badText] colour words
 * on the theme background.
 */
@Immutable
data class StatusColors(
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val unknown: Color,
    val onStatus: Color,
    val onWarn: Color,
    val okText: Color,
    val warnText: Color,
    val badText: Color,
)

private val LightStatus = StatusColors(
    ok = Color(0xFF1E7B34),
    warn = Color(0xFF9A5B00),
    bad = Color(0xFFB3261E),
    unknown = Color(0xFF5F6368),
    onStatus = Color.White,
    onWarn = Color.White,
    okText = Color(0xFF1E7B34),
    warnText = Color(0xFF9A5B00),
    badText = Color(0xFFB3261E),
)

private val KioskStatus = StatusColors(
    ok = BrandColors.TwendeGreen,
    warn = BrandColors.Amber,
    bad = BrandColors.Error,
    unknown = Color(0x40FFFFFF),
    onStatus = Color.White,
    onWarn = BrandColors.NightNavy,
    okText = BrandColors.Mint,
    warnText = BrandColors.BusYellow,
    badText = BrandColors.SoftRed,
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private fun typography(): Typography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold),
        displayMedium = base.displayMedium.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold),
        displaySmall = base.displaySmall.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold),
        headlineLarge = base.headlineLarge.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp),
        headlineSmall = base.headlineSmall.copy(fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp),
        titleLarge = base.titleLarge.copy(fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp),
        titleMedium = base.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = base.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
        labelLarge = base.labelLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    )
}

/** Very large text for test verdicts and big live numbers (notes §07.2.2: at least 24 sp). */
val VerdictTextStyle = TextStyle(fontFamily = Poppins, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
val BigNumberStyle = TextStyle(fontFamily = Poppins, fontSize = 60.sp, lineHeight = 62.sp, fontWeight = FontWeight.Bold)

/**
 * Parent mode: light theme (handbook §9.3). Not used yet; parent mode is not built.
 */
@Composable
fun TotoTwendeTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStatusColors provides LightStatus) {
        MaterialTheme(colorScheme = LightColors, typography = typography(), content = content)
    }
}

/**
 * Bus mode and the shared first-launch chooser: dark navy kiosk theme, whatever the
 * system dark-mode setting (mockups T0 to T28).
 */
@Composable
fun TotoTwendeKioskTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStatusColors provides KioskStatus) {
        MaterialTheme(colorScheme = KioskColors, typography = typography(), content = content)
    }
}
