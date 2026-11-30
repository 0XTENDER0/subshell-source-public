package io.github.brealorg.subshell.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Settings03NavigationPolicyTest {
    @Test
    // ISSUE286_SETTINGS_UPDATES_V1: Updates joined the nine, before Help & about.
    // SETTINGSMAP01 (2026-11-29): Notifications and Privacy & security joined after Comments,
    // and Advanced is listed only in a debug build (SettingsMap01Test pins the release list).
    fun rootHasTaskBasedDestinationsInProductOrder() {
        assertEquals(
            listOf(
                SettingsDestination.ACCOUNTS,
                SettingsDestination.APPEARANCE,
                SettingsDestination.NAVIGATION,
                SettingsDestination.FEEDS,
                SettingsDestination.MEDIA,
                SettingsDestination.COMMENTS,
                SettingsDestination.NOTIFICATIONS,
                SettingsDestination.PRIVACY,
                SettingsDestination.BACKUP,
                SettingsDestination.ADVANCED,
                SettingsDestination.UPDATES,
                SettingsDestination.ABOUT,
            ),
            settingsRootDestinationsFor(debug = true),
        )
    }

    @Test
    fun rootWithoutSearchDoesNotRenderTheLegacyScrollWall() {
        val blankSearch = settingsSearchResult("")
        assertFalse(
            settingsSectionVisible(
                destination = SettingsDestination.ROOT,
                query = "",
                searchResult = blankSearch,
                section = "Media & links",
                debug = true,
            ),
        )
    }

    @Test
    fun rowLevelSearchStillSurfacesMatchingLegacyRows() {
        val result = settingsSearchResult("video mobile")
        assertTrue(
            settingsSectionVisible(
                destination = SettingsDestination.ROOT,
                query = "video mobile",
                searchResult = result,
                // SETTINGSMAP01_VIDEO_IS_A_PAGE_UNDER_MEDIA_V1: the video rows are their own section.
                section = "Video",
                debug = true,
            ),
        )
        assertEquals(setOf("video-quality-mobile"), result.itemKeys)
    }

    @Test
    fun taskPagesOwnTheirExpectedLegacySections() {
        val blankSearch = settingsSearchResult("")
        assertTrue(
            settingsSectionVisible(
                SettingsDestination.NAVIGATION,
                "",
                blankSearch,
                NAVIGATION_BARS_SECTION,
                debug = false,
            ),
        )
        assertTrue(
            settingsSectionVisible(
                SettingsDestination.NAVIGATION,
                "",
                blankSearch,
                "Navigation",
                debug = false,
            ),
        )
        assertTrue(
            settingsSectionVisible(
                SettingsDestination.NAVIGATION,
                "",
                blankSearch,
                "Search",
                debug = false,
            ),
        )
        assertFalse(
            settingsSectionVisible(
                SettingsDestination.NAVIGATION,
                "",
                blankSearch,
                "Media & links",
                debug = false,
            ),
        )
    }

    @Test
    fun developerStatesAreDebugOnly() {
        val blankSearch = settingsSearchResult("")
        assertFalse(
            settingsSectionVisible(
                SettingsDestination.ADVANCED,
                "",
                blankSearch,
                "Developer states",
                debug = false,
            ),
        )
        assertTrue(
            settingsSectionVisible(
                SettingsDestination.ADVANCED,
                "",
                blankSearch,
                "Developer states",
                debug = true,
            ),
        )
    }

    @Test
    fun nestedDestinationsReturnToTheirOpeningTaskPage() {
        assertEquals(
            SettingsDestination.FEEDS,
            settingsDestinationBackTarget(
                destination = SettingsDestination.CONTENT_FILTERS,
                returnDestination = SettingsDestination.FEEDS,
            ),
        )
        assertEquals(
            SettingsDestination.MEDIA,
            settingsDestinationBackTarget(
                destination = SettingsDestination.SENSITIVE_MEDIA_LAB,
                returnDestination = SettingsDestination.MEDIA,
            ),
        )
        assertEquals(
            SettingsDestination.ROOT,
            settingsDestinationBackTarget(
                destination = SettingsDestination.NAVIGATION,
                returnDestination = SettingsDestination.MEDIA,
            ),
        )
    }
}
