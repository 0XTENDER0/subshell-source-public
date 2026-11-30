package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.language.SELECTABLE_LANGUAGES
import io.github.brealorg.subshell.ui.theme.AppTextScale
import io.github.brealorg.subshell.ui.theme.AppUiScale
import io.github.brealorg.subshell.data.RedditListingTimePeriod
import io.github.brealorg.subshell.ui.theme.ThemeMode

enum class NavigationLabelMode(@androidx.annotation.StringRes val labelRes: Int) {
    ON( io.github.brealorg.subshell.R.string.navigation_label_mode_on),
    PARTIAL( io.github.brealorg.subshell.R.string.navigation_label_mode_partial),
    OFF( io.github.brealorg.subshell.R.string.navigation_label_mode_off),
}

// ISSUE211_RANDOM_NSFW_COMMUNITY_V1 / ISSUE319 (owner): where "Random
// community" is offered, with "Random NSFW community" beside it while NSFW
// posts show; chosen in Settings, Off by default. Stored under the #211 key,
// so a placement chosen before (and older backups) keeps working.
enum class RandomCommunityPlacement(@androidx.annotation.StringRes val labelRes: Int) {
    OFF( io.github.brealorg.subshell.R.string.random_nsfw_community_placement_off),
    SEARCH( io.github.brealorg.subshell.R.string.random_nsfw_community_placement_search),
    COMMUNITIES( io.github.brealorg.subshell.R.string.random_nsfw_community_placement_communities),
    MENU( io.github.brealorg.subshell.R.string.random_nsfw_community_placement_menu),
}

// ISSUE230_PINNED_POSTS_FIRST_V1 (owner 2026-10-16): how a community's pinned
// posts show at the top of its feed in every sort; cards by default.
enum class PinnedPostsPresentation(@androidx.annotation.StringRes val labelRes: Int) {
    CARDS( io.github.brealorg.subshell.R.string.pinned_posts_presentation_cards),
    HIGHLIGHTS( io.github.brealorg.subshell.R.string.pinned_posts_presentation_highlights),
}

// ISSUE290_FEEDS_RESUME_WHERE_YOU_LEFT_OFF_V1 (owner, #290): how long a feed
// position kept across a restart counts, and what a feed does with it at start.
enum class FeedPositionAge(@androidx.annotation.StringRes val labelRes: Int, val maxAgeMillis: Long?) {
    ONE_HOUR( io.github.brealorg.subshell.R.string.feed_position_age_one_hour, 60L * 60L * 1000L),
    TWELVE_HOURS( io.github.brealorg.subshell.R.string.feed_position_age_twelve_hours, 12L * 60L * 60L * 1000L),
    ONE_DAY( io.github.brealorg.subshell.R.string.feed_position_age_one_day, 24L * 60L * 60L * 1000L),
    NO_LIMIT( io.github.brealorg.subshell.R.string.feed_position_age_no_limit, null),
}

enum class FeedPositionStart(@androidx.annotation.StringRes val labelRes: Int) {
    SHOW_STORED( io.github.brealorg.subshell.R.string.feed_position_start_show_stored),
    LOAD_NEW( io.github.brealorg.subshell.R.string.feed_position_start_load_new),
}

// ISSUE234_FEED_POST_LAYOUTS_V1 (owner 2026-10-18): how feeds show posts.
enum class PostLayout(@androidx.annotation.StringRes val labelRes: Int) {
    LARGE( io.github.brealorg.subshell.R.string.post_layout_large),
    COMPACT( io.github.brealorg.subshell.R.string.post_layout_compact),
    LIST( io.github.brealorg.subshell.R.string.post_layout_list),
    GRID( io.github.brealorg.subshell.R.string.post_layout_grid),
}

/**
 * POSTSTYLE_EDGE_TO_EDGE_V1 (fork): how a Large post is drawn. Card is how posts always looked.
 * Edge to edge drops the card (no background, no side margin) and gives the media the full width.
 */
enum class PostCardStyle(val label: String) {
    CARD("Card"),
    EDGE_TO_EDGE("Edge to edge"),
}

/**
 * COMMENTSTYLE_COMPACT_V1 (fork): Standard is how comments always looked. Compact packs more
 * comments on a screen: no side margin, no card, no action row (tap a comment's header or use
 * its menu), one straight guide line per level.
 */
enum class CommentLayoutStyle(val label: String) {
    STANDARD("Standard"),
    COMPACT("Compact"),
}

enum class ListThumbnailSide(@androidx.annotation.StringRes val labelRes: Int) {
    RIGHT( io.github.brealorg.subshell.R.string.list_thumbnail_side_right),
    LEFT( io.github.brealorg.subshell.R.string.list_thumbnail_side_left),
}

enum class TabletLayoutMode(@androidx.annotation.StringRes val labelRes: Int) {
    SPLIT( io.github.brealorg.subshell.R.string.tablet_layout_mode_split),
    SINGLE( io.github.brealorg.subshell.R.string.tablet_layout_mode_single),
}

enum class CommunityDiscoveryLayout(@androidx.annotation.StringRes val labelRes: Int) {
    CAROUSEL( io.github.brealorg.subshell.R.string.community_discovery_layout_carousel),
    LIST( io.github.brealorg.subshell.R.string.community_discovery_layout_list),
}

enum class MediaCaptionMode(@androidx.annotation.StringRes val labelRes: Int) {
    OVERLAY( io.github.brealorg.subshell.R.string.media_caption_mode_overlay),
    BELOW_MEDIA( io.github.brealorg.subshell.R.string.media_caption_mode_below_media),
    HIDDEN( io.github.brealorg.subshell.R.string.media_caption_mode_hidden),
}

enum class FullscreenCaptionMode(@androidx.annotation.StringRes val labelRes: Int) {
    WITH_CONTROLS( io.github.brealorg.subshell.R.string.fullscreen_caption_mode_with_controls),
    ALWAYS_VISIBLE( io.github.brealorg.subshell.R.string.fullscreen_caption_mode_always_visible),
}

enum class CommentCollapseMode(@androidx.annotation.StringRes val labelRes: Int) {
    HEADER( io.github.brealorg.subshell.R.string.comment_collapse_mode_header),
    COMMENT( io.github.brealorg.subshell.R.string.comment_collapse_mode_comment),
    // DEFAULTS102_COLLAPSE_BOTH_V1 (owner 2026-11-11): both targets collapse.
    BOTH( io.github.brealorg.subshell.R.string.comment_collapse_mode_both);

    val collapsesFromHeader: Boolean get() = this == HEADER || this == BOTH
    val collapsesFromComment: Boolean get() = this == COMMENT || this == BOTH
}

enum class CommentHierarchyStyle(@androidx.annotation.StringRes val labelRes: Int) {
    GUIDE_LINES( io.github.brealorg.subshell.R.string.comment_hierarchy_style_guide_lines),
    PARENT_CONNECTORS( io.github.brealorg.subshell.R.string.comment_hierarchy_style_parent_connectors),
}

/**
 * ISSUE285_THREAD_COLOURS_V1 (#285, reader request): colour the guide lines of a thread and give
 * each top-level comment a card of its own, so it is easy to see where a thread starts. Off is how
 * comments always looked.
 */
enum class CommentThreadColours(@androidx.annotation.StringRes val labelRes: Int) {
    OFF( io.github.brealorg.subshell.R.string.comment_thread_colours_off),
    BY_DEPTH( io.github.brealorg.subshell.R.string.comment_thread_colours_by_depth),
    ONE_COLOUR( io.github.brealorg.subshell.R.string.comment_thread_colours_one_colour),
}

/**
 * REPLYCONTEXT03_INDENT_SIZE_IS_A_SETTING_V1: how far each reply level steps right (Guide lines).
 * Normal is what REPLYCONTEXT02 introduced; None is the flat look of before.
 */
enum class CommentIndentSize(@androidx.annotation.StringRes val labelRes: Int, val stepDp: Int) {
    NONE( io.github.brealorg.subshell.R.string.comment_indent_size_none, 0),
    SMALL( io.github.brealorg.subshell.R.string.comment_indent_size_small, 4),
    NORMAL( io.github.brealorg.subshell.R.string.comment_indent_size_normal, 6),
    LARGE( io.github.brealorg.subshell.R.string.comment_indent_size_large, 9),
}

internal fun encodeShownLanguages(languages: Set<String>): String =
    languages.filter { it in SELECTABLE_LANGUAGES }.sorted().joinToString(",")

/** Unknown codes are dropped; nothing stored is off. */
internal fun decodeShownLanguages(value: String?): Set<String> =
    value.orEmpty()
        .split(',')
        .map { code -> code.trim().lowercase() }
        .filter { code -> code in SELECTABLE_LANGUAGES }
        .toSet()

enum class DrawerCommunitiesMode(@androidx.annotation.StringRes val labelRes: Int) {
    CURRENT( io.github.brealorg.subshell.R.string.drawer_communities_mode_current),
    COLLAPSIBLE( io.github.brealorg.subshell.R.string.drawer_communities_mode_collapsible),
    FULL( io.github.brealorg.subshell.R.string.drawer_communities_mode_full),
}

enum class VoteColorPalette(@androidx.annotation.StringRes val labelRes: Int) {
    NEUTRAL( io.github.brealorg.subshell.R.string.vote_color_palette_neutral),
    RED_BLUE( io.github.brealorg.subshell.R.string.vote_color_palette_red_blue),
}

enum class VoteControlMode(@androidx.annotation.StringRes val labelRes: Int) {
    // ISSUE278_EACH_COMPACT_SAYS_WHAT_IT_DOES_V1: labels only; stored names unchanged.
    COMFORTABLE( io.github.brealorg.subshell.R.string.vote_control_mode_comfortable),
    COMPACT( io.github.brealorg.subshell.R.string.vote_control_mode_compact),
}

// ISSUE16_CONFIGURABLE_SWIPE_ACTIONS_V1
enum class PostSwipeAction(@androidx.annotation.StringRes val labelRes: Int) {
    NONE( io.github.brealorg.subshell.R.string.post_swipe_action_none),
    UPVOTE( io.github.brealorg.subshell.R.string.post_swipe_action_upvote),
    DOWNVOTE( io.github.brealorg.subshell.R.string.post_swipe_action_downvote),
    SAVE( io.github.brealorg.subshell.R.string.post_swipe_action_save),
    HIDE( io.github.brealorg.subshell.R.string.post_swipe_action_hide),
}

// SWIPEDISTANCE01_THE_READER_PICKS_HOW_FAR_A_SWIPE_GOES_V1 (owner 2026-11-18): the
// distance a post or comment row must travel before its swipe action runs. A fast
// fling still runs the action at any distance. Owner on the Pixel 11 (2026-11-19):
// 40 dp was "extremely short" and 56 dp (Material 3's SwipeToDismissBox value) "what I
// would call short", so the scale moved up one step: SHORT is Material 3's 56 dp.
enum class SwipeDistance(
    @androidx.annotation.StringRes val labelRes: Int,
    val thresholdDp: Int,
) {
    SHORT(io.github.brealorg.subshell.R.string.swipe_distance_short, 56),
    STANDARD(io.github.brealorg.subshell.R.string.swipe_distance_standard, 80),
    LONG(io.github.brealorg.subshell.R.string.swipe_distance_long, 104),
}

// ISSUE310_COMMENT_PICTURES_FOLLOW_A_SETTING_V1: pictures and GIFs in comments load
// always (as before), only on an unmetered network (the signal video autoplay uses),
// or when the reader taps them. Older backups get ALWAYS.
enum class CommentPictureLoading(@androidx.annotation.StringRes val labelRes: Int) {
    ALWAYS(io.github.brealorg.subshell.R.string.comment_picture_loading_always),
    WIFI_ONLY(io.github.brealorg.subshell.R.string.comment_picture_loading_wifi_only),
    TAP_TO_LOAD(io.github.brealorg.subshell.R.string.comment_picture_loading_tap),
}

// metered is null while the network is not known yet: "Wi-Fi only" waits.
internal fun commentPicturesLoadAutomatically(setting: CommentPictureLoading, metered: Boolean?): Boolean =
    when (setting) {
        CommentPictureLoading.ALWAYS -> true
        CommentPictureLoading.WIFI_ONLY -> metered == false
        CommentPictureLoading.TAP_TO_LOAD -> false
    }

enum class CommentSwipeAction(@androidx.annotation.StringRes val labelRes: Int) {
    NONE( io.github.brealorg.subshell.R.string.comment_swipe_action_none),
    UPVOTE( io.github.brealorg.subshell.R.string.comment_swipe_action_upvote),
    DOWNVOTE( io.github.brealorg.subshell.R.string.comment_swipe_action_downvote),
}

// NOTIFY02_ON_BY_DEFAULT_IN_THE_MAIN_APP_V1 (owner, 2026-10-06): inbox
// notifications are on unless the reader turned them off — in the main app
// only; the dev1/dev2 lane builds keep them off so several installed builds do
// not notify the same message.
internal val DefaultSubshellSettings: SubshellSettings by lazy { SubshellSettings() }

internal val INBOX_NOTIFICATIONS_ON_BY_DEFAULT: Boolean =
    io.github.brealorg.subshell.BuildConfig.DEBUG_SLOT.isBlank()

// SETTINGSAUDIT01_DEFAULTS_V1 (settings audit, owner 2026-10-13): the theme
// follows the system; the unread marker is on like Highlight new comments;
// swipe left upvotes and swipe right downvotes, for posts and comments (the
// master switch stays off). They apply to everyone who never changed them.
// Start-up and the SubshellState constructor read these through
// DefaultSubshellSettings, so the defaults live in one place.
data class SubshellSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // SETTINGSREVIEW01_DYNAMIC_COLOUR_ON_BY_DEFAULT_V1 (owner 2026-10-17): Material
    // You colours by default, as on Google's own apps (Android 12+ only).
    val dynamicColor: Boolean = true,
    // ISSUE317_THEME_CHOICES_ARE_BACKED_UP_BESIDE_DYNAMIC_COLOUR_V1 (#317): the basic
    // colour, style and contrast; an older app leaves them unread (BACKUP07) and gives
    // wallpaper colours or Subshell's palette, an older backup gives today's look.
    val themeColour: io.github.brealorg.subshell.ui.theme.ThemeColour = io.github.brealorg.subshell.ui.theme.ThemeColour.SUBSHELL,
    val themeStyle: io.github.brealorg.subshell.ui.theme.ThemeStyle = io.github.brealorg.subshell.ui.theme.ThemeStyle.TONAL_SPOT,
    val themeContrast: io.github.brealorg.subshell.ui.theme.ThemeContrast = io.github.brealorg.subshell.ui.theme.ThemeContrast.SYSTEM,
    val pureBlackDarkTheme: Boolean = false,
    val appTextScale: AppTextScale = AppTextScale.DEFAULT,
    val appUiScale: AppUiScale = AppUiScale.DEFAULT,
    val voteColorPalette: VoteColorPalette = VoteColorPalette.NEUTRAL,
    val voteControlMode: VoteControlMode = VoteControlMode.COMFORTABLE,
    val codeFont: CodeFont = CodeFont.JETBRAINS_MONO,
    val interactionSide: InteractionSide = InteractionSide.RIGHT,
    // DEFAULTS102_OWNER_SETTINGS_BECOME_DEFAULTS_V1 (owner 2026-11-11): the owner set a
    // clean install the way they want it and those values became the defaults.
    val drawerSidePreference: DrawerSidePreference = DrawerSidePreference.RIGHT,
    val commentActionPreference: CommentActionPreference = CommentActionPreference.FOLLOW,
    val commentTimeFormat: CommentTimeFormat = CommentTimeFormat.LOCAL_24_HOUR,
    val commentCollapseMode: CommentCollapseMode = CommentCollapseMode.COMMENT,
    val commentHierarchyStyle: CommentHierarchyStyle = CommentHierarchyStyle.PARENT_CONNECTORS,
    val commentThreadColours: CommentThreadColours = CommentThreadColours.OFF,
    val commentIndentSize: CommentIndentSize = CommentIndentSize.NORMAL,
    // REPLYCONTEXT04_RAIL_FROM_PARENT_IS_A_SETTING_V1: on = the line a reply starts leaves the answered comment's middle.
    val commentRailFromParent: Boolean = true,
    // CLEANURL02_CLEAN_LINKS_SETTING_V1 (owner 2026-11-11): on by default; known tracking
    // parameters are removed from links that are opened, copied or shared.
    val cleanLinks: Boolean = true,
    // ISSUE293_LANGUAGE_FILTER_V1: empty = off (every language shown).
    val shownLanguages: Set<String> = emptySet(),
    val swipeActionsEnabled: Boolean = true,
    val postSwipeLeftAction: PostSwipeAction = PostSwipeAction.UPVOTE,
    val postSwipeRightAction: PostSwipeAction = PostSwipeAction.DOWNVOTE,
    val commentSwipeLeftAction: CommentSwipeAction = CommentSwipeAction.UPVOTE,
    val commentSwipeRightAction: CommentSwipeAction = CommentSwipeAction.DOWNVOTE,
    val swipeDistance: SwipeDistance = SwipeDistance.STANDARD,
    val commentPictureLoading: CommentPictureLoading = CommentPictureLoading.ALWAYS,
    val highlightNewComments: Boolean = true,
    // ISSUE22_COMMENT_AUTHOR_AVATARS_SETTING_V1
    val showCommentAvatars: Boolean = true,
    val topLevelCommentJumpButton: Boolean = false,
    val useSuggestedCommentSort: Boolean = true,
    val showUnreadMarker: Boolean = true,
    val inboxNotificationsEnabled: Boolean = INBOX_NOTIFICATIONS_ON_BY_DEFAULT,
    // NOTIFY01A1_GRANULAR_NOTIFICATION_POLICY_V1
    val notifyReplies: Boolean = true,
    val notifyMentions: Boolean = true,
    val notifyPrivateMessages: Boolean = true,
    val notifyRedditNotices: Boolean = true,
    val notifyModmail: Boolean = true,
    val showNsfwPosts: Boolean = true,
    val sensitiveMediaPreviewMode: SensitiveMediaPreviewMode = SensitiveMediaPreviewMode.BLUR_AND_PRELOAD,
    // NSFWMEDIA01_SHOW_NSFW_MEDIA_SETTING_V1 (owner): off by default, backed up
    // under its own key so older builds restore the rest of the backup.
    val showNsfwMedia: Boolean = true,
    // ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1 (owner 2026-10-29): off by
    // default; watched communities also notify about new comments.
    val notifyNewComments: Boolean = false,
    // ISSUE284_POST_TEXT_COLLAPSES_LIKE_A_COMMENT_V1 (owner, #284): off by
    // default; on the post screen a tap on the title hides the post's text.
    val collapsiblePostText: Boolean = false,
    // ISSUE290_FEEDS_RESUME_WHERE_YOU_LEFT_OFF_V1: off by default, backed up
    // like the other feed settings (the positions themselves never are).
    val resumeFeedPosition: Boolean = false,
    val resumeFeedPositionAge: FeedPositionAge = FeedPositionAge.TWELVE_HOURS,
    val resumeFeedPositionStart: FeedPositionStart = FeedPositionStart.SHOW_STORED,
    val contentFilters: ContentFilters = ContentFilters(),
    val communitySortPreferences: Map<String, CommunitySort> = emptyMap(),
    // ISSUE302_START_FEED_V1 / ISSUE300_DEFAULT_FEED_SORT_V1 (owner 2026-11-13, in the
    // backup): the defaults are today's behaviour, so nothing changes until a reader picks.
    val startFeed: StartFeed = StartFeed.HOME,
    val defaultFeedSort: FeedSort = FeedSort.BEST,
    val defaultCommunitySort: CommunitySort = CommunitySort.HOT,
    val listingTimePeriod: RedditListingTimePeriod = RedditListingTimePeriod.ALL,
    val drawerCommunitiesMode: DrawerCommunitiesMode = DrawerCommunitiesMode.COLLAPSIBLE,
    val drawerRecentCommunities: Boolean = false,
    val backTwiceToExit: Boolean = true,
    // CONTENTFILTER04_FILTERED_SUMMARY_V1: on by default since DEFAULTS102.
    val filteredPostsSummary: Boolean = true,
    // ISSUE206_SAVED_SEARCHES_V1: on by default since DEFAULTS102.
    val savedSearchesEnabled: Boolean = true,
    // ISSUE205_PASSIVE_SCROLL_POSITION_INDICATOR_V1: on by default since DEFAULTS102.
    val scrollPositionIndicator: Boolean = true,
    // ISSUE211_RANDOM_NSFW_COMMUNITY_V1: off by default; only while NSFW is shown.
    val randomCommunityPlacement: RandomCommunityPlacement = RandomCommunityPlacement.OFF,
    // ISSUE230_PINNED_POSTS_FIRST_V1: backed up like the other display settings.
    val pinnedPostsPresentation: PinnedPostsPresentation = PinnedPostsPresentation.CARDS,
    // ISSUE234_FEED_POST_LAYOUTS_V1: backed up (owner); older backups leave them unchanged.
    val postLayout: PostLayout = PostLayout.LARGE,
    val postCardStyle: PostCardStyle = PostCardStyle.CARD,
    val commentLayoutStyle: CommentLayoutStyle = CommentLayoutStyle.STANDARD,
    // SWIPEBACK_V1 (fork): swipe left to right on an open post to go back.
    val swipeBackEnabled: Boolean = false,
    // SWIPEUP_MEDIA_V1 (fork): swipe up in a full screen picture or video to close it (kept under its first name, swipeDownCloseMedia, so saved toggles survive).
    val swipeDownCloseMedia: Boolean = false,
    // DOUBLETAP_FULLSCREEN_V1 (fork): double-tap a video to open it full screen.
    val doubleTapVideoFullscreen: Boolean = false,
    // VIDEO_DOWNLOAD_BUTTON_V1 (fork): a visible Download button on videos instead of only the options menu.
    val videoDownloadButton: Boolean = false,
    // VIDEO_CONTROLS_BAR_V1 (fork): sound and full screen sit beside the seek bar, not in the top corner.
    val videoControlsInTimeline: Boolean = false,
    // FEEDSORT_REMEMBER_V1 (fork): the feed sort survives closing the app.
    val rememberFeedSort: Boolean = true,
    // COMPACT_VOTES_V1 (fork): compact comments show their vote buttons without a tap.
    val compactCommentVoteButtons: Boolean = false,
    // SEARCHBAR_HEADER_V1 (fork): the top bar is a search bar with the sort beside the menu; post layout and account move into the side menu.
    val searchBarHeader: Boolean = false,
    // CREATE_FAB_V1 (fork): the floating Create / Message button.
    val showCreateButton: Boolean = true,
    val listThumbnailSide: ListThumbnailSide = ListThumbnailSide.RIGHT,
    // SETTINGSREVIEW01_MUTED_COMMUNITY_VIEW_IS_BACKED_UP_V1 (owner 2026-10-17): a
    // reading preference, so it travels with the other settings; an older backup
    // without it leaves the current choice unchanged.
    val mutedCommunityDirectViewMode: MutedCommunityDirectViewMode = MutedCommunityDirectViewMode.SHOW_POSTS,
    val communityDiscoveryLayout: CommunityDiscoveryLayout = CommunityDiscoveryLayout.CAROUSEL,
    val navigationLabelMode: NavigationLabelMode = NavigationLabelMode.ON,
    val tabletLayoutMode: TabletLayoutMode = TabletLayoutMode.SPLIT,
    val topBarBehavior: ChromeBehavior = ChromeBehavior.HIDE_ON_SCROLL,
    val bottomBarBehavior: ChromeBehavior = ChromeBehavior.HIDE_ON_SCROLL,
    val mediaLabelsVisible: Boolean = false,
    val mediaCaptionMode: MediaCaptionMode = MediaCaptionMode.OVERLAY,
    val fullscreenCaptionMode: FullscreenCaptionMode = FullscreenCaptionMode.WITH_CONTROLS,
    val subredditLabelStyle: SubredditLabelStyle = SubredditLabelStyle.MODERN,
    val openKeyboardOnSearch: Boolean = true,
    val videoAutoplay: VideoAutoplay = VideoAutoplay.ALWAYS,
    val startVideosMuted: Boolean = true,
    val loopVideos: Boolean = false,
    val wifiVideoQuality: VideoQuality = VideoQuality.HIGH,
    val mobileVideoQuality: VideoQuality = VideoQuality.HIGH,
    val videoTimelineSize: VideoTimelineSize = VideoTimelineSize.STANDARD,
    val playbackOptionsPlacement: PlaybackOptionsPlacement = PlaybackOptionsPlacement.POST_AND_FULLSCREEN,
    val videoSubtitleDefault: VideoSubtitleDefault = VideoSubtitleDefault.WHEN_MARKED,
    val videoAudioDefault: VideoAudioDefault = VideoAudioDefault.VIDEO_DEFAULT,
    val videoDoubleTapSeek: Boolean = true,
    val videoHoldForDoubleSpeed: Boolean = true,
    // ISSUE231_PINCH_TO_ZOOM_VIDEOS_V1 (owner): on by default since DEFAULTS102, backed up.
    val videoPinchToZoom: Boolean = true,
    val videoPictureInPicture: Boolean = false,
    val videoRotateFullscreen: Boolean = true,
    val videoTechnicalDetails: Boolean = false,
    val landscapeVideoGesturesEnabled: Boolean = true,
    val landscapeBrightnessGestureEnabled: Boolean = true,
    val landscapeVolumeGestureEnabled: Boolean = true,
) {
    fun toStorageMap(): Map<String, String> = linkedMapOf(
        THEME_MODE to themeMode.name,
        DYNAMIC_COLOR to dynamicColor.toString(),
        THEME_COLOUR to themeColour.name,
        THEME_STYLE to themeStyle.name,
        THEME_CONTRAST to themeContrast.name,
        PURE_BLACK_DARK_THEME to pureBlackDarkTheme.toString(),
        APP_TEXT_SCALE to appTextScale.name,
        APP_UI_SCALE to appUiScale.name,
        VOTE_COLOR_PALETTE to voteColorPalette.name,
        VOTE_CONTROL_MODE to voteControlMode.name,
        CODE_FONT to codeFont.name,
        INTERACTION_SIDE to interactionSide.name,
        DRAWER_SIDE_PREFERENCE to drawerSidePreference.name,
        COMMENT_ACTION_PREFERENCE to commentActionPreference.name,
        COMMENT_TIME_FORMAT to commentTimeFormat.name,
        COMMENT_COLLAPSE_MODE to commentCollapseMode.name,
        COMMENT_HIERARCHY_STYLE to commentHierarchyStyle.name,
        COMMENT_THREAD_COLOURS to commentThreadColours.name,
        COMMENT_INDENT_SIZE to commentIndentSize.name,
        COMMENT_RAIL_FROM_PARENT to commentRailFromParent.toString(),
        CLEAN_LINKS to cleanLinks.toString(),
        SHOWN_LANGUAGES to encodeShownLanguages(shownLanguages),
        SWIPE_ACTIONS_ENABLED to swipeActionsEnabled.toString(),
        POST_SWIPE_LEFT_ACTION to postSwipeLeftAction.name,
        POST_SWIPE_RIGHT_ACTION to postSwipeRightAction.name,
        COMMENT_SWIPE_LEFT_ACTION to commentSwipeLeftAction.name,
        COMMENT_SWIPE_RIGHT_ACTION to commentSwipeRightAction.name,
        SWIPE_DISTANCE to swipeDistance.name,
        COMMENT_PICTURE_LOADING to commentPictureLoading.name,
        HIGHLIGHT_NEW_COMMENTS to highlightNewComments.toString(),
        SHOW_COMMENT_AVATARS to showCommentAvatars.toString(),
        TOP_LEVEL_COMMENT_JUMP_BUTTON to topLevelCommentJumpButton.toString(),
        USE_SUGGESTED_COMMENT_SORT to useSuggestedCommentSort.toString(),
        SHOW_UNREAD_MARKER to showUnreadMarker.toString(),
        INBOX_NOTIFICATIONS_ENABLED to inboxNotificationsEnabled.toString(),
        NOTIFY_REPLIES to notifyReplies.toString(),
        NOTIFY_MENTIONS to notifyMentions.toString(),
        NOTIFY_PRIVATE_MESSAGES to notifyPrivateMessages.toString(),
        NOTIFY_REDDIT_NOTICES to notifyRedditNotices.toString(),
        NOTIFY_MODMAIL to notifyModmail.toString(),
        SHOW_NSFW_POSTS to showNsfwPosts.toString(),
        SENSITIVE_MEDIA_PREVIEW_MODE to sensitiveMediaPreviewMode.name,
        SHOW_NSFW_MEDIA to showNsfwMedia.toString(),
        NOTIFY_NEW_COMMENTS to notifyNewComments.toString(),
        COLLAPSIBLE_POST_TEXT to collapsiblePostText.toString(),
        RESUME_FEED_POSITION to resumeFeedPosition.toString(),
        RESUME_FEED_POSITION_AGE to resumeFeedPositionAge.name,
        RESUME_FEED_POSITION_START to resumeFeedPositionStart.name,
        COMMUNITY_SORT_PREFERENCES to encodeCommunitySortPreferences(communitySortPreferences),
        START_FEED to startFeed.name,
        DEFAULT_FEED_SORT to defaultFeedSort.name,
        DEFAULT_COMMUNITY_SORT to defaultCommunitySort.name,
        LISTING_TIME_PERIOD to listingTimePeriod.name,
        DRAWER_COMMUNITIES_MODE to drawerCommunitiesMode.name,
        DRAWER_RECENT_COMMUNITIES to drawerRecentCommunities.toString(),
        BACK_TWICE_TO_EXIT to backTwiceToExit.toString(),
        FILTERED_POSTS_SUMMARY to filteredPostsSummary.toString(),
        SAVED_SEARCHES_ENABLED to savedSearchesEnabled.toString(),
        SCROLL_POSITION_INDICATOR to scrollPositionIndicator.toString(),
        RANDOM_COMMUNITY_PLACEMENT to randomCommunityPlacement.name,
        PINNED_POSTS_PRESENTATION to pinnedPostsPresentation.name,
        POST_LAYOUT to postLayout.name,
        POST_CARD_STYLE to postCardStyle.name,
        COMMENT_LAYOUT_STYLE to commentLayoutStyle.name,
        SWIPE_BACK_ENABLED to swipeBackEnabled.toString(),
        SWIPE_DOWN_CLOSE_MEDIA to swipeDownCloseMedia.toString(),
        DOUBLE_TAP_VIDEO_FULLSCREEN to doubleTapVideoFullscreen.toString(),
        VIDEO_DOWNLOAD_BUTTON to videoDownloadButton.toString(),
        VIDEO_CONTROLS_IN_TIMELINE to videoControlsInTimeline.toString(),
        REMEMBER_FEED_SORT to rememberFeedSort.toString(),
        COMPACT_COMMENT_VOTE_BUTTONS to compactCommentVoteButtons.toString(),
        SEARCH_BAR_HEADER to searchBarHeader.toString(),
        SHOW_CREATE_BUTTON to showCreateButton.toString(),
        LIST_THUMBNAIL_SIDE to listThumbnailSide.name,
        MUTED_COMMUNITY_DIRECT_VIEW_MODE to mutedCommunityDirectViewMode.name,
        COMMUNITY_DISCOVERY_LAYOUT to communityDiscoveryLayout.name,
        NAVIGATION_LABEL_MODE to navigationLabelMode.name,
        TABLET_LAYOUT_MODE to tabletLayoutMode.name,
        TOP_BAR_BEHAVIOR to topBarBehavior.name,
        BOTTOM_BAR_BEHAVIOR to bottomBarBehavior.name,
        MEDIA_LABELS_VISIBLE to mediaLabelsVisible.toString(),
        MEDIA_CAPTION_MODE to mediaCaptionMode.name,
        FULLSCREEN_CAPTION_MODE to fullscreenCaptionMode.name,
        SUBREDDIT_LABEL_STYLE to subredditLabelStyle.name,
        OPEN_KEYBOARD_ON_SEARCH to openKeyboardOnSearch.toString(),
        VIDEO_AUTOPLAY to videoAutoplay.name,
        START_VIDEOS_MUTED to startVideosMuted.toString(),
        LOOP_VIDEOS to loopVideos.toString(),
        VIDEO_QUALITY_WIFI to wifiVideoQuality.name,
        VIDEO_QUALITY_MOBILE to mobileVideoQuality.name,
        VIDEO_TIMELINE_SIZE to videoTimelineSize.name,
        PLAYBACK_OPTIONS_PLACEMENT to playbackOptionsPlacement.name,
        VIDEO_SUBTITLE_DEFAULT to videoSubtitleDefault.name,
        VIDEO_AUDIO_DEFAULT to videoAudioDefault.name,
        VIDEO_DOUBLE_TAP_SEEK to videoDoubleTapSeek.toString(),
        VIDEO_HOLD_FOR_DOUBLE_SPEED to videoHoldForDoubleSpeed.toString(),
        VIDEO_PINCH_TO_ZOOM to videoPinchToZoom.toString(),
        VIDEO_PICTURE_IN_PICTURE to videoPictureInPicture.toString(),
        VIDEO_ROTATE_FULLSCREEN to videoRotateFullscreen.toString(),
        VIDEO_TECHNICAL_DETAILS to videoTechnicalDetails.toString(),
        LANDSCAPE_VIDEO_GESTURES_ENABLED to landscapeVideoGesturesEnabled.toString(),
        LANDSCAPE_BRIGHTNESS_GESTURE_ENABLED to landscapeBrightnessGestureEnabled.toString(),
        LANDSCAPE_VOLUME_GESTURE_ENABLED to landscapeVolumeGestureEnabled.toString(),
    ).apply {
        putAll(contentFilters.toStorageMap())
    }

    companion object {
        const val THEME_MODE = "theme_mode"
        const val DYNAMIC_COLOR = "dynamic_color"
        const val THEME_COLOUR = "theme_colour"
        const val THEME_STYLE = "theme_style"
        const val THEME_CONTRAST = "theme_contrast"
        const val PURE_BLACK_DARK_THEME = "pure_black_dark_theme"
        const val APP_TEXT_SCALE = "app_text_scale"
        const val APP_UI_SCALE = "app_ui_scale"
        const val VOTE_COLOR_PALETTE = "vote_color_palette"
        const val VOTE_CONTROL_MODE = "vote_control_mode"
        const val CODE_FONT = "code_font"
        const val INTERACTION_SIDE = "interaction_side"
        const val DRAWER_SIDE_PREFERENCE = "drawer_side_preference"
        const val COMMENT_ACTION_PREFERENCE = "comment_action_preference"
        const val LEGACY_COMMENT_ACTION_PLACEMENT = "comment_action_placement"
        const val COMMENT_TIME_FORMAT = "comment_time_format"
        const val COMMENT_COLLAPSE_MODE = "comment_collapse_mode"
        const val COMMENT_HIERARCHY_STYLE = "comment_hierarchy_style"
        const val COMMENT_THREAD_COLOURS = "comment_thread_colours"
        const val COMMENT_INDENT_SIZE = "comment_indent_size"
        const val COMMENT_RAIL_FROM_PARENT = "comment_rail_from_parent"
        const val CLEAN_LINKS = "clean_links"
        const val SHOWN_LANGUAGES = "shown_languages"
        const val SWIPE_ACTIONS_ENABLED = "swipe_actions_enabled"
        const val POST_SWIPE_LEFT_ACTION = "post_swipe_left_action"
        const val POST_SWIPE_RIGHT_ACTION = "post_swipe_right_action"
        const val COMMENT_SWIPE_LEFT_ACTION = "comment_swipe_left_action"
        const val COMMENT_SWIPE_RIGHT_ACTION = "comment_swipe_right_action"
        const val SWIPE_DISTANCE = "swipe_distance"
        const val COMMENT_PICTURE_LOADING = "comment_picture_loading"
        const val HIGHLIGHT_NEW_COMMENTS = "highlight_new_comments"
        const val SHOW_COMMENT_AVATARS = "show_comment_avatars"
        const val TOP_LEVEL_COMMENT_JUMP_BUTTON = "top_level_comment_jump_button"
        const val USE_SUGGESTED_COMMENT_SORT = "use_suggested_comment_sort"
        const val SHOW_UNREAD_MARKER = "show_unread_marker"
        const val INBOX_NOTIFICATIONS_ENABLED = "inbox_notifications_enabled"
        const val NOTIFY_REPLIES = "notify_replies"
        const val NOTIFY_MENTIONS = "notify_mentions"
        const val NOTIFY_PRIVATE_MESSAGES = "notify_private_messages"
        const val NOTIFY_REDDIT_NOTICES = "notify_reddit_notices"
        const val NOTIFY_MODMAIL = "notify_modmail"
        const val SHOW_NSFW_POSTS = "show_nsfw_posts"
        const val SENSITIVE_MEDIA_PREVIEW_MODE = "sensitive_media_preview_mode"
        const val SHOW_NSFW_MEDIA = "show_nsfw_media"
        const val NOTIFY_NEW_COMMENTS = "notify_new_comments"
        const val COLLAPSIBLE_POST_TEXT = "collapsible_post_text"
        const val RESUME_FEED_POSITION = "resume_feed_position"
        const val RESUME_FEED_POSITION_AGE = "resume_feed_position_age"
        const val RESUME_FEED_POSITION_START = "resume_feed_position_start"
        const val COMMENT_VISIT_HISTORY = "comment_visit_history"
        const val COMMUNITY_SORT_PREFERENCES = "community_sort_preferences"
        const val START_FEED = "start_feed"
        const val DEFAULT_FEED_SORT = "default_feed_sort"
        const val DEFAULT_COMMUNITY_SORT = "default_community_sort"
        const val LISTING_TIME_PERIOD = "listing_time_period"
        const val DISCOVER_EXPANDED = "discover_expanded"
        const val SUBS_EXPLORE_SHORTCUT_MODE = "subs_explore_shortcut_mode"
        const val DRAWER_COMMUNITIES_MODE = "drawer_communities_mode"
        const val DRAWER_VIEW_ALL_COMMUNITIES = "drawer_view_all_communities"
        const val DRAWER_RECENT_COMMUNITIES = "drawer_recent_communities"
        const val BACK_TWICE_TO_EXIT = "back_twice_to_exit"
        const val FILTERED_POSTS_SUMMARY = "filtered_posts_summary"
        const val SAVED_SEARCHES_ENABLED = "saved_searches_enabled"
        const val SCROLL_POSITION_INDICATOR = "scroll_position_indicator"
        const val RANDOM_COMMUNITY_PLACEMENT = "random_nsfw_community_placement"
        const val PINNED_POSTS_PRESENTATION = "pinned_posts_presentation"
        const val POST_LAYOUT = "post_layout"
        const val POST_CARD_STYLE = "post_card_style"
        const val COMMENT_LAYOUT_STYLE = "comment_layout_style"
        const val SWIPE_BACK_ENABLED = "swipe_back_enabled"
        const val SWIPE_DOWN_CLOSE_MEDIA = "swipe_down_close_media"
        const val DOUBLE_TAP_VIDEO_FULLSCREEN = "double_tap_video_fullscreen"
        const val VIDEO_DOWNLOAD_BUTTON = "video_download_button"
        const val VIDEO_CONTROLS_IN_TIMELINE = "video_controls_in_timeline"
        const val REMEMBER_FEED_SORT = "remember_feed_sort"
        const val COMPACT_COMMENT_VOTE_BUTTONS = "compact_comment_vote_buttons"
        const val SEARCH_BAR_HEADER = "search_bar_header"
        const val SHOW_CREATE_BUTTON = "show_create_button"
        const val LIST_THUMBNAIL_SIDE = "list_thumbnail_side"
        const val MUTED_COMMUNITY_DIRECT_VIEW_MODE = MUTED_COMMUNITY_DIRECT_VIEW_MODE_KEY
        const val COMMUNITY_DISCOVERY_LAYOUT = "community_discovery_layout"
        const val NAVIGATION_LABEL_MODE = "navigation_label_mode"
        const val TABLET_LAYOUT_MODE = "tablet_layout_mode"
        const val LEGACY_NAVIGATION_LABELS_VISIBLE = "navigation_labels_visible"
        const val TOP_BAR_BEHAVIOR = "top_bar_behavior"
        const val BOTTOM_BAR_BEHAVIOR = "bottom_bar_behavior"
        const val MEDIA_LABELS_VISIBLE = "media_labels_visible"
        const val MEDIA_CAPTION_MODE = "media_caption_mode"
        const val FULLSCREEN_CAPTION_MODE = "fullscreen_caption_mode"
        const val SUBREDDIT_LABEL_STYLE = "subreddit_label_style"
        const val OPEN_KEYBOARD_ON_SEARCH = "open_keyboard_on_search"
        const val VIDEO_AUTOPLAY = "video_autoplay"
        const val START_VIDEOS_MUTED = "start_videos_muted"
        const val LOOP_VIDEOS = "loop_videos"
        const val LEGACY_VIDEO_QUALITY = "video_quality"
        const val VIDEO_QUALITY_WIFI = "video_quality_wifi"
        const val VIDEO_QUALITY_MOBILE = "video_quality_mobile"
        const val VIDEO_TIMELINE_SIZE = "video_timeline_size"
        const val PLAYBACK_OPTIONS_PLACEMENT = "playback_options_placement"
        const val VIDEO_SUBTITLE_DEFAULT = "video_subtitle_default"
        const val VIDEO_AUDIO_DEFAULT = "video_audio_default"
        const val VIDEO_SPEED_CONTROLS = "video_speed_controls"
        const val VIDEO_DOUBLE_TAP_SEEK = "video_double_tap_seek"
        const val VIDEO_HOLD_FOR_DOUBLE_SPEED = "video_hold_for_double_speed"
        const val VIDEO_PINCH_TO_ZOOM = "video_pinch_to_zoom"
        const val VIDEO_PICTURE_IN_PICTURE = "video_picture_in_picture"
        const val VIDEO_ROTATE_FULLSCREEN = "video_rotate_fullscreen"
        const val VIDEO_TECHNICAL_DETAILS = "video_technical_details"
        const val LANDSCAPE_VIDEO_GESTURES_ENABLED = "landscape_video_gestures_enabled"
        const val LANDSCAPE_BRIGHTNESS_GESTURE_ENABLED = "landscape_brightness_gesture_enabled"
        const val LANDSCAPE_VOLUME_GESTURE_ENABLED = "landscape_volume_gesture_enabled"
        const val REDUCE_MOTION = "reduce_motion"
        const val FEED_PREVIEW_STATE = "feed_preview_state"

        /**
         * SETTINGSAUDIT01_BACKUP_CLEANUP_V1 (settings audit, owner 2026-10-13): keys
         * older backups carry but nothing reads any more (three constants written
         * for settings long gone, and the debug-only Feed preview, now device-local).
         * New backups leave them out; reading an older backup drops them quietly
         * instead of keeping them as unreadable values.
         * ISSUE311_PLAYBACK_SPEED_IS_ALWAYS_OFFERED_V1 (owner 2026-11-22): the
         * Playback speed setting is gone; speed is offered in every video.
         * APPEARANCE01_MOTION_FOLLOWS_ANDROID_ONLY_V1 (owner 2026-11-28): Reduce motion is gone;
         * Android's "Remove animations" is the only switch.
         */
        internal val RETIRED_SETTING_KEYS = setOf(
            DISCOVER_EXPANDED,
            SUBS_EXPLORE_SHORTCUT_MODE,
            DRAWER_VIEW_ALL_COMMUNITIES,
            FEED_PREVIEW_STATE,
            VIDEO_SPEED_CONTROLS,
            REDUCE_MOTION,
        )

        val storageKeys = setOf(
            THEME_MODE,
            DYNAMIC_COLOR,
            THEME_COLOUR,
            THEME_STYLE,
            THEME_CONTRAST,
            PURE_BLACK_DARK_THEME,
            APP_TEXT_SCALE,
            APP_UI_SCALE,
            VOTE_COLOR_PALETTE,
            VOTE_CONTROL_MODE,
            CODE_FONT,
            INTERACTION_SIDE,
            DRAWER_SIDE_PREFERENCE,
            COMMENT_ACTION_PREFERENCE,
            COMMENT_TIME_FORMAT,
            COMMENT_COLLAPSE_MODE,
            COMMENT_HIERARCHY_STYLE,
            COMMENT_THREAD_COLOURS,
            COMMENT_INDENT_SIZE,
            COMMENT_RAIL_FROM_PARENT,
            CLEAN_LINKS,
            SHOWN_LANGUAGES,
            SWIPE_ACTIONS_ENABLED,
            POST_SWIPE_LEFT_ACTION,
            POST_SWIPE_RIGHT_ACTION,
            COMMENT_SWIPE_LEFT_ACTION,
            COMMENT_SWIPE_RIGHT_ACTION,
            SWIPE_DISTANCE,
            COMMENT_PICTURE_LOADING,
            HIGHLIGHT_NEW_COMMENTS,
            SHOW_COMMENT_AVATARS,
            TOP_LEVEL_COMMENT_JUMP_BUTTON,
            USE_SUGGESTED_COMMENT_SORT,
            SHOW_UNREAD_MARKER,
            INBOX_NOTIFICATIONS_ENABLED,
            NOTIFY_REPLIES,
            NOTIFY_MENTIONS,
            NOTIFY_PRIVATE_MESSAGES,
            NOTIFY_REDDIT_NOTICES,
            NOTIFY_MODMAIL,
            SHOW_NSFW_POSTS,
            SENSITIVE_MEDIA_PREVIEW_MODE,
            SHOW_NSFW_MEDIA,
            NOTIFY_NEW_COMMENTS,
            COLLAPSIBLE_POST_TEXT,
            RESUME_FEED_POSITION,
            RESUME_FEED_POSITION_AGE,
            RESUME_FEED_POSITION_START,
            COMMUNITY_SORT_PREFERENCES,
            START_FEED,
            DEFAULT_FEED_SORT,
            DEFAULT_COMMUNITY_SORT,
            LISTING_TIME_PERIOD,
            DRAWER_COMMUNITIES_MODE,
            DRAWER_RECENT_COMMUNITIES,
            BACK_TWICE_TO_EXIT,
            FILTERED_POSTS_SUMMARY,
            SAVED_SEARCHES_ENABLED,
            SCROLL_POSITION_INDICATOR,
            RANDOM_COMMUNITY_PLACEMENT,
            PINNED_POSTS_PRESENTATION,
            POST_LAYOUT,
            POST_CARD_STYLE,
            COMMENT_LAYOUT_STYLE,
            SWIPE_BACK_ENABLED,
            SWIPE_DOWN_CLOSE_MEDIA,
            DOUBLE_TAP_VIDEO_FULLSCREEN,
            VIDEO_DOWNLOAD_BUTTON,
            VIDEO_CONTROLS_IN_TIMELINE,
            REMEMBER_FEED_SORT,
            COMPACT_COMMENT_VOTE_BUTTONS,
            SEARCH_BAR_HEADER,
            SHOW_CREATE_BUTTON,
            LIST_THUMBNAIL_SIDE,
            MUTED_COMMUNITY_DIRECT_VIEW_MODE,
            COMMUNITY_DISCOVERY_LAYOUT,
            NAVIGATION_LABEL_MODE,
            TABLET_LAYOUT_MODE,
            TOP_BAR_BEHAVIOR,
            BOTTOM_BAR_BEHAVIOR,
            MEDIA_LABELS_VISIBLE,
            MEDIA_CAPTION_MODE,
            FULLSCREEN_CAPTION_MODE,
            SUBREDDIT_LABEL_STYLE,
            OPEN_KEYBOARD_ON_SEARCH,
            VIDEO_AUTOPLAY,
            START_VIDEOS_MUTED,
            LOOP_VIDEOS,
            VIDEO_QUALITY_WIFI,
            VIDEO_QUALITY_MOBILE,
            VIDEO_TIMELINE_SIZE,
            PLAYBACK_OPTIONS_PLACEMENT,
            VIDEO_SUBTITLE_DEFAULT,
            VIDEO_AUDIO_DEFAULT,
            VIDEO_DOUBLE_TAP_SEEK,
            VIDEO_HOLD_FOR_DOUBLE_SPEED,
            VIDEO_PINCH_TO_ZOOM,
            VIDEO_PICTURE_IN_PICTURE,
            VIDEO_ROTATE_FULLSCREEN,
            VIDEO_TECHNICAL_DETAILS,
            LANDSCAPE_VIDEO_GESTURES_ENABLED,
            LANDSCAPE_BRIGHTNESS_GESTURE_ENABLED,
            LANDSCAPE_VOLUME_GESTURE_ENABLED,
        ) + ContentFilterType.entries.map(ContentFilterType::storageKey) +
            // CONTENTFILTER03_COMMUNITY_SCOPED_FILTERS_V1
            ContentFilterType.entries.map(ContentFilterType::scopedStorageKey) +
            // ISSUE318: the topic list and its exceptions.
            listOf(CONTENT_FILTER_TOPICS_KEY, CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY)

        /**
         * BACKUP07_ONLY_BACKED_UP_SETTINGS_OVERWRITE_V1
         * Splits a backup's settings into values this build can read and the
         * rest (unknown keys, or a value a newer app wrote, such as a new enum
         * constant). The rest is kept as written instead of rejecting the
         * whole backup, and restore leaves those settings unchanged.
         */
        internal fun splitBackupSettingsValues(
            values: Map<String, String>,
        ): Pair<Map<String, String>, Map<String, String>> {
            // LOWUI_LEGACY_NAVIGATION_LABELS_KEY_RESTORES_V1 (OCB-296): the old
            // navigation-labels key is migrated like the other two legacy keys
            // instead of being set aside as unreadable.
            val known = storageKeys + LEGACY_COMMENT_ACTION_PLACEMENT + LEGACY_VIDEO_QUALITY +
                LEGACY_NAVIGATION_LABELS_VISIBLE
            val defaults = SubshellSettings().toStorageMap()
            val readable = linkedMapOf<String, String>()
            val unread = linkedMapOf<String, String>()
            values.forEach { (key, value) ->
                if (key in RETIRED_SETTING_KEYS) return@forEach
                val usable = key in known &&
                    runCatching { fromStorageMap(defaults + (key to value)) }.isSuccess
                if (usable) readable[key] = value else unread[key] = value
            }
            return readable to unread
        }

        /** The storage keys a backup says something about, legacy keys mapped to their successors. */
        internal fun includedStorageKeys(readable: Map<String, String>): Set<String> = buildSet {
            addAll(readable.keys.filter(storageKeys::contains))
            if (LEGACY_COMMENT_ACTION_PLACEMENT in readable) {
                add(INTERACTION_SIDE)
                add(COMMENT_ACTION_PREFERENCE)
            }
            if (LEGACY_VIDEO_QUALITY in readable) {
                add(VIDEO_QUALITY_WIFI)
                add(VIDEO_QUALITY_MOBILE)
            }
            if (LEGACY_NAVIGATION_LABELS_VISIBLE in readable) add(NAVIGATION_LABEL_MODE)
        }

        fun fromStorageMap(values: Map<String, String>): SubshellSettings {
            require(values.isNotEmpty()) { "Backup settings are empty" }
            val defaults = SubshellSettings().toStorageMap()
            val compatibleValues = defaults + values.filterKeys(storageKeys::contains)
            val legacyCommentActionPlacement = values[LEGACY_COMMENT_ACTION_PLACEMENT]
                ?.let { stored ->
                    CommentActionPlacement.entries.firstOrNull { it.name == stored }
                        ?: throw IllegalArgumentException(
                            "Backup contains an invalid value for $LEGACY_COMMENT_ACTION_PLACEMENT",
                        )
                }
            val legacyVideoQuality = values[LEGACY_VIDEO_QUALITY]?.let { stored ->
                VideoQuality.entries.firstOrNull { it.name == stored }
                    ?: throw IllegalArgumentException(
                        "Backup contains an invalid value for $LEGACY_VIDEO_QUALITY",
                    )
            }
            return SubshellSettings(
                themeMode = enumValue(THEME_MODE, compatibleValues, ThemeMode.entries),
                dynamicColor = booleanValue(DYNAMIC_COLOR, compatibleValues),
                themeColour = enumValue(THEME_COLOUR, compatibleValues, io.github.brealorg.subshell.ui.theme.ThemeColour.entries),
                themeStyle = enumValue(THEME_STYLE, compatibleValues, io.github.brealorg.subshell.ui.theme.ThemeStyle.entries),
                themeContrast = enumValue(THEME_CONTRAST, compatibleValues, io.github.brealorg.subshell.ui.theme.ThemeContrast.entries),
                pureBlackDarkTheme = booleanValue(PURE_BLACK_DARK_THEME, compatibleValues),
                appTextScale = enumValue(APP_TEXT_SCALE, compatibleValues, AppTextScale.entries),
                appUiScale = enumValue(APP_UI_SCALE, compatibleValues, AppUiScale.entries),
                voteColorPalette = enumValue(
                    VOTE_COLOR_PALETTE,
                    compatibleValues,
                    VoteColorPalette.entries,
                ),
                voteControlMode = enumValue(
                    VOTE_CONTROL_MODE,
                    compatibleValues,
                    VoteControlMode.entries,
                ),
                codeFont = enumValue(CODE_FONT, compatibleValues, CodeFont.entries),
                interactionSide = enumValueOrFallback(
                    key = INTERACTION_SIDE,
                    rawValues = values,
                    entries = InteractionSide.entries,
                    fallback = legacyInteractionSide(legacyCommentActionPlacement),
                ),
                drawerSidePreference = enumValueOrFallback(
                    key = DRAWER_SIDE_PREFERENCE,
                    rawValues = values,
                    entries = DrawerSidePreference.entries,
                    // A backup from the legacy comment-placement era keeps following the side;
                    // anything newer without the key gets the default.
                    fallback = if (legacyCommentActionPlacement != null) {
                        DrawerSidePreference.FOLLOW
                    } else {
                        DrawerSidePreference.RIGHT
                    },
                ),
                commentActionPreference = enumValueOrFallback(
                    key = COMMENT_ACTION_PREFERENCE,
                    rawValues = values,
                    entries = CommentActionPreference.entries,
                    fallback = legacyCommentActionPreference(legacyCommentActionPlacement),
                ),
                commentTimeFormat = enumValue(
                    COMMENT_TIME_FORMAT,
                    compatibleValues,
                    CommentTimeFormat.entries,
                ),
                commentCollapseMode = enumValue(
                    COMMENT_COLLAPSE_MODE,
                    compatibleValues,
                    CommentCollapseMode.entries,
                ),
                commentHierarchyStyle = enumValue(
                    COMMENT_HIERARCHY_STYLE,
                    compatibleValues,
                    CommentHierarchyStyle.entries,
                ),
                commentThreadColours = enumValue(
                    COMMENT_THREAD_COLOURS,
                    compatibleValues,
                    CommentThreadColours.entries,
                ),
                commentIndentSize = enumValue(
                    COMMENT_INDENT_SIZE,
                    compatibleValues,
                    CommentIndentSize.entries,
                ),
                commentRailFromParent = booleanValue(COMMENT_RAIL_FROM_PARENT, compatibleValues),
                cleanLinks = booleanValue(CLEAN_LINKS, compatibleValues),
                shownLanguages = decodeShownLanguages(compatibleValues[SHOWN_LANGUAGES]),
                swipeActionsEnabled = booleanValue(SWIPE_ACTIONS_ENABLED, compatibleValues),
                postSwipeLeftAction = enumValue(
                    POST_SWIPE_LEFT_ACTION,
                    compatibleValues,
                    PostSwipeAction.entries,
                ),
                postSwipeRightAction = enumValue(
                    POST_SWIPE_RIGHT_ACTION,
                    compatibleValues,
                    PostSwipeAction.entries,
                ),
                commentSwipeLeftAction = enumValue(
                    COMMENT_SWIPE_LEFT_ACTION,
                    compatibleValues,
                    CommentSwipeAction.entries,
                ),
                commentSwipeRightAction = enumValue(
                    COMMENT_SWIPE_RIGHT_ACTION,
                    compatibleValues,
                    CommentSwipeAction.entries,
                ),
                swipeDistance = enumValue(SWIPE_DISTANCE, compatibleValues, SwipeDistance.entries),
                commentPictureLoading = enumValue(
                    COMMENT_PICTURE_LOADING,
                    compatibleValues,
                    CommentPictureLoading.entries,
                ),
                highlightNewComments = booleanValue(HIGHLIGHT_NEW_COMMENTS, compatibleValues),
                showCommentAvatars = booleanValue(SHOW_COMMENT_AVATARS, compatibleValues),
                topLevelCommentJumpButton = booleanValue(TOP_LEVEL_COMMENT_JUMP_BUTTON, compatibleValues),
                useSuggestedCommentSort = booleanValue(
                    USE_SUGGESTED_COMMENT_SORT,
                    compatibleValues,
                ),
                showUnreadMarker = booleanValue(SHOW_UNREAD_MARKER, compatibleValues),
                inboxNotificationsEnabled = booleanValue(
                    INBOX_NOTIFICATIONS_ENABLED,
                    compatibleValues,
                ),
                notifyReplies = booleanValue(NOTIFY_REPLIES, compatibleValues),
                notifyMentions = booleanValue(NOTIFY_MENTIONS, compatibleValues),
                notifyPrivateMessages = booleanValue(
                    NOTIFY_PRIVATE_MESSAGES,
                    compatibleValues,
                ),
                notifyRedditNotices = booleanValue(
                    NOTIFY_REDDIT_NOTICES,
                    compatibleValues,
                ),
                notifyModmail = booleanValue(NOTIFY_MODMAIL, compatibleValues),
                showNsfwPosts = booleanValue(SHOW_NSFW_POSTS, compatibleValues),
                sensitiveMediaPreviewMode = enumValue(
                    SENSITIVE_MEDIA_PREVIEW_MODE,
                    compatibleValues,
                    SensitiveMediaPreviewMode.entries,
                ),
                showNsfwMedia = booleanValue(SHOW_NSFW_MEDIA, compatibleValues),
                notifyNewComments = booleanValue(NOTIFY_NEW_COMMENTS, compatibleValues),
                collapsiblePostText = booleanValue(COLLAPSIBLE_POST_TEXT, compatibleValues),
                resumeFeedPosition = booleanValue(RESUME_FEED_POSITION, compatibleValues),
                resumeFeedPositionAge = enumValue(
                    RESUME_FEED_POSITION_AGE,
                    compatibleValues,
                    FeedPositionAge.entries,
                ),
                resumeFeedPositionStart = enumValue(
                    RESUME_FEED_POSITION_START,
                    compatibleValues,
                    FeedPositionStart.entries,
                ),
                contentFilters = ContentFilters.fromStorageMap(compatibleValues),
                communitySortPreferences = decodeCommunitySortPreferences(
                    compatibleValues.getValue(COMMUNITY_SORT_PREFERENCES),
                ),
                startFeed = enumValue(START_FEED, compatibleValues, StartFeed.entries),
                defaultFeedSort = enumValue(DEFAULT_FEED_SORT, compatibleValues, FeedSort.entries),
                defaultCommunitySort = enumValue(DEFAULT_COMMUNITY_SORT, compatibleValues, CommunitySort.entries),
                listingTimePeriod = enumValue(
                    LISTING_TIME_PERIOD,
                    compatibleValues,
                    RedditListingTimePeriod.entries,
                ),
                drawerCommunitiesMode = enumValue(
                    DRAWER_COMMUNITIES_MODE,
                    compatibleValues,
                    DrawerCommunitiesMode.entries,
                ),
                drawerRecentCommunities = booleanValue(
                    DRAWER_RECENT_COMMUNITIES,
                    compatibleValues,
                ),
                backTwiceToExit = booleanValue(BACK_TWICE_TO_EXIT, compatibleValues),
                filteredPostsSummary = booleanValue(FILTERED_POSTS_SUMMARY, compatibleValues),
                savedSearchesEnabled = booleanValue(SAVED_SEARCHES_ENABLED, compatibleValues),
                scrollPositionIndicator = booleanValue(SCROLL_POSITION_INDICATOR, compatibleValues),
                randomCommunityPlacement = enumValue(
                    RANDOM_COMMUNITY_PLACEMENT,
                    compatibleValues,
                    RandomCommunityPlacement.entries,
                ),
                pinnedPostsPresentation = enumValue(
                    PINNED_POSTS_PRESENTATION,
                    compatibleValues,
                    PinnedPostsPresentation.entries,
                ),
                postLayout = enumValue(
                    POST_LAYOUT,
                    compatibleValues,
                    PostLayout.entries,
                ),
                postCardStyle = enumValue(
                    POST_CARD_STYLE,
                    compatibleValues,
                    PostCardStyle.entries,
                ),
                commentLayoutStyle = enumValue(
                    COMMENT_LAYOUT_STYLE,
                    compatibleValues,
                    CommentLayoutStyle.entries,
                ),
                swipeBackEnabled = booleanValue(SWIPE_BACK_ENABLED, compatibleValues),
                swipeDownCloseMedia = booleanValue(SWIPE_DOWN_CLOSE_MEDIA, compatibleValues),
                doubleTapVideoFullscreen = booleanValue(DOUBLE_TAP_VIDEO_FULLSCREEN, compatibleValues),
                videoDownloadButton = booleanValue(VIDEO_DOWNLOAD_BUTTON, compatibleValues),
                videoControlsInTimeline = booleanValue(VIDEO_CONTROLS_IN_TIMELINE, compatibleValues),
                rememberFeedSort = booleanValue(REMEMBER_FEED_SORT, compatibleValues),
                compactCommentVoteButtons = booleanValue(COMPACT_COMMENT_VOTE_BUTTONS, compatibleValues),
                searchBarHeader = booleanValue(SEARCH_BAR_HEADER, compatibleValues),
                showCreateButton = booleanValue(SHOW_CREATE_BUTTON, compatibleValues),
                listThumbnailSide = enumValue(
                    LIST_THUMBNAIL_SIDE,
                    compatibleValues,
                    ListThumbnailSide.entries,
                ),
                mutedCommunityDirectViewMode = enumValue(
                    MUTED_COMMUNITY_DIRECT_VIEW_MODE,
                    compatibleValues,
                    MutedCommunityDirectViewMode.entries,
                ),
                communityDiscoveryLayout = enumValue(
                    COMMUNITY_DISCOVERY_LAYOUT,
                    compatibleValues,
                    CommunityDiscoveryLayout.entries,
                ),
                navigationLabelMode = navigationLabelMode(values),
                tabletLayoutMode = enumValue(
                    TABLET_LAYOUT_MODE,
                    compatibleValues,
                    TabletLayoutMode.entries,
                ),
                topBarBehavior = enumValue(TOP_BAR_BEHAVIOR, compatibleValues, ChromeBehavior.entries),
                bottomBarBehavior = enumValue(BOTTOM_BAR_BEHAVIOR, compatibleValues, ChromeBehavior.entries),
                mediaLabelsVisible = booleanValue(MEDIA_LABELS_VISIBLE, compatibleValues),
                mediaCaptionMode = enumValue(
                    MEDIA_CAPTION_MODE,
                    compatibleValues,
                    MediaCaptionMode.entries,
                ),
                fullscreenCaptionMode = enumValue(
                    FULLSCREEN_CAPTION_MODE,
                    compatibleValues,
                    FullscreenCaptionMode.entries,
                ),
                subredditLabelStyle = enumValue(
                    SUBREDDIT_LABEL_STYLE,
                    compatibleValues,
                    SubredditLabelStyle.entries,
                ),
                openKeyboardOnSearch = booleanValue(OPEN_KEYBOARD_ON_SEARCH, compatibleValues),
                videoAutoplay = enumValue(VIDEO_AUTOPLAY, compatibleValues, VideoAutoplay.entries),
                startVideosMuted = booleanValue(START_VIDEOS_MUTED, compatibleValues),
                loopVideos = booleanValue(LOOP_VIDEOS, compatibleValues),
                wifiVideoQuality = videoQualityValue(
                    key = VIDEO_QUALITY_WIFI,
                    rawValues = values,
                    legacyValue = legacyVideoQuality,
                    fallback = VideoQuality.HIGH,
                ),
                mobileVideoQuality = videoQualityValue(
                    key = VIDEO_QUALITY_MOBILE,
                    rawValues = values,
                    legacyValue = legacyVideoQuality,
                    fallback = VideoQuality.HIGH,
                ),
                videoTimelineSize = enumValue(
                    VIDEO_TIMELINE_SIZE,
                    compatibleValues,
                    VideoTimelineSize.entries,
                ),
                playbackOptionsPlacement = enumValue(
                    PLAYBACK_OPTIONS_PLACEMENT,
                    compatibleValues,
                    PlaybackOptionsPlacement.entries,
                ),
                videoSubtitleDefault = enumValue(
                    VIDEO_SUBTITLE_DEFAULT,
                    compatibleValues,
                    VideoSubtitleDefault.entries,
                ),
                videoAudioDefault = enumValue(
                    VIDEO_AUDIO_DEFAULT,
                    compatibleValues,
                    VideoAudioDefault.entries,
                ),
                videoDoubleTapSeek = booleanValue(VIDEO_DOUBLE_TAP_SEEK, compatibleValues),
                videoHoldForDoubleSpeed = booleanValue(VIDEO_HOLD_FOR_DOUBLE_SPEED, compatibleValues),
                videoPinchToZoom = booleanValue(VIDEO_PINCH_TO_ZOOM, compatibleValues),
                videoPictureInPicture = booleanValue(VIDEO_PICTURE_IN_PICTURE, compatibleValues),
                videoRotateFullscreen = booleanValue(VIDEO_ROTATE_FULLSCREEN, compatibleValues),
                videoTechnicalDetails = booleanValue(VIDEO_TECHNICAL_DETAILS, compatibleValues),
                landscapeVideoGesturesEnabled =
                    booleanValue(LANDSCAPE_VIDEO_GESTURES_ENABLED, compatibleValues),
                landscapeBrightnessGestureEnabled =
                    booleanValue(LANDSCAPE_BRIGHTNESS_GESTURE_ENABLED, compatibleValues),
                landscapeVolumeGestureEnabled =
                    booleanValue(LANDSCAPE_VOLUME_GESTURE_ENABLED, compatibleValues),
            )
        }

        private fun <T : Enum<T>> enumValueOrFallback(
            key: String,
            rawValues: Map<String, String>,
            entries: List<T>,
            fallback: T,
        ): T = rawValues[key]?.let { stored ->
            entries.firstOrNull { it.name == stored }
                ?: throw IllegalArgumentException("Backup contains an invalid value for $key")
        } ?: fallback

        private fun videoQualityValue(
            key: String,
            rawValues: Map<String, String>,
            legacyValue: VideoQuality?,
            fallback: VideoQuality,
        ): VideoQuality = rawValues[key]?.let { stored ->
            VideoQuality.entries.firstOrNull { it.name == stored }
                ?: throw IllegalArgumentException("Backup contains an invalid value for $key")
        } ?: legacyValue ?: fallback

        private fun booleanValue(key: String, values: Map<String, String>): Boolean = when (values[key]) {
            "true" -> true
            "false" -> false
            else -> throw IllegalArgumentException("Backup contains an invalid value for $key")
        }

        private fun navigationLabelMode(values: Map<String, String>): NavigationLabelMode {
            values[NAVIGATION_LABEL_MODE]?.let { stored ->
                return NavigationLabelMode.entries.firstOrNull { it.name == stored }
                    ?: throw IllegalArgumentException("Backup contains an invalid value for $NAVIGATION_LABEL_MODE")
            }
            return when (values[LEGACY_NAVIGATION_LABELS_VISIBLE]) {
                "true" -> NavigationLabelMode.ON
                "false" -> NavigationLabelMode.PARTIAL
                null -> NavigationLabelMode.ON
                else -> throw IllegalArgumentException(
                    "Backup contains an invalid value for $LEGACY_NAVIGATION_LABELS_VISIBLE",
                )
            }
        }

        private fun <T : Enum<T>> enumValue(key: String, values: Map<String, String>, entries: List<T>): T =
            entries.firstOrNull { it.name == values[key] }
                ?: throw IllegalArgumentException("Backup contains an invalid value for $key")
    }
}
