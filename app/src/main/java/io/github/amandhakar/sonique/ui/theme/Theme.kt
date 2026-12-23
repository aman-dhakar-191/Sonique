package io.github.amandhakar.sonique.ui.theme

import android.content.res.AssetManager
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
import androidx.compose.runtime.remember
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

// Outfit for titles, Manrope for everything else. Both ship in assets/fonts as variable fonts (OFL, see
// licenses/fonts). They are loaded from assets on purpose: for font resources Compose applies the weight through
// a shared Paint, which skips it when two fonts ask for the same weight in a row and leaves the text hairline thin.
@OptIn(ExperimentalTextApi::class)
private fun variable(assets: AssetManager, name: String, weight: Int) =
    Font(
        "fonts/$name.ttf",
        assets,
        FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

private val Base = Typography()

private fun TextStyle.styled(family: FontFamily, weight: Int, size: Int, line: Int) =
    copy(fontFamily = family, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

// The design system's type scale. Nothing is smaller than 12 sp.
private fun typography(assets: AssetManager): Typography {
    val outfit = FontFamily(listOf(500, 600, 700).map { variable(assets, "outfit", it) })
    val manrope = FontFamily(listOf(400, 500, 600, 700).map { variable(assets, "manrope", it) })
    return Typography(
        displayLarge = Base.displayLarge.styled(outfit, 700, 57, 64),
        displayMedium = Base.displayMedium.styled(outfit, 700, 45, 52),
        displaySmall = Base.displaySmall.styled(outfit, 700, 32, 40),
        headlineLarge = Base.headlineLarge.styled(outfit, 700, 32, 40),
        headlineMedium = Base.headlineMedium.styled(outfit, 700, 32, 40),
        headlineSmall = Base.headlineSmall.styled(outfit, 700, 24, 32),
        titleLarge = Base.titleLarge.styled(outfit, 600, 20, 28),
        titleMedium = Base.titleMedium.styled(manrope, 700, 16, 24),
        titleSmall = Base.titleSmall.styled(manrope, 700, 14, 20),
        bodyLarge = Base.bodyLarge.styled(manrope, 400, 16, 24),
        bodyMedium = Base.bodyMedium.styled(manrope, 400, 14, 20),
        bodySmall = Base.bodySmall.styled(manrope, 400, 12, 16),
        labelLarge = Base.labelLarge.styled(manrope, 700, 14, 20),
        labelMedium = Base.labelMedium.styled(manrope, 600, 12, 16),
        labelSmall = Base.labelSmall.styled(manrope, 600, 12, 16),
    )
}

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
    val assets = LocalContext.current.assets
    val type = remember(assets) { typography(assets) }
    val colors =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            else -> palette(darkTheme)
        }
    MaterialTheme(colorScheme = colors, typography = type, shapes = SoniqueShapes, content = content)
}
