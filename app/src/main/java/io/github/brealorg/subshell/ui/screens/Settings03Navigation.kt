package io.github.brealorg.subshell.ui.screens

import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import io.github.brealorg.subshell.BuildConfig
import io.github.brealorg.subshell.R

// SETTINGSMAP01_SENSITIVE_CONTENT_IS_ONE_SECTION_V1: the section key (not shown text; the
// heading is set_section_sensitive_content).
internal const val SENSITIVE_CONTENT_SECTION = "Sensitive content"

// SETTINGSMAP02_FILTER_CHOICES_ARE_ON_THE_FILTERS_PAGE_V1: search hits for the rows on the
// Content filters page (heading set_content_filters); the page itself is not in this list.
internal const val CONTENT_FILTERS_SECTION = "Content filters"

// SETTINGSREVIEW02_SEARCH_HEADINGS_ARE_THE_PAGES_HEADINGS_V1: was "Home & feeds", which a search
// for "feeds" matched and which named a page the rows are not on.
internal const val NAVIGATION_BARS_SECTION = "Navigation bars"

// SUBSHELL_SETTINGS03A_TASK_BASED_MATERIAL_SETTINGS_V1
internal enum class SettingsDestination(
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int?,
    internal val legacySections: Set<String> = emptySet(),
) {
    ROOT(
        titleRes = R.string.settings_destination_settings_title,
        descriptionRes = null,
    ),
    ACCOUNTS(
        titleRes = R.string.settings_destination_accounts_title,
        descriptionRes = R.string.settings_destination_reddit_accounts_privacy_and_connection_description,
        legacySections = setOf("Accounts", "Account privacy", "Reddit connection"),
    ),
    APPEARANCE(
        titleRes = R.string.settings_destination_appearance_title,
        descriptionRes = R.string.settings_destination_theme_colours_voting_fonts_and_motion_description,
        legacySections = setOf("Appearance", "Accessibility"),
    ),
    NAVIGATION(
        titleRes = R.string.settings_destination_navigation_gestures_title,
        descriptionRes = R.string.settings_destination_controls_side_menu_navigation_bars_and_description,
        legacySections = setOf(NAVIGATION_BARS_SECTION, "Navigation", "Search"),
    ),
    // SETTINGSMAP01_SENSITIVE_CONTENT_IS_ONE_SECTION_V1: NSFW posts, NSFW media and
    // sensitive previews sit together; the privacy rows moved to PRIVACY.
    FEEDS(
        titleRes = R.string.settings_destination_feeds_content_title,
        descriptionRes = R.string.settings_destination_start_feed_sorting_unread_state_sensitive_description,
        legacySections = setOf("Feed", SENSITIVE_CONTENT_SECTION),
    ),
    MEDIA(
        titleRes = R.string.settings_destination_media_links_title,
        descriptionRes = R.string.settings_destination_playback_quality_storage_and_captions_description,
        legacySections = setOf("Media & links"),
    ),
    // SETTINGSMAP01_VIDEO_IS_A_PAGE_UNDER_MEDIA_V1: the video player and its full-screen
    // gestures, opened from Media & links.
    VIDEO(
        titleRes = R.string.all_video,
        descriptionRes = R.string.settings_destination_video_description,
        legacySections = setOf("Video"),
    ),
    COMMENTS(
        titleRes = R.string.settings_destination_comments_notifications_title,
        descriptionRes = R.string.settings_destination_comment_behaviour_actions_and_inbox_alerts_description,
        legacySections = setOf("Comments"),
    ),
    // SETTINGSMAP01_NOTIFICATIONS_ARE_THEIR_OWN_AREA_V1
    NOTIFICATIONS(
        titleRes = R.string.all_notifications,
        descriptionRes = R.string.settings_destination_notifications_description,
        legacySections = setOf("Notifications"),
    ),
    // SETTINGSMAP01_PRIVACY_AND_SECURITY_IS_ITS_OWN_AREA_V1: the app lock was under Feeds & content.
    PRIVACY(
        titleRes = R.string.settings_destination_privacy_security_title,
        descriptionRes = R.string.settings_destination_privacy_security_description,
        legacySections = setOf("Privacy"),
    ),
    BACKUP(
        titleRes = R.string.settings_destination_backup_restore_title,
        descriptionRes = R.string.settings_destination_what_s_backed_up_your_backups_description,
    ),
    ADVANCED(
        titleRes = R.string.settings_destination_advanced_title,
        descriptionRes = R.string.settings_destination_developer_tools_and_diagnostics_description,
        // SETTINGSMAP01_DIAGNOSTICS_IS_UNDER_HELP_V1: Diagnostics opens from Help & about.
        legacySections = setOf("Developer states"),
    ),
    // ISSUE286_SETTINGS_UPDATES_V1
    UPDATES(
        titleRes = R.string.settings_destination_updates_title,
        descriptionRes = R.string.settings_destination_your_version_the_latest_one_and_description,
    ),
    ABOUT(
        titleRes = R.string.settings_destination_help_about_title,
        descriptionRes = R.string.settings_destination_version_help_and_application_information_description,
    ),
    NOTIFICATION_TYPES(
        titleRes = R.string.settings_destination_notification_types_title,
        descriptionRes = R.string.settings_destination_choose_which_reddit_activity_can_notify_description,
    ),
    // ISSUE239_WATCHED_COMMUNITIES_IN_SETTINGS_V1
    NEW_POST_NOTIFICATIONS(
        titleRes = R.string.settings_destination_new_posts_title,
        descriptionRes = R.string.settings_destination_communities_that_notify_you_about_new_description,
    ),
    // SETTINGSREVIEW02_A_SECTION_BELONGS_TO_THE_PAGE_THAT_DRAWS_IT_V1: Languages and the
    // filtered-post count are drawn on this page (ContentFiltersScreen), so it owns their section.
    CONTENT_FILTERS(
        titleRes = R.string.settings_destination_content_filters_title,
        descriptionRes = null,
        legacySections = setOf(CONTENT_FILTERS_SECTION),
    ),
    SENSITIVE_MEDIA_LAB(
        titleRes = R.string.settings_destination_sensitive_media_reddit_lab_title,
        descriptionRes = null,
    ),
    DIAGNOSTICS(
        titleRes = R.string.settings_destination_diagnostics_title,
        descriptionRes = R.string.settings_destination_local_structured_event_history_and_shareable_description,
    );

    companion object {
        fun fromName(name: String): SettingsDestination =
            entries.firstOrNull { it.name == name } ?: ROOT
    }
}

// SETTINGSMAP01_ADVANCED_IS_A_DEBUG_AREA_V1: in a release build Advanced held only the
// row that opened Diagnostics; it is listed where it has developer states.
internal val settingsRootDestinations: List<SettingsDestination> = settingsRootDestinationsFor(BuildConfig.DEBUG)

internal fun settingsRootDestinationsFor(debug: Boolean): List<SettingsDestination> = listOfNotNull(
    SettingsDestination.ACCOUNTS,
    SettingsDestination.APPEARANCE,
    SettingsDestination.NAVIGATION,
    SettingsDestination.FEEDS,
    SettingsDestination.MEDIA,
    SettingsDestination.COMMENTS,
    SettingsDestination.NOTIFICATIONS,
    SettingsDestination.PRIVACY,
    SettingsDestination.BACKUP,
    SettingsDestination.ADVANCED.takeIf { debug },
    SettingsDestination.UPDATES,
    SettingsDestination.ABOUT,
)

internal fun settingsSectionVisible(
    destination: SettingsDestination,
    query: String,
    searchResult: SettingsSearchResult,
    section: String,
    debug: Boolean,
): Boolean {
    if (section == "Developer states" && !debug) return false
    return when (destination) {
        SettingsDestination.ROOT ->
            query.isNotBlank() && searchResult.isSectionVisible(section)
        else ->
            section in destination.legacySections &&
                searchResult.isSectionVisible(section)
    }
}

// TRANSLATE14_SETTINGS_SECTION_TITLES_ARE_RESOURCE_IDS_V1: the mapping
// compared shown (translated) titles with English words, so it missed in
// every other language; it maps resource ids now.
@androidx.annotation.StringRes
internal fun settingsSectionTitle(
    destination: SettingsDestination,
    @androidx.annotation.StringRes legacySection: Int,
): Int = when (destination) {
    // SETTINGSREVIEW02_SEARCH_HEADINGS_ARE_THE_PAGES_HEADINGS_V1: a search hit sits under the
    // heading its page shows ("Navigation bars", not "Home & feeds") where that heading covers the
    // whole section. Navigation and Appearance keep their own name: their sections hold several
    // groups (Gestures, Side menu, Layout; Theme & style, Size & text) and a search shows no
    // group headings.
    SettingsDestination.ROOT -> when (legacySection) {
        R.string.all_home_feeds -> R.string.set_section_navigation_bars
        R.string.all_feed -> R.string.set_section_feed_content
        R.string.all_reddit_connection -> R.string.set_section_connection
        R.string.all_developer_states -> R.string.set_section_developer
        else -> legacySection
    }
    SettingsDestination.APPEARANCE -> when (legacySection) {
        R.string.all_appearance -> R.string.set_section_theme_style
        R.string.all_accessibility -> R.string.set_section_motion
        else -> legacySection
    }
    SettingsDestination.NAVIGATION -> when (legacySection) {
        R.string.all_home_feeds -> R.string.set_section_navigation_bars
        R.string.all_navigation -> R.string.set_section_gestures
        else -> legacySection
    }
    SettingsDestination.FEEDS ->
        if (legacySection == R.string.all_feed) R.string.set_section_feed_content else legacySection
    SettingsDestination.ACCOUNTS ->
        if (legacySection == R.string.all_reddit_connection) R.string.set_section_connection else legacySection
    SettingsDestination.ADVANCED ->
        if (legacySection == R.string.all_developer_states) R.string.set_section_developer else legacySection
    else -> legacySection
}

// SETTINGSREVIEW02_A_RESTORED_SUBPAGE_KNOWS_ITS_PARENT_V1: a page opened straight (fold/unfold,
// a link, the other pane) has no page it came from; Back goes to the page that holds its row.
internal fun settingsDestinationParent(destination: SettingsDestination): SettingsDestination = when (destination) {
    SettingsDestination.VIDEO -> SettingsDestination.MEDIA
    SettingsDestination.DIAGNOSTICS -> SettingsDestination.ABOUT
    SettingsDestination.CONTENT_FILTERS,
    SettingsDestination.SENSITIVE_MEDIA_LAB -> SettingsDestination.FEEDS
    SettingsDestination.NOTIFICATION_TYPES,
    SettingsDestination.NEW_POST_NOTIFICATIONS -> SettingsDestination.NOTIFICATIONS
    else -> SettingsDestination.ROOT
}

internal fun settingsDestinationBackTarget(
    destination: SettingsDestination,
    returnDestination: SettingsDestination,
): SettingsDestination = when (destination) {
    SettingsDestination.ROOT -> SettingsDestination.ROOT
    SettingsDestination.NOTIFICATION_TYPES,
    SettingsDestination.NEW_POST_NOTIFICATIONS,
    SettingsDestination.CONTENT_FILTERS,
    SettingsDestination.SENSITIVE_MEDIA_LAB,
    SettingsDestination.DIAGNOSTICS,
    SettingsDestination.VIDEO,
    SettingsDestination.BACKUP,
    SettingsDestination.UPDATES -> returnDestination
    // Help & about now opens Diagnostics, which returns to it; Help itself goes back to the list.
    SettingsDestination.ABOUT -> SettingsDestination.ROOT
    else -> SettingsDestination.ROOT
}
