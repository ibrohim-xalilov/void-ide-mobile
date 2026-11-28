package uz.alien.voidide.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Monochrome: "primary" is the ink (charcoal by day, near-white by night). Orange is not a
// Material role: screens take it from VoidTheme.colors where it signs (see Color.kt).
private val DayColors = lightColorScheme(
    primary = DayOnSurface,
    onPrimary = Color.White,
    primaryContainer = DaySurfaceHigh,
    onPrimaryContainer = DayOnSurface,
    secondary = DayOnSurfaceVariant,
    onSecondary = Color.White,
    secondaryContainer = DaySurfaceHigh,
    onSecondaryContainer = DayOnSurface,
    tertiary = DayBrandText,
    onTertiary = Color.White,
    tertiaryContainer = DaySurfaceHigh,
    onTertiaryContainer = DayOnSurface,
    error = DayError,
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = DayError,
    background = DayBackground,
    onBackground = DayOnSurface,
    surface = DayBackground,
    onSurface = DayOnSurface,
    surfaceVariant = DaySurfaceHigh,
    onSurfaceVariant = DayOnSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = DayBackground,
    surfaceContainerLow = DaySurfaceLow,
    surfaceContainer = DaySurface,
    surfaceContainerHigh = DaySurfaceHigh,
    surfaceContainerHighest = DaySurfaceHighest,
    surfaceBright = Color.White,
    surfaceDim = DaySurfaceHighest,
    outline = DayOutline,
    outlineVariant = DayOutlineVariant,
    inverseSurface = NightBackground,
    inverseOnSurface = NightOnSurface,
    inversePrimary = NightOnSurface,
    scrim = Color.Black,
)

private val NightColors = darkColorScheme(
    primary = NightOnSurface,
    onPrimary = NightBackground,
    primaryContainer = NightSurfaceHigh,
    onPrimaryContainer = NightOnSurface,
    secondary = NightOnSurfaceVariant,
    onSecondary = NightBackground,
    secondaryContainer = NightSurfaceHigh,
    onSecondaryContainer = NightOnSurface,
    tertiary = NightBrandText,
    onTertiary = BrandCharcoal,
    tertiaryContainer = NightSurfaceHigh,
    onTertiaryContainer = NightOnSurface,
    error = NightError,
    onError = NightBackground,
    errorContainer = Color(0xFF3A1F22),
    onErrorContainer = NightError,
    background = NightBackground,
    onBackground = NightOnSurface,
    surface = NightBackground,
    onSurface = NightOnSurface,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = NightOnSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = NightBackground,
    surfaceContainerLow = NightSurfaceLow,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightSurfaceHigh,
    surfaceContainerHighest = NightSurfaceHighest,
    surfaceBright = NightSurfaceHighest,
    surfaceDim = NightBackground,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    inverseSurface = DayBackground,
    inverseOnSurface = DayOnSurface,
    inversePrimary = DayOnSurface,
    scrim = Color.Black,
)

/** Brand roles that Material has no slot for. */
@Immutable
data class VoidColors(
    /** The orange as a fill: Run button, cursor, running state, current item marker. */
    val brand: Color,
    /** Text and icons on [brand]. */
    val onBrand: Color,
    /** The orange as text or a thin line on the background (darker by day to stay readable). */
    val brandText: Color,
    val isDark: Boolean,
)

private val DayVoidColors = VoidColors(
    brand = BrandOrange, onBrand = BrandCharcoal, brandText = DayBrandText, isDark = false,
)
private val NightVoidColors = VoidColors(
    brand = BrandOrange, onBrand = BrandCharcoal, brandText = NightBrandText, isDark = true,
)

private val LocalVoidColors = staticCompositionLocalOf { DayVoidColors }

/**
 * Void IDE's theme in both modes; the phone's dark or light setting decides. No dynamic colour:
 * the wallpaper's tones would replace the brand's.
 */
@Composable
fun VoidTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalVoidColors provides if (darkTheme) NightVoidColors else DayVoidColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) NightColors else DayColors,
            typography = VoidTypography,
            shapes = VoidShapes,
            content = content,
        )
    }
}

/** Access to the parts of the theme Material does not hold: `VoidTheme.colors.brand`. */
object VoidTheme {
    val colors: VoidColors
        @Composable @ReadOnlyComposable get() = LocalVoidColors.current
}
