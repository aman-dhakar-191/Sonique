package io.github.amandhakar.sonique.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.amandhakar.sonique.R

// The shared design system (look "A, calm"): neutrals are the same in every app of the family and
// only the accent is Sonique's own violet. Gold stays in the icon.
private fun palette(dark: Boolean): ColorScheme {
    fun c(light: Long, night: Long) = Color(if (dark) night else light)

    val background = c(0xFFF7F7FA, 0xFF0F1118)
    val surface = c(0xFFFFFFFF, 0xFF181B24)
    val container = c(0xFFF0F0F5, 0xFF1F2330)
    val containerHigh = c(0xFFE9E9F0, 0xFF272B3A)
    val onSurface = c(0xFF1A1B22, 0xFFF2F1F7)
    val onSurfaceVariant = c(0xFF4B4E5C, 0xFFA8ACBD)
    val accent = c(0xFF5B3FD9, 0xFFBFA6FF)
    val onAccent = c(0xFFFFFFFF, 0xFF0F1118)
    val accentContainer = c(0xFFE8DEFF, 0xFF3D2B7A)
    val onAccentContainer = c(0xFF1C0B52, 0xFFE8DEFF)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = onAccentContainer,
        inversePrimary = c(0xFFBFA6FF, 0xFF5B3FD9),
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accentContainer,
        onSecondaryContainer = onAccentContainer,
        tertiary = accent,
        onTertiary = onAccent,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = containerHigh,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = accent,
        surfaceDim = background,
        surfaceBright = surface,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHigh,
        outline = c(0xFF767A8C, 0xFF7A8096),
        outlineVariant = c(0xFFDCDDE5, 0xFF2C3040),
        inverseSurface = c(0xFF1A1B22, 0xFFF2F1F7),
        inverseOnSurface = c(0xFFF7F7FA, 0xFF0F1118),
        error = c(0xFFBA1A1A, 0xFFFF8A8A),
        onError = c(0xFFFFFFFF, 0xFF0F1118),
    )
}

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

private fun TextStyle.styled(family: FontFamily, weight: Int, size: Int, line: Int) =
    copy(fontFamily = family, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

private fun TextStyle.title(weight: Int) = copy(fontFamily = Outfit, fontWeight = FontWeight(weight))

// The design system's type scale. Nothing is smaller than 12 sp.
val SoniqueTypography =
    Typography(
        displayLarge = Base.displayLarge.title(700),
        displayMedium = Base.displayMedium.title(700),
        displaySmall = Base.displaySmall.styled(Outfit, 700, 32, 40),
        headlineLarge = Base.headlineLarge.title(700),
        headlineMedium = Base.headlineMedium.styled(Outfit, 700, 32, 40),
        headlineSmall = Base.headlineSmall.styled(Outfit, 700, 24, 32),
        titleLarge = Base.titleLarge.styled(Outfit, 600, 20, 28),
        titleMedium = Base.titleMedium.styled(Manrope, 700, 16, 24),
        titleSmall = Base.titleSmall.styled(Manrope, 700, 14, 20),
        bodyLarge = Base.bodyLarge.styled(Manrope, 400, 16, 24),
        bodyMedium = Base.bodyMedium.styled(Manrope, 400, 14, 20),
        bodySmall = Base.bodySmall.styled(Manrope, 400, 12, 16),
        labelLarge = Base.labelLarge.styled(Manrope, 700, 14, 20),
        labelMedium = Base.labelMedium.styled(Manrope, 600, 12, 16),
        labelSmall = Base.labelSmall.styled(Manrope, 600, 12, 16),
    )

/** Corners: fields and thumbnails 12, cards and covers 16, sheets and dialogs 28. Buttons and chips are round. */
val SoniqueShapes =
    Shapes(
        extraSmall = RoundedCornerShape(12.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

/**
 * Light or dark follows the system. [dynamicColor] swaps in wallpaper colours (Android 12+); it is off
 * unless turned on in Settings.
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
            else -> palette(darkTheme)
        }
    MaterialTheme(colorScheme = colors, typography = SoniqueTypography, shapes = SoniqueShapes, content = content)
}
