package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.R
import java.util.Locale

internal data class SettingsSearchEntry(
    val key: String,
    val section: String,
    val terms: String,
) {
    val searchableText: String = normalizeSettingsSearchText("$section $terms")
}

/**
 * SEARCHAUDIT01_SETTINGS_SEARCH_FINDS_THE_SHOWN_TITLES_V1 (code review of search, 2026-11-26): the
 * row title each entry stands for, read in the app's language, so a reader using Subshell in
 * Norwegian finds "Tema" or "Varsler" by the name on screen. The English terms above still match.
 */
internal val settingsSearchTitles: Map<String, Int> = mapOf(
    "accounts" to R.string.all_accounts,
    "export-reddit-data" to R.string.set_export_your_reddit_data,
    "online-visibility" to R.string.all_show_online_status,
    "start-feed" to R.string.set_start_feed,
    "default-feed-sort" to R.string.set_feed_sort,
    "default-community-sort" to R.string.set_community_sort,
    "post-layout" to R.string.set_post_layout,
    "unread-marker" to R.string.set_show_unread_marker,
    "show-nsfw-posts" to R.string.set_show_nsfw_posts,
    "content-filters" to R.string.set_content_filters,
    "resume-feed-position" to R.string.set_resume_where_you_left_off,
    "resume-feed-position-age" to R.string.set_keep_my_place_for,
    "resume-feed-position-start" to R.string.set_when_the_app_starts,
    "filtered-posts-summary" to R.string.set_show_filtered_post_count,
    "scroll-position-indicator" to R.string.set_scroll_position_indicator,
    "random-nsfw-community" to R.string.set_random_community,
    "pinned-posts" to R.string.set_pinned_posts,
    "muted-community-direct-view" to R.string.comp_when_opening_a_muted_community,
    "theme-colours" to R.string.set_theme_colours,
    "ui-size" to R.string.set_ui_size,
    "text-size" to R.string.set_text_size,
    "vote-controls" to R.string.set_vote_controls,
    "code-font" to R.string.set_code_font,
    "top-bar-behavior" to R.string.set_top_bar,
    "bottom-navigation-behavior" to R.string.set_bottom_navigation,
    "interaction-side" to R.string.set_interaction_side,
    "community-discovery-layout" to R.string.set_community_discovery,
    "drawer-side" to R.string.set_side_menu_position,
    "drawer-communities" to R.string.set_communities_in_drawer,
    "drawer-recent-communities" to R.string.set_recent_communities_in_drawer,
    "back-twice-to-exit" to R.string.set_press_back_twice_to_exit,
    "launcher-shortcuts" to R.string.set_launcher_shortcuts,
    "reddit-favorite-sync" to R.string.set_sync_favorites_with_reddit,
    "share-into-subshell" to R.string.set_share_into_subshell,
    "navigation-labels" to R.string.set_navigation_labels,
    "tablet-layout-mode" to R.string.set_tablet_mode,
    "subreddit-labels" to R.string.set_communities_labels,
    "hidden-subscriptions-device-unlock" to R.string.set_require_device_unlock_to_view_hidden_communities,
    "app-lock" to R.string.set_lock_subshell,
    "app-lock-delay" to R.string.set_lock_after,
    "your-reading" to R.string.set_your_reading,
    "app-lock-notifications" to R.string.set_hide_notification_content,
    "search-keyboard" to R.string.set_open_keyboard_when_entering_search,
    "shown-languages" to R.string.set_languages,
    "saved-searches" to R.string.set_saved_searches,
    "sensitive-media-previews" to R.string.set_sensitive_media_previews,
    "show-nsfw-media" to R.string.set_show_nsfw_media,
    "clean-links" to R.string.set_clean_links,
    "reddit-link-handling" to R.string.set_open_reddit_links,
    "media-autoplay" to R.string.set_autoplay_videos_and_gifs,
    "comment-picture-loading" to R.string.set_comment_picture_loading,
    "media-muted" to R.string.set_start_videos_muted,
    "media-loop" to R.string.set_loop_videos,
    "video-quality-wifi" to R.string.set_video_quality_on_wi_fi,
    "video-quality-mobile" to R.string.set_video_quality_on_mobile_data,
    "video-subtitle-default" to R.string.set_subtitles,
    "video-audio-default" to R.string.all_audio_tracks,
    "video-double-tap-seek" to R.string.set_double_tap_to_skip,
    "video-hold-double-speed" to R.string.set_hold_for_2_speed,
    "video-pinch-to-zoom" to R.string.set_pinch_to_zoom_videos,
    "video-rotate-fullscreen" to R.string.set_rotate_for_wide_videos,
    "video-technical-details" to R.string.set_technical_details,
    "video-picture-in-picture" to R.string.set_picture_in_picture,
    "playback-options-placement" to R.string.set_playback_options_button,
    "video-timeline-size" to R.string.set_video_timeline_size,
    "media-cache" to R.string.set_media_cache,
    "offline-images" to R.string.set_saved_for_offline,
    "video-cache-limit" to R.string.set_video_cache_size,
    "download-storage" to R.string.set_downloaded_videos,
    "media-captions" to R.string.set_gallery_captions,
    "fullscreen-captions" to R.string.set_fullscreen_gallery_captions,
    "media-labels" to R.string.set_media_labels,
    "landscape-video-gestures" to R.string.set_landscape_swipe_controls,
    "landscape-brightness-gesture" to R.string.set_brightness_gesture,
    "landscape-volume-gesture" to R.string.set_volume_gesture,
    "feed-state" to R.string.set_feed_preview,
    "swipe-actions-enabled" to R.string.set_swipe_actions,
    "post-swipe-left" to R.string.set_post_swipe_left,
    "post-swipe-right" to R.string.set_post_swipe_right,
    "comment-swipe-left" to R.string.set_comment_swipe_left,
    "comment-swipe-right" to R.string.set_comment_swipe_right,
    "swipe-distance" to R.string.set_swipe_distance,
    "comment-hierarchy-style" to R.string.set_comment_hierarchy,
    "comment-thread-colours" to R.string.set_thread_colours,
    "comment-rail-from-parent" to R.string.set_reply_lines_start_in_the_parent,
    "comment-indent-size" to R.string.set_reply_indent,
    "highlight-new-comments" to R.string.set_highlight_new_comments,
    "show-comment-avatars" to R.string.set_show_author_avatars,
    "top-level-comment-jump" to R.string.set_top_level_comment_jump_button,
    "use-suggested-comment-sort" to R.string.set_follow_suggested_comment_sort,
    "comment-actions" to R.string.set_action_placement,
    "comment-time-format" to R.string.set_comment_time,
    "comment-collapse-mode" to R.string.set_collapse_comments,
    "collapsible-post-text" to R.string.set_collapse_post_text,
    "notifications" to R.string.set_inbox_notifications,
    "notification-types" to R.string.set_notification_types,
    "notify-replies" to R.string.sw_replies,
    "notify-mentions" to R.string.sw_mentions,
    "notify-private-messages" to R.string.sw_private_messages,
    "notify-reddit-notices" to R.string.sw_reddit_notices,
    "notify-modmail" to R.string.sw_modmail,
    "new-post-notifications" to R.string.set_new_posts,
    "redreader-compatibility" to R.string.set_redreader_compatibility,
    "diagnostics" to R.string.set_diagnostics,
    "updates" to R.string.set_updates,
    // SETTINGSAUDIT02_EVERY_SEARCH_ENTRY_HAS_ITS_SHOWN_TITLE_V1: the two left out before.
    "backup" to R.string.set_backups,
    "about" to R.string.set_help_about,
    // FORK_SETTINGS_V1: the fork's rows.
    "remember-feed-sort" to R.string.fork_set_remember_feed_sort_title,
    "post-card-style" to R.string.fork_set_post_style_title,
    "search-bar-header" to R.string.fork_set_search_bar_header_title,
    "show-create-button" to R.string.fork_set_show_create_button_title,
    "swipe-back" to R.string.fork_set_swipe_back_title,
    "swipe-down-close-media" to R.string.fork_set_swipe_up_close_media_title,
    "double-tap-video-fullscreen" to R.string.fork_set_double_tap_video_fullscreen_title,
    "video-download-button" to R.string.fork_set_video_download_button_title,
    "video-controls-in-timeline" to R.string.fork_set_video_controls_in_timeline_title,
    "comment-layout-style" to R.string.fork_set_comment_style_title,
    "compact-comment-vote-buttons" to R.string.fork_set_compact_comment_vote_buttons_title,
)

internal data class SettingsSearchResult(
    val query: String,
    val itemKeys: Set<String>,
    val sections: Set<String>,
) {
    val hasMatches: Boolean
        get() = query.isBlank() || itemKeys.isNotEmpty()

    fun isItemVisible(key: String): Boolean = query.isBlank() || key in itemKeys

    fun isSectionVisible(section: String): Boolean = query.isBlank() || section in sections
}

// SETTINGSMAP01_SEARCH_SECTIONS_FOLLOW_THE_PAGES_V1 (2026-11-29): an entry's section is the
// block its row is drawn in, so a moved row is still found where it now lives.
internal val settingsSearchEntries: List<SettingsSearchEntry> = listOf(
    setting("accounts", "Accounts", "Reddit accounts current account switch add connect sign in log out manage"),
    // REDDITEXPORT01_EXPORT_YOUR_REDDIT_DATA_V1
    setting("export-reddit-data", "Accounts", "export your Reddit data download zip csv json saved history posts comments messages subscriptions takeout"),
    setting("online-visibility", "Account privacy", "online status visibility show presence Reddit account privacy"),

    // ISSUE234_FEED_POST_LAYOUTS_V1: the Thumbnail row shows only with List, so its words lead here.
    // ISSUE302_START_FEED_V1 / ISSUE300_DEFAULT_FEED_SORT_V1
    setting("start-feed", "Feed", "start feed default feed open on launch home popular all r/all startup first screen"),
    setting("default-feed-sort", "Feed", "feed sort default sorting home popular all best hot new rising top controversial"),
    setting("default-community-sort", "Feed", "community sort default sorting subreddit hot new rising top controversial remember"),
    setting("post-layout", "Feed", "post layout large compact list grid density cards size small dense columns view thumbnail left right"),
    // POSTSTYLE_EDGE_TO_EDGE_V1
    setting("remember-feed-sort", "Feed", "remember feed sort best hot new top keep restart reopen default"),
    setting("post-card-style", "Feed", "post style card cards edge to edge full width fullscreen no margin padding transparent background flat large"),
    setting("unread-marker", "Feed", "show unread marker post age dot read unread"),
    setting("show-nsfw-posts", SENSITIVE_CONTENT_SECTION, "show NSFW posts 18+ sensitive content"),
    setting("content-filters", "Feed", "content filters words communities domains users flair filter hide"),
    setting("resume-feed-position", "Feed", "resume where you left off remember feed position scroll place restart reopen continue"),
    setting("resume-feed-position-age", "Feed", "keep my place for how long hours day time limit resume position"),
    setting("resume-feed-position-start", "Feed", "when the app starts show where I left off load new posts find my place resume"),
    setting("filtered-posts-summary", CONTENT_FILTERS_SECTION, "filtered posts summary show hidden count reveal filter"),
    setting("scroll-position-indicator", NAVIGATION_BARS_SECTION, "scroll position indicator scrollbar bar where thread comments"),
    setting("random-nsfw-community", "Feed", "random community nsfw shuffle adult surprise"),
    setting("pinned-posts", "Feed", "pinned posts stickied sticky community highlights top"),
    // ISSUE116_EVERY_VISIBLE_SETTING_IS_SEARCHABLE_V1: these rows had no entry,
    // so a search for them found nothing.
    setting("muted-community-direct-view", "Feed", "muted communities mute opening a muted community direct visit show posts spoiler"),

    // ISSUE317_THEME_AND_COLOURS_IS_ITS_OWN_PAGE_V1: theme, dynamic colour and vote colours
    // moved onto the page; a search finds the row that opens it.
    setting(
        "theme-colours",
        "Appearance",
        "theme colours colors mode system light dark pure black oled amoled dynamic wallpaper material you " +
            "device palette subshell orange basic colour red pink purple indigo blue teal green yellow style " +
            "tonal spot neutral vibrant expressive monochrome contrast medium high vote colours theme accent " +
            "upvote downvote",
    ),
    setting("ui-size", "Appearance", "ui size interface size display size density compact smaller larger scale zoom everything oversized"),
    setting("text-size", "Appearance", "text size font size larger smaller scale readability accessibility"),
    setting("vote-controls", "Appearance", "vote controls comfortable compact thumbs arrows score smaller"),
    setting("code-font", "Appearance", "code font monospace JetBrains Mono Iosevka Recursive balanced narrow compact casual"),

    setting("top-bar-behavior", NAVIGATION_BARS_SECTION, "top bar always show visible hide on scroll"),
    // FORK_SETTINGS_V1
    setting("search-bar-header", NAVIGATION_BARS_SECTION, "search bar header top bar wide sort menu post layout account drawer"),
    setting("show-create-button", NAVIGATION_BARS_SECTION, "floating create button fab remove hide new post message"),
    setting("bottom-navigation-behavior", NAVIGATION_BARS_SECTION, "bottom navigation bar always show visible hide on scroll"),

    setting("interaction-side", "Navigation", "interaction side left right controls floating actions media composer"),
    setting("community-discovery-layout", "Navigation", "community discovery popular communities carousel list layout cards rows"),
    setting("drawer-side", "Navigation", "side menu drawer position left right edge"),
    setting("drawer-communities", "Navigation", "communities in drawer simple dropdown full list joined communities"),
    setting("drawer-recent-communities", "Navigation", "recent communities in drawer favorites history"),
    setting("back-twice-to-exit", "Navigation", "press back twice exit confirm leave close app quit"),
    setting("swipe-back", "Navigation", "swipe right go back gesture post open previous screen"),
    setting("launcher-shortcuts", "Navigation", "launcher shortcuts home screen pin favorite communities app icon long press"),
    setting("reddit-favorite-sync", "Accounts", "sync favorites with reddit favourite communities star reddit account"),
    setting("share-into-subshell", "Media & links", "share into subshell share menu share sheet post link text images send"),
    setting("navigation-labels", NAVIGATION_BARS_SECTION, "navigation labels on partial off active label"),
    setting("tablet-layout-mode", "Navigation", "tablet mode layout split single two pane large screen foldable landscape"),
    setting("subreddit-labels", "Appearance", "communities labels community labels subreddit labels modern classic plain prefix community names"),

    setting("hidden-subscriptions-device-unlock", "Privacy", "require device unlock hidden communities subscriptions biometric screen lock"),
    setting("app-lock", "Privacy", "lock subshell app lock biometric fingerprint pin device unlock open launch"),
    setting("app-lock-delay", "Privacy", "lock after delay timeout background minutes hours immediately custom app lock"),
    setting("your-reading", "Privacy", "your reading statistics time spent screen time communities you read usage stats on device"),
    setting("app-lock-notifications", "Privacy", "hide notification content preview app lock private messages modmail"),

    setting("search-keyboard", "Search", "open keyboard entering search focus suggestions scope"),
    setting("shown-languages", CONTENT_FILTERS_SECTION, "languages language filter foreign other languages hide communities search results random english norwegian"),
    setting("saved-searches", "Search", "saved searches save bookmark run again query"),

    setting("sensitive-media-previews", SENSITIVE_CONTENT_SECTION, "sensitive media previews NSFW spoiler blur preload load on tap hide preview"),
    setting("show-nsfw-media", SENSITIVE_CONTENT_SECTION, "show NSFW media without blur unblur uncovered images videos GIFs autoplay"),
    setting("clean-links", "Media & links", "clean links tracking parameters utm fbclid remove tracking short long url privacy"),
    setting("reddit-link-handling", "Media & links", "Open Reddit links reddit links open links browser default Android app links supported domains"),
    setting("media-autoplay", "Media & links", "autoplay videos GIFs one visible media item"),
    setting("comment-picture-loading", "Media & links", "load pictures in comments images GIFs mobile data Wi-Fi only tap to load data saver"),
    setting("media-muted", "Video", "start videos muted volume audio sound"),
    setting("media-loop", "Video", "loop videos repeat replay automatically automatic end"),
    setting("video-quality-wifi", "Video", "video quality Wi-Fi wifi unmetered adaptive ceiling"),
    setting("video-quality-mobile", "Video", "video quality mobile data cellular metered adaptive ceiling"),
    setting("video-subtitle-default", "Video", "subtitles captions closed captions default off android caption settings"),
    setting("video-audio-default", "Video", "audio language track default device language dub"),
    setting("video-double-tap-seek", "Video", "double tap skip seek forward back 10 seconds"),
    setting("video-hold-double-speed", "Video", "hold press 2x double speed faster"),
    setting("video-pinch-to-zoom", "Video", "pinch zoom video magnify enlarge closer look"),
    setting("video-rotate-fullscreen", "Video", "rotate landscape orientation wide video full screen turn"),
    // FORK_SETTINGS_V1
    setting("swipe-down-close-media", "Video", "swipe up close dismiss fullscreen picture image video viewer"),
    setting("double-tap-video-fullscreen", "Video", "double tap video fullscreen enlarge open"),
    setting("video-download-button", "Video", "download button video save visible menu"),
    setting("video-controls-in-timeline", "Video", "sound mute fullscreen buttons seekbar bottom bar top corner controls placement"),
    setting("video-technical-details", "Video", "technical details codecs decoders dropped frames diagnostics developer"),
    setting("video-picture-in-picture", "Video", "picture in picture pip small window background floating"),
    setting("playback-options-placement", "Video", "playback options button gear quality audio subtitles post full screen feed"),
    setting("video-timeline-size", "Video", "video timeline size seekbar slider compact standard large"),
    setting("media-cache", "Media & links", "media cache storage clear cached disk"),
    setting("offline-images", "Media & links", "saved for offline images storage clear offline reading"),
    setting("video-cache-limit", "Media & links", "video cache size limit storage space gigabyte megabyte 1 gb"),
    setting("download-storage", "Media & links", "downloaded videos downloads storage offline delete all files"),
    setting("media-captions", "Media & links", "gallery captions media captions image captions overlay below media hidden links"),
    setting("fullscreen-captions", "Media & links", "fullscreen gallery captions fullscreen captions viewer controls always visible"),
    setting("media-labels", "Media & links", "media labels descriptive image GIF video"),
    setting("landscape-video-gestures", "Video", "fullscreen gestures landscape swipe controls video player"),
    setting("landscape-brightness-gesture", "Video", "brightness gesture fullscreen landscape swipe screen light"),
    setting("landscape-volume-gesture", "Video", "volume gesture fullscreen landscape swipe sound audio"),


    setting("feed-state", "Developer states", "feed preview loading offline error empty content state developer"),

    setting("swipe-actions-enabled", "Navigation", "swipe actions gestures posts comments horizontal enable disable"),
    setting("post-swipe-left", "Navigation", "post swipe left upvote downvote save hide none gesture"),
    setting("post-swipe-right", "Navigation", "post swipe right upvote downvote save hide none gesture"),
    setting("comment-swipe-left", "Navigation", "comment swipe left upvote downvote none gesture"),
    setting("comment-swipe-right", "Navigation", "comment swipe right upvote downvote none gesture"),
    // SWIPEDISTANCE01_THE_READER_PICKS_HOW_FAR_A_SWIPE_GOES_V1
    setting("swipe-distance", "Navigation", "swipe distance sensitivity threshold how far short long sluggish gesture"),
    // COMMENTSTYLE_COMPACT_V1 (fork)
    setting("comment-layout-style", "Comments", "comment style compact standard dense boost density margin padding transparent background cards more comments"),
    setting("compact-comment-vote-buttons", "Comments", "compact comments vote buttons upvote downvote arrows always visible without tap"),
    setting("comment-hierarchy-style", "Comments", "comment hierarchy guide lines parent connectors replies thread"),
    setting("comment-thread-colours", "Comments", "thread colours colors colour color lines guide depth warm cold accent card top level parent comments"),
    setting("comment-rail-from-parent", "Comments", "reply line starts parent middle guide lines rail thread connector"),
    setting("comment-indent-size", "Comments", "reply indent indentation size depth nested replies space left none small normal large"),
    setting("highlight-new-comments", "Comments", "highlight new comments replies"),
    setting("show-comment-avatars", "Comments", "avatars snoovatar profile picture comment author image"),
    setting("top-level-comment-jump", "Comments", "jump next previous top-level parent comment navigate button thread"),
    setting("use-suggested-comment-sort", "Comments", "suggested comment sort Reddit default sorting"),
    setting("comment-actions", "Comments", "comment actions placement follow balanced left right interaction side"),
    setting("comment-time-format", "Comments", "comment time relative local timestamp 24-hour 12-hour am pm"),
    setting("comment-collapse-mode", "Comments", "collapse comments tap header comment both hide replies thread fold"),
    // ISSUE284_POST_TEXT_COLLAPSES_LIKE_A_COMMENT_V1
    setting("collapsible-post-text", "Comments", "collapse post text self text body title hide fold long"),

    setting("notifications", "Notifications", "inbox notifications background activity messages Reddit 15 minute"),
    setting("notification-types", "Notifications", "notification types categories replies mentions private messages Reddit notices Modmail"),
    setting("notify-replies", "Notifications", "replies post comment notifications"),
    setting("notify-mentions", "Notifications", "mentions username notification alerts"),
    setting("notify-private-messages", "Notifications", "private messages PM notifications"),
    setting("notify-reddit-notices", "Notifications", "Reddit notices system messages notification"),
    setting("notify-modmail", "Notifications", "Modmail moderation notification"),
    setting("new-post-notifications", "Notifications", "new posts comments community subreddit notify alert watch follow"),

    setting("redreader-compatibility", "Reddit connection", "RedReader compatibility OAuth client ID account encrypted connection"),
    setting("diagnostics", "Diagnostics", "diagnostics debug troubleshooting event history report share clear privacy"),

    // SETTINGSREVIEW01_BACKUP_CHOICES_ARE_SEARCHABLE_V1: the Backup screen's own
    // switches and retention choices lead to its row.
    setting(
        "backup",
        "Backup & restore",
        "backups saved setups backup restore snapshot import export automatic history folder " +
            "privacy-sensitive hidden communities muted communities post drafts saved moderator responses " +
            "private notes tags keep newest retention before restore safety snapshots",
    ),

    // ISSUE286_SETTINGS_UPDATES_V1
    setting("updates", "About", "updates update version latest check now install download apk new release beta"),
    setting(
        "about",
        "About",
        "help about version build changelog release notes what is new updates history",
    ),
)

// LOWUX3_SETTINGS_SEARCH_SKIPS_ROWS_THE_STATE_HIDES_V1 (OCB-267/278): a match on
// a row the current state does not show (Lock after with the lock off) left a
// lone section heading or a blank list with no "no results"; such keys are
// left out of the result, so sections and hasMatches follow what is shown.
internal fun settingsSearchResult(
    rawQuery: String,
    hiddenKeys: Set<String> = emptySet(),
    shownTitle: (Int) -> String = { "" },
): SettingsSearchResult {
    val query = normalizeSettingsSearchText(rawQuery)
    if (query.isBlank()) {
        return SettingsSearchResult(
            query = "",
            itemKeys = settingsSearchEntries.mapTo(linkedSetOf()) { it.key },
            sections = settingsSearchEntries.mapTo(linkedSetOf()) { it.section },
        )
    }

    val tokens = query.split(' ').filter(String::isNotBlank)
    val matches = settingsSearchEntries.filter { entry ->
        if (entry.key in hiddenKeys) return@filter false
        val title = settingsSearchTitles[entry.key]
            ?.let { runCatching { shownTitle(it) }.getOrDefault("") }
            .orEmpty()
        val text = if (title.isBlank()) entry.searchableText else entry.searchableText + " " + normalizeSettingsSearchText(title)
        tokens.all(text::contains)
    }
    return SettingsSearchResult(
        query = query,
        itemKeys = matches.mapTo(linkedSetOf()) { it.key },
        sections = matches.mapTo(linkedSetOf()) { it.section },
    )
}

private fun setting(key: String, section: String, terms: String) =
    SettingsSearchEntry(key = key, section = section, terms = terms)

private fun normalizeSettingsSearchText(value: String): String =
    value
        .lowercase(Locale.ROOT)
        // Letters of every language: "språk" stayed "spr k" and matched nothing.
        .replace(Regex("[^\\p{L}\\p{N}+]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
