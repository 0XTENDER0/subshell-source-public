package io.github.brealorg.subshell.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.colorutil.dynamiccolor.DynamicColor
import io.github.brealorg.subshell.colorutil.dynamiccolor.DynamicScheme
import io.github.brealorg.subshell.colorutil.dynamiccolor.MaterialDynamicColors
import io.github.brealorg.subshell.colorutil.hct.Hct
import io.github.brealorg.subshell.colorutil.scheme.SchemeExpressive
import io.github.brealorg.subshell.colorutil.scheme.SchemeMonochrome
import io.github.brealorg.subshell.colorutil.scheme.SchemeNeutral
import io.github.brealorg.subshell.colorutil.scheme.SchemeTonalSpot
import io.github.brealorg.subshell.colorutil.scheme.SchemeVibrant

/**
 * ISSUE317_A_BASIC_COLOUR_GIVES_EVERY_ROLE_V1 (#317, owner 2026-11-27): the colour a
 * theme is made from when wallpaper colours are off. SUBSHELL is the orange the app has
 * always had; the others are the Pixel's basic colours. Every Material 3 role is
 * generated from the colour by Google's Material Color Utilities (copied into
 * `colorutil`), as the Pixel's Wallpaper & style picker does.
 */
enum class ThemeColour(val seed: Long, @StringRes val labelRes: Int) {
    SUBSHELL(0xFFFF8A3D, R.string.theme_colour_subshell),
    RED(0xFFE53935, R.string.theme_colour_red),
    PINK(0xFFD81B60, R.string.theme_colour_pink),
    PURPLE(0xFF8E24AA, R.string.theme_colour_purple),
    INDIGO(0xFF3949AB, R.string.theme_colour_indigo),
    BLUE(0xFF1E88E5, R.string.theme_colour_blue),
    TEAL(0xFF00897B, R.string.theme_colour_teal),
    GREEN(0xFF43A047, R.string.theme_colour_green),
    YELLOW(0xFFFDD835, R.string.theme_colour_yellow),
}

/** ISSUE317_A_BASIC_COLOUR_COMES_IN_FIVE_STYLES_V1: the Pixel's styles, Tonal Spot first. */
enum class ThemeStyle(@StringRes val labelRes: Int) {
    TONAL_SPOT(R.string.theme_style_tonal_spot),
    NEUTRAL(R.string.theme_style_neutral),
    VIBRANT(R.string.theme_style_vibrant),
    EXPRESSIVE(R.string.theme_style_expressive),
    MONOCHROME(R.string.theme_style_monochrome),
}

/**
 * ISSUE317_CONTRAST_FOLLOWS_THE_SYSTEM_V1: Android 14's contrast levels; SYSTEM reads
 * Android's own (Standard before Android 14). [level] is Material's contrast level.
 */
enum class ThemeContrast(val level: Double?, @StringRes val labelRes: Int) {
    SYSTEM(null, R.string.theme_contrast_system),
    STANDARD(0.0, R.string.theme_contrast_standard),
    MEDIUM(0.5, R.string.theme_contrast_medium),
    HIGH(1.0, R.string.theme_contrast_high),
}

/** The reader's colour choices apart from light/dark: what [SubshellTheme] is given. */
data class ThemePalette(
    val colour: ThemeColour = ThemeColour.SUBSHELL,
    val style: ThemeStyle = ThemeStyle.TONAL_SPOT,
    val contrast: ThemeContrast = ThemeContrast.SYSTEM,
)

/**
 * ISSUE317_TODAYS_LOOK_IS_KEPT_V1: Subshell's orange in Tonal Spot at Standard contrast
 * is the hand-made palette in Color.kt, exactly as before; every other choice (another
 * colour, another style, Medium or High contrast) is generated from its colour.
 */
internal fun basicColourScheme(
    palette: ThemePalette,
    dark: Boolean,
    contrastLevel: Double,
): ColorScheme {
    if (palette.colour == ThemeColour.SUBSHELL && palette.style == ThemeStyle.TONAL_SPOT && contrastLevel == 0.0) {
        return if (dark) DarkColors else LightColors
    }
    return generatedColorScheme(palette.colour.seed.toInt(), palette.style, dark, contrastLevel)
}

internal fun generatedColorScheme(seedArgb: Int, style: ThemeStyle, dark: Boolean, contrastLevel: Double): ColorScheme {
    val source = listOf(Hct.fromInt(seedArgb))
    val scheme: DynamicScheme = when (style) {
        ThemeStyle.TONAL_SPOT -> SchemeTonalSpot(source, dark, contrastLevel)
        ThemeStyle.NEUTRAL -> SchemeNeutral(source, dark, contrastLevel)
        ThemeStyle.VIBRANT -> SchemeVibrant(source, dark, contrastLevel)
        ThemeStyle.EXPRESSIVE -> SchemeExpressive(source, dark, contrastLevel)
        ThemeStyle.MONOCHROME -> SchemeMonochrome(source, dark, contrastLevel)
    }
    val roles = MaterialDynamicColors()
    fun c(role: DynamicColor): Color = Color(scheme.getArgb(role))
    return ColorScheme(
        primary = c(roles.primary),
        onPrimary = c(roles.onPrimary),
        primaryContainer = c(roles.primaryContainer),
        onPrimaryContainer = c(roles.onPrimaryContainer),
        inversePrimary = c(roles.inversePrimary),
        secondary = c(roles.secondary),
        onSecondary = c(roles.onSecondary),
        secondaryContainer = c(roles.secondaryContainer),
        onSecondaryContainer = c(roles.onSecondaryContainer),
        tertiary = c(roles.tertiary),
        onTertiary = c(roles.onTertiary),
        tertiaryContainer = c(roles.tertiaryContainer),
        onTertiaryContainer = c(roles.onTertiaryContainer),
        background = c(roles.background),
        onBackground = c(roles.onBackground),
        surface = c(roles.surface),
        onSurface = c(roles.onSurface),
        surfaceVariant = c(roles.surfaceVariant),
        onSurfaceVariant = c(roles.onSurfaceVariant),
        surfaceTint = c(roles.surfaceTint),
        inverseSurface = c(roles.inverseSurface),
        inverseOnSurface = c(roles.inverseOnSurface),
        error = c(roles.error),
        onError = c(roles.onError),
        errorContainer = c(roles.errorContainer),
        onErrorContainer = c(roles.onErrorContainer),
        outline = c(roles.outline),
        outlineVariant = c(roles.outlineVariant),
        scrim = c(roles.scrim),
        surfaceBright = c(roles.surfaceBright),
        surfaceContainer = c(roles.surfaceContainer),
        surfaceContainerHigh = c(roles.surfaceContainerHigh),
        surfaceContainerHighest = c(roles.surfaceContainerHighest),
        surfaceContainerLow = c(roles.surfaceContainerLow),
        surfaceContainerLowest = c(roles.surfaceContainerLowest),
        surfaceDim = c(roles.surfaceDim),
        primaryFixed = c(roles.primaryFixed),
        primaryFixedDim = c(roles.primaryFixedDim),
        onPrimaryFixed = c(roles.onPrimaryFixed),
        onPrimaryFixedVariant = c(roles.onPrimaryFixedVariant),
        secondaryFixed = c(roles.secondaryFixed),
        secondaryFixedDim = c(roles.secondaryFixedDim),
        onSecondaryFixed = c(roles.onSecondaryFixed),
        onSecondaryFixedVariant = c(roles.onSecondaryFixedVariant),
        tertiaryFixed = c(roles.tertiaryFixed),
        tertiaryFixedDim = c(roles.tertiaryFixedDim),
        onTertiaryFixed = c(roles.onTertiaryFixed),
        onTertiaryFixedVariant = c(roles.onTertiaryFixedVariant),
    )
}

/** Whether Android has a contrast setting of its own (Android 14). */
@androidx.annotation.ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun systemContrastSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

/**
 * Android's contrast level (0 Standard, 0.5 Medium, 1 High; 0 before Android 14),
 * read again whenever the reader changes it.
 */
@Composable
internal fun rememberSystemContrastLevel(): Double {
    if (!systemContrastSupported()) return 0.0
    val context = LocalContext.current.applicationContext
    val uiModeManager = remember(context) { context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager? }
    var level by remember(uiModeManager) { mutableFloatStateOf(uiModeManager?.contrastLevel() ?: 0f) }
    DisposableEffect(uiModeManager) {
        val manager = uiModeManager ?: return@DisposableEffect onDispose {}
        val listener = UiModeManager.ContrastChangeListener { contrast -> level = contrast }
        manager.addContrastChangeListener(context.mainExecutor, listener)
        onDispose { manager.removeContrastChangeListener(listener) }
    }
    return level.toDouble().coerceIn(0.0, 1.0)
}

private fun UiModeManager.contrastLevel(): Float =
    if (systemContrastSupported()) contrast else 0f

/** The contrast level [contrast] means now ([systemLevel] is Android's own). */
internal fun ThemeContrast.levelWith(systemLevel: Double): Double = level ?: systemLevel
