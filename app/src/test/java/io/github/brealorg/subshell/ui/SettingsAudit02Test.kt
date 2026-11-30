package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.ui.screens.settingsSearchEntries
import io.github.brealorg.subshell.ui.screens.settingsSearchResult
import io.github.brealorg.subshell.ui.screens.settingsSearchTitles
import io.github.brealorg.subshell.ui.screens.shownLanguagesSummary
import io.github.brealorg.subshell.ui.theme.ThemeMode
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SETTINGSAUDIT02 (code review of Settings, 2026-11-28). */
class SettingsAudit02Test {
    @Test
    fun everySearchEntryHasItsShownTitle() {
        val missing = settingsSearchEntries.map { it.key }.filter { it !in settingsSearchTitles }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun backupsAndHelpAreFoundByTheirTitleInTheAppsLanguage() {
        val nb = mapOf(R.string.set_backups to "Sikkerhetskopier", R.string.set_help_about to "Hjelp og om")
        val shown: (Int) -> String = { nb[it].orEmpty() }
        assertTrue(settingsSearchResult("sikkerhetskopier", shownTitle = shown).isItemVisible("backup"))
        assertTrue(settingsSearchResult("hjelp og om", shownTitle = shown).isItemVisible("about"))
    }

    @Test
    fun languagesAreNamedInTheAppsLanguage() {
        val summary = shownLanguagesSummary(setOf("no", "en"), off = "Av", shownIn = Locale.forLanguageTag("nb"))
        assertEquals("Engelsk, Norsk", summary)
        assertEquals("Av", shownLanguagesSummary(emptySet(), off = "Av", shownIn = Locale.forLanguageTag("nb")))
        assertEquals("English, Norwegian", shownLanguagesSummary(setOf("no", "en")))
    }

    @Test
    fun pickingTheShownSystemThemeKeepsPureBlack() {
        val state = SubshellState(
            initialThemeMode = ThemeMode.SYSTEM,
            initialPureBlackDarkTheme = true,
        )
        assertEquals(ThemeChoice.SYSTEM, state.themeChoice)

        state.updateThemeChoice(ThemeChoice.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, state.themeMode)
        assertTrue(state.pureBlackDarkTheme)
    }
}
