package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** SETTINGSREVIEW02 (owner 2026-11-29, "ja, kjør 1-6 og 8"): findings of the settings-map review. */
class SettingsReview02Test {
    // SETTINGSREVIEW02_A_RESTORED_SUBPAGE_KNOWS_ITS_PARENT_V1
    @Test
    fun aSubpageOpenedStraightGoesBackToThePageThatHoldsItsRow() {
        val expected = mapOf(
            SettingsDestination.VIDEO to SettingsDestination.MEDIA,
            SettingsDestination.DIAGNOSTICS to SettingsDestination.ABOUT,
            SettingsDestination.CONTENT_FILTERS to SettingsDestination.FEEDS,
            SettingsDestination.SENSITIVE_MEDIA_LAB to SettingsDestination.FEEDS,
            SettingsDestination.NOTIFICATION_TYPES to SettingsDestination.NOTIFICATIONS,
            SettingsDestination.NEW_POST_NOTIFICATIONS to SettingsDestination.NOTIFICATIONS,
        )
        expected.forEach { (page, parent) ->
            assertEquals(page.name, parent, settingsDestinationParent(page))
            assertEquals(page.name, parent, settingsDestinationBackTarget(page, settingsDestinationParent(page)))
        }
        settingsRootDestinationsFor(debug = true).forEach { area ->
            assertEquals(area.name, SettingsDestination.ROOT, settingsDestinationParent(area))
        }
    }

    // SETTINGSREVIEW02_SEARCH_HEADINGS_ARE_THE_PAGES_HEADINGS_V1
    @Test
    fun aSearchUsesThePagesHeadingsAndFeedsDoesNotFindTheNavigationBars() {
        assertEquals(R.string.set_section_navigation_bars, settingsSectionTitle(SettingsDestination.ROOT, R.string.all_home_feeds))
        // A section of several groups keeps its own name (Launcher shortcuts is not a gesture).
        assertEquals(R.string.all_navigation, settingsSectionTitle(SettingsDestination.ROOT, R.string.all_navigation))
        assertEquals(R.string.all_appearance, settingsSectionTitle(SettingsDestination.ROOT, R.string.all_appearance))
        assertEquals(R.string.set_section_feed_content, settingsSectionTitle(SettingsDestination.ROOT, R.string.all_feed))
        val keys = settingsSearchResult("feeds").itemKeys
        assertFalse(keys.toString(), "navigation-labels" in keys || "scroll-position-indicator" in keys)
    }
}
