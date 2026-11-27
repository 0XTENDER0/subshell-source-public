package io.github.brealorg.subshell.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.components.voteDirectionTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE317_A_BASIC_COLOUR_GIVES_EVERY_ROLE_V1 / ISSUE317_TODAYS_LOOK_IS_KEPT_V1 /
 * ISSUE317_THEME_CHOICES_ARE_BACKED_UP_BESIDE_DYNAMIC_COLOUR_V1 /
 * ISSUE317_THE_THEME_ACCENT_FOLLOWS_THE_PALETTE_V1 (#317).
 */
class Issue317ThemePaletteTest {
    @Test
    fun subshellsOwnPaletteAtStandardIsExactlyTodaysLook() {
        assertSame(DarkColors, basicColourScheme(ThemePalette(), dark = true, contrastLevel = 0.0))
        assertSame(LightColors, basicColourScheme(ThemePalette(), dark = false, contrastLevel = 0.0))
    }

    @Test
    fun anotherColourStyleOrContrastIsGeneratedFromItsColour() {
        val medium = basicColourScheme(ThemePalette(), dark = true, contrastLevel = 0.5)
        assertNotEquals(DarkColors, medium)
        assertTrue("Subshell at Medium stays orange", medium.primary.isWarm())

        val vibrant = basicColourScheme(ThemePalette(style = ThemeStyle.VIBRANT), dark = true, contrastLevel = 0.0)
        assertNotEquals(DarkColors, vibrant)

        val blue = basicColourScheme(ThemePalette(colour = ThemeColour.BLUE), dark = false, contrastLevel = 0.0)
        assertTrue("blue's primary is blue", blue.primary.blue > blue.primary.red)
        assertTrue("every role is filled", blue.primaryFixed != Color.Unspecified && blue.surfaceContainerHighest != Color.Unspecified)
    }

    @Test
    fun higherContrastSeparatesTextMore() {
        val standard = basicColourScheme(ThemePalette(colour = ThemeColour.TEAL), dark = true, contrastLevel = 0.0)
        val high = basicColourScheme(ThemePalette(colour = ThemeColour.TEAL), dark = true, contrastLevel = 1.0)
        assertTrue(
            contrastRatio(high.onSurfaceVariant, high.surface) > contrastRatio(standard.onSurfaceVariant, standard.surface),
        )
        assertTrue(contrastRatio(high.outline, high.surface) > contrastRatio(standard.outline, standard.surface))
    }

    /** Every colour x style x light/dark x contrast x pure black keeps text and votes readable. */
    @Test
    fun everyChoiceKeepsTextAndVotesReadable() {
        val failures = mutableListOf<String>()
        ThemeColour.entries.forEach { colour ->
            ThemeStyle.entries.forEach { style ->
                listOf(0.0, 0.5, 1.0).forEach { level ->
                    listOf(false, true).forEach { dark ->
                        val base = basicColourScheme(ThemePalette(colour, style), dark, level)
                        val schemes = if (dark) listOf(base, pureBlackColorScheme(base)) else listOf(base)
                        schemes.forEachIndexed { index, scheme ->
                            val name = "$colour/$style/$level/${if (dark) "dark" else "light"}${if (index == 1) "/black" else ""}"
                            scheme.textPairs().forEach { (role, pair) ->
                                val ratio = contrastRatio(pair.first, pair.second)
                                if (ratio < 4.5f) failures += "$name $role ${"%.2f".format(ratio)}"
                            }
                            listOf(scheme.surface, scheme.surfaceContainerHigh).forEach { background ->
                                listOf(1, -1).forEach { direction ->
                                    VoteColorPalette.entries.forEach { palette ->
                                        val tint = voteDirectionTint(direction, palette, dark, scheme.primary)
                                        val ratio = contrastRatio(tint, background)
                                        if (ratio < 3f) failures += "$name vote $palette $direction ${"%.2f".format(ratio)}"
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        assertEquals(failures.take(30).joinToString("\n"), emptyList<String>(), failures)
    }

    @Test
    fun themeAccentIsThePalettesPrimaryAndSubshellsLooksAsBefore() {
        assertEquals(Color.Blue, voteDirectionTint(1, VoteColorPalette.NEUTRAL, darkTheme = true, accent = Color.Blue))
        assertEquals(SubshellOrangeSoft, voteDirectionTint(1, VoteColorPalette.NEUTRAL, true, DarkColors.primary))
        assertEquals(SubshellVoteNeutralLight, voteDirectionTint(1, VoteColorPalette.NEUTRAL, false, LightColors.primary))
        assertEquals(SubshellVoteUp, voteDirectionTint(1, VoteColorPalette.RED_BLUE, true, Color.Blue))
    }

    @Test
    fun theChoicesAreBackedUpAndAnOlderBackupGivesTodaysLook() {
        val chosen = SubshellSettings(
            dynamicColor = false,
            themeColour = ThemeColour.GREEN,
            themeStyle = ThemeStyle.EXPRESSIVE,
            themeContrast = ThemeContrast.HIGH,
        )
        val stored = chosen.toStorageMap()
        assertEquals("GREEN", stored[SubshellSettings.THEME_COLOUR])
        assertEquals(chosen, SubshellSettings.fromStorageMap(stored))

        val older = stored - setOf(SubshellSettings.THEME_COLOUR, SubshellSettings.THEME_STYLE, SubshellSettings.THEME_CONTRAST)
        val restored = SubshellSettings.fromStorageMap(older)
        assertEquals(ThemeColour.SUBSHELL, restored.themeColour)
        assertEquals(ThemeStyle.TONAL_SPOT, restored.themeStyle)
        assertEquals(ThemeContrast.SYSTEM, restored.themeContrast)

        // A colour a newer app adds is kept aside, not a broken backup.
        val (readable, unread) = SubshellSettings.splitBackupSettingsValues(stored + (SubshellSettings.THEME_COLOUR to "ORANGE_RED"))
        assertEquals(mapOf(SubshellSettings.THEME_COLOUR to "ORANGE_RED"), unread)
        assertEquals("EXPRESSIVE", readable[SubshellSettings.THEME_STYLE])
    }

    private fun Color.isWarm(): Boolean = red > blue && red > 0.5f

    private fun ColorScheme.textPairs(): List<Pair<String, Pair<Color, Color>>> = listOf(
        "onSurface" to (onSurface to surface),
        "onSurface/containerHighest" to (onSurface to surfaceContainerHighest),
        "onSurfaceVariant" to (onSurfaceVariant to surface),
        "onBackground" to (onBackground to background),
        "onPrimary" to (onPrimary to primary),
        "onPrimaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onTertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
        "onError" to (onError to error),
        "onErrorContainer" to (onErrorContainer to errorContainer),
        "inverseOnSurface" to (inverseOnSurface to inverseSurface),
    )
}
