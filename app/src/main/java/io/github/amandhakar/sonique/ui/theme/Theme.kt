package io.github.amandhakar.sonique.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.github.amandhakar.sonique.R

// Sonique's "Orbit" palette: lilac and violet with a gold accent (the moon in the logo).
// Text roles pass 4.5:1 contrast on the surfaces they sit on.

private val OrbitDark = darkColorScheme(
    primary = Color(0xFFBFA6FF),
    onPrimary = Color(0xFF24124F),
    primaryContainer = Color(0xFF3D2B7A),
    onPrimaryContainer = Color(0xFFE8DEFF),
    secondary = Color(0xFFFFD166),
    onSecondary = Color(0xFF3A2A00),
    secondaryContainer = Color(0xFF574200),
    onSecondaryContainer = Color(0xFFFFE6A6),
    tertiary = Color(0xFF8FD3FF),
    onTertiary = Color(0xFF00344D),
    background = Color(0xFF0E0F16),
    onBackground = Color(0xFFF2F0FA),
    surface = Color(0xFF161824),
    onSurface = Color(0xFFF2F0FA),
    surfaceVariant = Color(0xFF292D40),
    onSurfaceVariant = Color(0xFFA7ABBE),
    surfaceDim = Color(0xFF0E0F16),
    surfaceBright = Color(0xFF33374A),
    surfaceContainerLowest = Color(0xFF0B0C12),
    surfaceContainerLow = Color(0xFF161824),
    surfaceContainer = Color(0xFF1F2232),
    surfaceContainerHigh = Color(0xFF292D40),
    surfaceContainerHighest = Color(0xFF33374A),
    outline = Color(0xFF4A4F66),
    outlineVariant = Color(0xFF33374A),
    inverseSurface = Color(0xFFF2F0FA),
    inverseOnSurface = Color(0xFF1C1A24),
    inversePrimary = Color(0xFF5B3FD9),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF4A0008),
)

private val OrbitLight = lightColorScheme(
    primary = Color(0xFF5B3FD9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8DEFF),
    onPrimaryContainer = Color(0xFF1C0B52),
    secondary = Color(0xFF8A6100),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE6A6),
    onSecondaryContainer = Color(0xFF2B1F00),
    tertiary = Color(0xFF00658E),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFBF9FF),
    onBackground = Color(0xFF1C1A24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1A24),
    surfaceVariant = Color(0xFFE9E4F6),
    onSurfaceVariant = Color(0xFF4E4B5C),
    surfaceDim = Color(0xFFE2DDEF),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F5FE),
    surfaceContainer = Color(0xFFF2EEFB),
    surfaceContainerHigh = Color(0xFFE9E4F6),
    surfaceContainerHighest = Color(0xFFE2DDEF),
    outline = Color(0xFF7A7690),
    outlineVariant = Color(0xFFD3CDE2),
    inverseSurface = Color(0xFF2F2D38),
    inverseOnSurface = Color(0xFFF2F0FA),
    inversePrimary = Color(0xFFBFA6FF),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

// Outfit for titles, Manrope for everything else. Both ship in res/font as variable fonts (OFL, see licenses/fonts).
@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Outfit = FontFamily(
    variable(R.font.outfit, 500),
    variable(R.font.outfit, 600),
    variable(R.font.outfit, 700),
)

private val Manrope = FontFamily(
    variable(R.font.manrope, 400),
    variable(R.font.manrope, 500),
    variable(R.font.manrope, 600),
    variable(R.font.manrope, 700),
)

private val Base = Typography()

private fun TextStyle.title(weight: Int) = copy(fontFamily = Outfit, fontWeight = FontWeight(weight))
private fun TextStyle.body() = copy(fontFamily = Manrope)

val SoniqueTypography = Typography(
    displayLarge = Base.displayLarge.title(700),
    displayMedium = Base.displayMedium.title(700),
    displaySmall = Base.displaySmall.title(700),
    headlineLarge = Base.headlineLarge.title(700),
    headlineMedium = Base.headlineMedium.title(700),
    headlineSmall = Base.headlineSmall.title(700),
    titleLarge = Base.titleLarge.title(700),
    titleMedium = Base.titleMedium.title(600),
    titleSmall = Base.titleSmall.title(600),
    bodyLarge = Base.bodyLarge.body(),
    bodyMedium = Base.bodyMedium.body(),
    bodySmall = Base.bodySmall.body(),
    labelLarge = Base.labelLarge.body(),
    labelMedium = Base.labelMedium.body(),
    labelSmall = Base.labelSmall.body(),
)

/**
 * Light or dark follows the system. [dynamicColor] swaps the Orbit palette for wallpaper colours
 * (Android 12+); it is off so Sonique always looks like Sonique.
 */
@Composable
fun SoniqueTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> OrbitDark
            else -> OrbitLight
        }
    MaterialTheme(colorScheme = colors, typography = SoniqueTypography, content = content)
}
