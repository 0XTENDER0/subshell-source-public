package io.github.brealorg.subshell.ui.app

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.RedditFeedSort
import io.github.brealorg.subshell.data.RedditListingTimePeriod
import io.github.brealorg.subshell.data.RedditMainFeed
import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.CustomFeedCreateRequest
import io.github.brealorg.subshell.data.account.CustomFeedDeleteRequest
import io.github.brealorg.subshell.data.account.CustomFeedPostsUiState
import io.github.brealorg.subshell.data.account.CustomFeedSummary
import io.github.brealorg.subshell.data.account.CustomFeedUpdateRequest
import io.github.brealorg.subshell.data.account.CustomFeedsUiState
import io.github.brealorg.subshell.data.account.RedditCommunityDiscoveryUiState
import io.github.brealorg.subshell.data.account.RedditFeedUiState
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.data.account.RedditModerationUiState
import io.github.brealorg.subshell.data.account.RedditModeratorActionRequest
import io.github.brealorg.subshell.data.account.RedditModeratorActionUiState
import io.github.brealorg.subshell.data.account.RedditModmailListMode
import io.github.brealorg.subshell.data.account.RedditModmailTriageAction
import io.github.brealorg.subshell.data.account.RedditModmailUiState
import io.github.brealorg.subshell.data.account.RedditRemovalReasonUiState
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.inbox.ModmailNotificationTarget
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.FeedSource
import io.github.brealorg.subshell.ui.LocalMainPaneDestination
import io.github.brealorg.subshell.ui.MainDestination
import io.github.brealorg.subshell.ui.ScreenMargin
import io.github.brealorg.subshell.ui.SubshellRoute
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.YOU_BLOCKED_WORKSPACE_PLACEHOLDER
import io.github.brealorg.subshell.ui.YOU_DRAFTS_WORKSPACE_PLACEHOLDER
import io.github.brealorg.subshell.ui.app.ExpandedListDetailSurface
import io.github.brealorg.subshell.ui.app.mainContentPadding
import io.github.brealorg.subshell.ui.screens.CommunitiesScreen
import io.github.brealorg.subshell.ui.screens.CustomFeedBrowser
import io.github.brealorg.subshell.ui.screens.HomeScreen
import io.github.brealorg.subshell.ui.screens.InboxContextualSelection
import io.github.brealorg.subshell.ui.screens.InboxModSection
import io.github.brealorg.subshell.ui.screens.InboxPrimaryTab
import io.github.brealorg.subshell.ui.screens.InboxScreen
import io.github.brealorg.subshell.ui.useExpandedInboxActivityWorkspaceListDetail
import io.github.brealorg.subshell.ui.useExpandedInboxMessagesWorkspaceListDetail
import io.github.brealorg.subshell.ui.useExpandedInboxModQueueWorkspaceListDetail
import io.github.brealorg.subshell.ui.useExpandedSubscriptionsCommunityListDetail
import io.github.brealorg.subshell.ui.useExpandedYouBlockedWorkspaceListDetail
import io.github.brealorg.subshell.ui.useExpandedYouContentWorkspaceListDetail
import io.github.brealorg.subshell.ui.useExpandedYouDraftsWorkspaceListDetail
import io.github.brealorg.subshell.ui.ChromeFollowingPadding
import io.github.brealorg.subshell.ui.visibleChromePadding
import io.github.brealorg.subshell.ui.youContentWorkspaceLabel
import io.github.brealorg.subshell.ui.youContentWorkspacePlaceholder

/**
 * The Main route branch of SubshellApp's route dispatch: the workspace of
 * the current main destination (Home feed, Communities, Inbox with its
 * two-pane variants, You content), bounded and padded for the chrome that
 * SubshellApp's scaffold owns. Moved verbatim; the chrome facts arrive as
 * values and the SubshellApp vars it writes as MutableState.
 */
@Composable
internal fun MainRouteHost(
    customFeeds: CustomFeedsEntryPoints,
    redditFeed: FeedEntryPoints,
    redditCommunity: CommunityEntryPoints,
    redditModeration: ModerationQueueEntryPoints,
    redditModmail: ModmailEntryPoints,
    redditInbox: InboxEntryPoints,
    state: SubshellState,
    route: SubshellRoute.Main,
    padding: PaddingValues,
    screenStateHolder: SaveableStateHolder,
    density: Density,
    layoutDirection: LayoutDirection,
    navInteractionSources: Map<MainDestination, MutableInteractionSource>,
    navigationBarInsetHeight: Dp,
    expandedWindowLayout: Boolean,
    modmailWorkspaceListDetail: Boolean,
    expandedMainLayout: Boolean,
    chromeScrollConnection: NestedScrollConnection,
    // CHROMEFRACTION01_CHROME_PADDING_IS_READ_IN_LAYOUT_V1: read only inside padding.
    topBarHiddenFraction: () -> Float,
    bottomBarHiddenFraction: () -> Float,
    stableMainContentBottomPadding: Dp,
    mainYouProfileContent: @Composable (String, Modifier, PaddingValues, ((io.github.brealorg.subshell.model.Post, String?) -> Unit)?, ((Int) -> Unit)?, ((String) -> Unit)?) -> Unit,
    inboxUnreadCount: Int,
    activeCustomFeed: CustomFeedSummary?,
    authenticatedLandingPending: Boolean,
    authenticatedHomeWithoutSubscriptions: Boolean,
    pendingAuthenticatedLandingAccountIdState: MutableState<String?>,
    inboxContextualSelectionState: MutableState<InboxContextualSelection?>,
    inboxPrimaryTabState: MutableState<InboxPrimaryTab>,
    inboxModSectionState: MutableState<InboxModSection>,
    suppressYouClickState: MutableState<Boolean>,
    accountSwitcherVisibleState: MutableState<Boolean>,
    customFeedFabVisibleState: MutableState<Boolean>,
    customFeedCreateRequestedState: MutableState<Boolean>,
    activeCustomFeedPathState: MutableState<String?>,
) {
    var pendingAuthenticatedLandingAccountId by pendingAuthenticatedLandingAccountIdState
    var inboxContextualSelection by inboxContextualSelectionState
    var inboxPrimaryTab by inboxPrimaryTabState
    var inboxModSection by inboxModSectionState
    var suppressYouClick by suppressYouClickState
    var accountSwitcherVisible by accountSwitcherVisibleState
    var customFeedFabVisible by customFeedFabVisibleState
    var customFeedCreateRequested by customFeedCreateRequestedState
    var activeCustomFeedPath by activeCustomFeedPathState
    val redditModmailState = redditModmail.redditModmailState
    val onLoadRedditModmail = redditModmail.onLoadRedditModmail
    val onAppendRedditModmail = redditModmail.onAppendRedditModmail
    val onSelectRedditModmailListMode = redditModmail.onSelectRedditModmailListMode
    val onOpenRedditModmailConversation = redditModmail.onOpenRedditModmailConversation
    val onSendRedditModmailMessage = redditModmail.onSendRedditModmailMessage
    val onSetRedditModmailArchived = redditModmail.onSetRedditModmailArchived
    val onSetRedditModmailUnread = redditModmail.onSetRedditModmailUnread
    val onVerifyRedditModmailReadState = redditModmail.onVerifyRedditModmailReadState
    val onApplyRedditModmailTriage = redditModmail.onApplyRedditModmailTriage
    val onCloseRedditModmailConversation = redditModmail.onCloseRedditModmailConversation
    val onAuthorizeRedditModmail = redditModmail.onAuthorizeRedditModmail
    val modmailNotificationTarget = redditModmail.modmailNotificationTarget
    val onModmailNotificationConsumed = redditModmail.onModmailNotificationConsumed
    val redditModerationState = redditModeration.redditModerationState
    val onLoadRedditModQueue = redditModeration.onLoadRedditModQueue
    val onAppendRedditModQueue = redditModeration.onAppendRedditModQueue
    val onResolveRedditModerationTarget = redditModeration.onResolveRedditModerationTarget
    val moderationActionState = redditModeration.moderationActionState
    val redditInboxState = redditInbox.redditInboxState
    val onLoadRedditInbox = redditInbox.onLoadRedditInbox
    val onAppendRedditInbox = redditInbox.onAppendRedditInbox
    val onMarkRedditInboxRead = redditInbox.onMarkRedditInboxRead
    val onResolveRedditInboxTarget = redditInbox.onResolveRedditInboxTarget
    val onAuthorizeRedditInbox = redditInbox.onAuthorizeRedditInbox
    val onCancelRedditInboxAuthorization = redditInbox.onCancelRedditInboxAuthorization
    val customFeedsState = customFeeds.customFeedsState
    val customFeedPostsState = customFeeds.customFeedPostsState
    val onRequestHiddenSubscriptionsUnlock = customFeeds.onRequestHiddenSubscriptionsUnlock
    val onLoadCustomFeeds = customFeeds.onLoadCustomFeeds
    val onLoadCustomFeedPosts = customFeeds.onLoadCustomFeedPosts
    val onAppendCustomFeedPosts = customFeeds.onAppendCustomFeedPosts
    val onCreateCustomFeed = customFeeds.onCreateCustomFeed
    val onUpdateCustomFeed = customFeeds.onUpdateCustomFeed
    val onDeleteCustomFeed = customFeeds.onDeleteCustomFeed
    val onResetCustomFeedCreate = customFeeds.onResetCustomFeedCreate
    val onResetCustomFeedManage = customFeeds.onResetCustomFeedManage
    val communityMembershipState = redditCommunity.communityMembershipState
    val onChangeCommunityMembership = redditCommunity.onChangeCommunityMembership
    val redditCommunityDiscoveryState = redditCommunity.redditCommunityDiscoveryState
    val onLoadRedditCommunityDiscovery = redditCommunity.onLoadRedditCommunityDiscovery
    val redditFeedState = redditFeed.redditFeedState
    val onRefreshRedditFeed = redditFeed.onRefreshRedditFeed
    val onAppendRedditFeed = redditFeed.onAppendRedditFeed
    val redditSubscriptionsState = redditFeed.redditSubscriptionsState
    val onLoadRedditSubscriptions = redditFeed.onLoadRedditSubscriptions
Box(
    modifier = Modifier
        .fillMaxSize()
        .nestedScroll(chromeScrollConnection),
) {
    // A11Y01A2_EXPANDED_MAIN_NAVIGATION_RAIL_V1: the rail moved beside the whole
    // app (SubshellApp, M3224_NAVIGATION_RAIL_FROM_MEDIUM_WIDTH_V1).

    AnimatedContent(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxHeight()
            // M3224_ONE_LIST_DETAIL_GEOMETRY_V1: splits take the full width; a single
            // pane centres itself at the reading width (readingColumn).
            .fillMaxWidth(),
        targetState = route.destination,
    transitionSpec = {
        if (state.motionReduced) {
            EnterTransition.None togetherWith ExitTransition.None
        } else {
            fadeIn() togetherWith fadeOut()
        }
    },
    label = "main navigation",
) { destination ->
    // VIDEOTABSWITCH01: each pane knows its own tab (a feed fading out pauses).
    CompositionLocalProvider(LocalMainPaneDestination provides destination) {
    screenStateHolder.SaveableStateProvider("main-${destination.name}") {
        when (destination) {
            MainDestination.HOME -> {
                val homeContentPadding = mainContentPadding(
                    scaffoldPadding = padding,
                    layoutDirection = layoutDirection,
                    horizontal = ScreenMargin,
                    topExtra = 8.dp,
                    bottomExtra = stableMainContentBottomPadding,
                )
                val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
                val homeVideoViewportPadding = ChromeFollowingPadding(
                    start = 0.dp,
                    end = 0.dp,
                    top = {
                        visibleChromePadding(
                            totalPadding = padding.calculateTopPadding(),
                            hiddenFraction = topBarHiddenFraction(),
                            minimumPadding = statusBarTop,
                        )
                    },
                    bottom = {
                        visibleChromePadding(
                            totalPadding = padding.calculateBottomPadding(),
                            hiddenFraction = bottomBarHiddenFraction(),
                            minimumPadding = navigationBarInsetHeight,
                        )
                    },
                )
                if (activeCustomFeed != null) {
                    CustomFeedBrowser(
                        modifier = Modifier.readingColumn(),
                        state = state,
                        accountStableId = state.activeAccountId,
                        feed = activeCustomFeed,
                        postsState = customFeedPostsState,
                        contentPadding = homeContentPadding,
                        videoViewportPadding = homeVideoViewportPadding,
                        showContextHeader = false,
                        onBack = { activeCustomFeedPath = null },
                        onRefresh = {
                            onLoadCustomFeedPosts(
                                state.activeAccountId,
                                activeCustomFeed.path,
                                true,
                            )
                        },
                        onLoadInitial = {
                            onLoadCustomFeedPosts(
                                state.activeAccountId,
                                activeCustomFeed.path,
                                false,
                            )
                        },
                        onAppend = {
                            onAppendCustomFeedPosts(
                                state.activeAccountId,
                                activeCustomFeed.path,
                            )
                        },
                    )
                } else {
                    HomeScreen(
                        // M3224_READING_WIDTH_V1
                        modifier = Modifier.readingColumn(),
                        state = state,
                        redditFeedState = redditFeedState,
                        onRefreshRedditFeed = onRefreshRedditFeed,
                        onAppendRedditFeed = onAppendRedditFeed,
                        authenticatedLandingPending =
                            authenticatedLandingPending,
                        authenticatedHomeWithoutSubscriptions =
                            authenticatedHomeWithoutSubscriptions,
                        onBrowsePopular = {
                            pendingAuthenticatedLandingAccountId = null
                            state.selectFeedSource(
                                FeedSource.POPULAR,
                            )
                        },
                        onFindCommunities = {
                            pendingAuthenticatedLandingAccountId = null
                            state.openCommunityExplore()
                        },
                        contentPadding = homeContentPadding,
                        videoViewportPadding = homeVideoViewportPadding,
                    )
                }
            }
            MainDestination.SUBS -> {
                val subscriptionsCommunityListDetail =
                    useExpandedSubscriptionsCommunityListDetail(
                        expandedWindow = expandedWindowLayout,
                        supportedOrigin = true,
                        tabletLayoutMode = state.tabletLayoutMode,
                    )

                if (subscriptionsCommunityListDetail) {
                    // NEXT01A5_SUBSCRIPTIONS_COMMUNITY_MAIN_TWO_PANE_V1
                    screenStateHolder.SaveableStateProvider(
                        "subscriptions-community-workspace",
                    ) {
                        ExpandedListDetailSurface(
                            // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                            showListHeader = false,
scaffoldPadding = padding,
                            listTitle = stringResource(R.string.all_communities),
                            listSubtitle = null,
                            listContent = { listModifier ->
                            CommunitiesScreen(
                                modifier = listModifier,
                                state = state,
                                redditSubscriptionsState =
                                    redditSubscriptionsState,
                                onLoadRedditSubscriptions =
                                    onLoadRedditSubscriptions,
                                redditCommunityDiscoveryState =
                                    redditCommunityDiscoveryState,
                                onLoadRedditCommunityDiscovery =
                                    onLoadRedditCommunityDiscovery,
                                communityMembershipState =
                                    communityMembershipState,
                                onChangeCommunityMembership =
                                    onChangeCommunityMembership,
                                customFeedsState = customFeedsState,
                                onLoadCustomFeeds = onLoadCustomFeeds,
                                onRequestHiddenSubscriptionsUnlock =
                                    onRequestHiddenSubscriptionsUnlock,
                                onOpenCustomFeedAtHome = { feedPath ->
                                    pendingAuthenticatedLandingAccountId = null
                                    activeCustomFeedPath = feedPath
                                    state.navigate(MainDestination.HOME)
                                },
                                customFeedPostsState = customFeedPostsState,
                                onLoadCustomFeedPosts = onLoadCustomFeedPosts,
                                onAppendCustomFeedPosts = onAppendCustomFeedPosts,
                                customFeedCreateRequested = customFeedCreateRequested,
                                onCustomFeedCreateRequestConsumed = {
                                    customFeedCreateRequested = false
                                },
                                onCustomFeedFabVisibilityChanged = { visible ->
                                    customFeedFabVisible = visible
                                    if (!visible) customFeedCreateRequested = false
                                },
                                onCreateCustomFeed = onCreateCustomFeed,
                                onUpdateCustomFeed = onUpdateCustomFeed,
                                onDeleteCustomFeed = onDeleteCustomFeed,
                                onResetCustomFeedCreate = onResetCustomFeedCreate,
                                onResetCustomFeedManage = onResetCustomFeedManage,
                                // NEXT01A5_SPLIT_SUBSCRIPTIONS_CONTENT_PADDING_V1
                                contentPadding = PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                            )
                            },
                            detailContent = { detailModifier ->
                                Box(
                                    modifier = detailModifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.scr_select_a_community),
                                        style = MaterialTheme.typography.titleMedium,
                                        color =
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                } else {
                    CommunitiesScreen(
                        modifier = Modifier.readingColumn(),
                        state = state,
                        redditSubscriptionsState =
                            redditSubscriptionsState,
                        onLoadRedditSubscriptions =
                            onLoadRedditSubscriptions,
                        redditCommunityDiscoveryState =
                            redditCommunityDiscoveryState,
                        onLoadRedditCommunityDiscovery =
                            onLoadRedditCommunityDiscovery,
                        communityMembershipState =
                            communityMembershipState,
                        onChangeCommunityMembership =
                            onChangeCommunityMembership,
                        customFeedsState = customFeedsState,
                        onLoadCustomFeeds = onLoadCustomFeeds,
                        onRequestHiddenSubscriptionsUnlock =
                            onRequestHiddenSubscriptionsUnlock,
                        onOpenCustomFeedAtHome = { feedPath ->
                            pendingAuthenticatedLandingAccountId = null
                            activeCustomFeedPath = feedPath
                            state.navigate(MainDestination.HOME)
                        },
                        customFeedPostsState = customFeedPostsState,
                        onLoadCustomFeedPosts = onLoadCustomFeedPosts,
                        onAppendCustomFeedPosts = onAppendCustomFeedPosts,
                        customFeedCreateRequested = customFeedCreateRequested,
                        onCustomFeedCreateRequestConsumed = {
                            customFeedCreateRequested = false
                        },
                        onCustomFeedFabVisibilityChanged = { visible ->
                            customFeedFabVisible = visible
                            if (!visible) customFeedCreateRequested = false
                        },
                        onCreateCustomFeed = onCreateCustomFeed,
                        onUpdateCustomFeed = onUpdateCustomFeed,
                        onDeleteCustomFeed = onDeleteCustomFeed,
                        onResetCustomFeedCreate = onResetCustomFeedCreate,
                        onResetCustomFeedManage = onResetCustomFeedManage,
                        // SUBS01B6_COMPACT_EXPLORE_LAUNCHER_SPACING_V1
                        // ISSUE274_COMMUNITIES_TABS_FOLLOW_THE_TOP_BAR_V1 (owner): the
                        // tabs sit above four lists, so they stayed put under an empty
                        // band when the top bar hid. They follow the bar up to the
                        // status bar, as tabs under a scrolling app bar do.
                        contentPadding = run {
                            val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
                            ChromeFollowingPadding(
                                start = padding.calculateStartPadding(layoutDirection) + ScreenMargin,
                                end = padding.calculateEndPadding(layoutDirection) + ScreenMargin,
                                top = {
                                    visibleChromePadding(
                                        totalPadding = padding.calculateTopPadding(),
                                        hiddenFraction = topBarHiddenFraction(),
                                        minimumPadding = statusBarTop,
                                    ) + 4.dp
                                },
                                bottom = { stableMainContentBottomPadding },
                            )
                        },
                    )
                }
            }
            MainDestination.INBOX -> {
                val inboxActivityWorkspaceListDetail =
                    useExpandedInboxActivityWorkspaceListDetail(
                        expandedWindow = expandedWindowLayout,
                        selectedTab = inboxPrimaryTab,
                        tabletLayoutMode = state.tabletLayoutMode,
                    )

                // NEXT01A3A_SHARED_MAIN_INBOX_HOST_V1
                val mainInboxContent:
                    @Composable (Modifier, PaddingValues) -> Unit =
                    { inboxModifier, inboxContentPadding ->
                        InboxScreen(
                            modifier = inboxModifier,
                            state = state,
                            selectedPrimaryTab = inboxPrimaryTab,
                            controlledModSection = inboxModSection,
                            showSelectedModmailThread =
                                !modmailWorkspaceListDetail,
                            redditInboxState = redditInboxState,
                            onLoadRedditInbox = onLoadRedditInbox,
                            onAppendRedditInbox = onAppendRedditInbox,
                            onMarkRedditInboxRead = onMarkRedditInboxRead,
                            onResolveRedditInboxTarget = onResolveRedditInboxTarget,
                            onAuthorizeRedditInbox = onAuthorizeRedditInbox,
                            onCancelRedditInboxAuthorization = onCancelRedditInboxAuthorization,
                            redditModerationState = redditModerationState,
                            onLoadRedditModQueue = onLoadRedditModQueue,
                            onAppendRedditModQueue = onAppendRedditModQueue,
                            onResolveRedditModerationTarget =
                                onResolveRedditModerationTarget,
                            moderationActionState = moderationActionState,
                            redditModmailState = redditModmailState,
                            onLoadRedditModmail = onLoadRedditModmail,
                            onAppendRedditModmail = onAppendRedditModmail,
                            onSelectRedditModmailListMode = onSelectRedditModmailListMode,
                            onOpenRedditModmailConversation =
                                onOpenRedditModmailConversation,
                            onSendRedditModmailMessage =
                                onSendRedditModmailMessage,
                            onSetRedditModmailArchived = onSetRedditModmailArchived,
                            onSetRedditModmailUnread = onSetRedditModmailUnread,
                            onVerifyRedditModmailReadState =
                                onVerifyRedditModmailReadState,
                            onApplyRedditModmailTriage = onApplyRedditModmailTriage,
                            onCloseRedditModmailConversation =
                                onCloseRedditModmailConversation,
                            onAuthorizeRedditModmail = onAuthorizeRedditModmail,
                            modmailNotificationTarget = modmailNotificationTarget,
                            onModmailNotificationConsumed =
                                onModmailNotificationConsumed,
                            onPrimaryTabChanged = { inboxPrimaryTab = it },
                            onModSectionChanged = { inboxModSection = it },
                            onContextualSelectionChanged = { selection ->
                                inboxContextualSelection = selection
                            },
                            contentPadding = inboxContentPadding,
                        )
                    }

                if (inboxActivityWorkspaceListDetail) {
                    // NEXT01A3A_INBOX_ACTIVITY_WORKSPACE_TWO_PANE_V1
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.all_inbox),
                        listSubtitle = stringResource(R.string.all_activity),
                        listContent = { listModifier ->
                            mainInboxContent(
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.scr_select_activity),
                                    style =
                                        MaterialTheme.typography.titleMedium,
                                    color =
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                } else if (
                    useExpandedInboxMessagesWorkspaceListDetail(
                        expandedWindow = expandedWindowLayout,
                        selectedTab = inboxPrimaryTab,
                        tabletLayoutMode = state.tabletLayoutMode,
                    )
                ) {
                    // NEXT01A3B_INBOX_MESSAGES_WORKSPACE_TWO_PANE_V1
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.all_inbox),
                        listSubtitle = stringResource(R.string.all_messages),
                        listContent = { listModifier ->
                            mainInboxContent(
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.scr_select_a_conversation),
                                    style =
                                        MaterialTheme.typography.titleMedium,
                                    color =
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                } else if (
                    useExpandedInboxModQueueWorkspaceListDetail(
                        expandedWindow = expandedWindowLayout,
                        selectedTab = inboxPrimaryTab,
                        selectedModSection = inboxModSection,
                        tabletLayoutMode = state.tabletLayoutMode,
                    )
                ) {
                    // NEXT01A3C_INBOX_MOD_QUEUE_WORKSPACE_TWO_PANE_V1
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.all_inbox),
                        listSubtitle = stringResource(R.string.all_mod_queue),
                        listContent = { listModifier ->
                            mainInboxContent(
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.scr_select_a_queue_item),
                                    style =
                                        MaterialTheme.typography.titleMedium,
                                    color =
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                } else if (modmailWorkspaceListDetail) {
                    // NEXT01A3D_INBOX_MODMAIL_WORKSPACE_TWO_PANE_V1
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.all_inbox),
                        listSubtitle = stringResource(R.string.all_mod_modmail),
                        listContent = { listModifier ->
                            mainInboxContent(
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                            )
                        },
                        detailContent = { detailModifier ->
                            val selectedModmailThread =
                                redditModmailState.thread?.takeIf { thread ->
                                    redditModmailState.matches(
                                        state.activeAccountId,
                                    ) &&
                                        redditModmailState
                                            .selectedConversationId ==
                                        thread.conversation.id
                                }

                            when {
                                selectedModmailThread != null -> {
                                    // NAVAUDIT01_EACH_MODMAIL_CONVERSATION_KEEPS_ITS_OWN_PLACE_V1 (code
                                    // review 2026-11-29): per account and conversation, saved across a
                                    // rotation; one shared state opened B at A's scroll position.
                                    val detailListState =
                                        androidx.compose.runtime.saveable.rememberSaveable(
                                            state.activeAccountId,
                                            selectedModmailThread.conversation.id,
                                            saver = androidx.compose.foundation.lazy.LazyListState.Saver,
                                        ) { androidx.compose.foundation.lazy.LazyListState() }

                                    io.github.brealorg.subshell.ui.screens
                                        .InboxModmailThreadSurface(
                                            modifier = detailModifier,
                                            thread = selectedModmailThread,
                                            state = state,
                                            redditModmailState =
                                                redditModmailState,
                                            accountStableId =
                                                state.activeAccountId,
                                            authenticated =
                                                state.activeAccountIsAuthenticated,
                                            listState = detailListState,
                                            applySystemBars = false,
                                            showBackButton = false,
                                            onOpenRedditModmailConversation = {
                                                    account,
                                                    conversationId,
                                                ->
                                                onOpenRedditModmailConversation(
                                                    account,
                                                    conversationId,
                                                )
                                            },
                                            onSendRedditModmailMessage = {
                                                    account,
                                                    conversationId,
                                                    body,
                                                    internal,
                                                    authorHidden,
                                                ->
                                                onSendRedditModmailMessage(
                                                    account,
                                                    conversationId,
                                                    body,
                                                    internal,
                                                    authorHidden,
                                                )
                                            },
                                            onSetRedditModmailArchived = {
                                                    account,
                                                    conversationId,
                                                    archived,
                                                ->
                                                onSetRedditModmailArchived(
                                                    account,
                                                    conversationId,
                                                    archived,
                                                )
                                            },
                                            onSetRedditModmailUnread = {
                                                    account,
                                                    conversationId,
                                                    unread,
                                                ->
                                                onSetRedditModmailUnread(
                                                    account,
                                                    conversationId,
                                                    unread,
                                                )
                                            },
                                            onVerifyRedditModmailReadState = {
                                                    account,
                                                    conversationId,
                                                ->
                                                onVerifyRedditModmailReadState(
                                                    account,
                                                    conversationId,
                                                )
                                            },
                                            onApplyRedditModmailTriage = {
                                                    account,
                                                    conversationId,
                                                    action,
                                                ->
                                                onApplyRedditModmailTriage(
                                                    account,
                                                    conversationId,
                                                    action,
                                                )
                                            },
                                            onCloseRedditModmailConversation = {
                                                onCloseRedditModmailConversation()
                                            },
                                        )
                                }

                                redditModmailState
                                    .selectedConversationId != null &&
                                    redditModmailState.threadLoading &&
                                    redditModmailState.matches(state.activeAccountId) -> {
                                    Box(
                                        modifier =
                                            detailModifier.fillMaxSize(),
                                        contentAlignment =
                                            Alignment.Center,
                                    ) {
                                        Text(
                                            text =
                                                stringResource(R.string.all_loading_conversation_2),
                                            style =
                                                MaterialTheme.typography
                                                    .titleMedium,
                                            color =
                                                MaterialTheme.colorScheme
                                                    .onSurfaceVariant,
                                        )
                                    }
                                }

                                else -> {
                                    Box(
                                        modifier =
                                            detailModifier.fillMaxSize(),
                                        contentAlignment =
                                            Alignment.Center,
                                    ) {
                                        Text(
                                            text =
                                                stringResource(R.string.all_select_a_modmail_conversation),
                                            style =
                                                MaterialTheme.typography
                                                    .titleMedium,
                                            color =
                                                MaterialTheme.colorScheme
                                                    .onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        },
                    )
                } else {
                    mainInboxContent(
                        Modifier.readingColumn(),
                        mainContentPadding(
                            scaffoldPadding = padding,
                            layoutDirection = layoutDirection,
                            horizontal = ScreenMargin,
                            topExtra = 8.dp,
                            bottomExtra =
                                stableMainContentBottomPadding,
                        ),
                    )
                }
            }
            MainDestination.YOU -> {
                // NEXT01A4A_YOU_CONTENT_WORKSPACE_MAIN_V1
                val selectedYouContentTab =
                    state.userProfileTab(
                        state.activeAccountUsername,
                    )
                val youContentWorkspace =
                    useExpandedYouContentWorkspaceListDetail(
                        expandedWindow =
                            expandedWindowLayout,
                        supportedOrigin = true,
                        selectedTab =
                            selectedYouContentTab,
                        tabletLayoutMode =
                            state.tabletLayoutMode,
                    )

                val youBlockedWorkspace =
                    useExpandedYouBlockedWorkspaceListDetail(
                        expandedWindow =
                            expandedWindowLayout,
                        supportedOrigin = true,
                        selectedTab =
                            selectedYouContentTab,
                        tabletLayoutMode =
                            state.tabletLayoutMode,
                    )

                val youDraftsWorkspace =
                    useExpandedYouDraftsWorkspaceListDetail(
                        expandedWindow =
                            expandedWindowLayout,
                        supportedOrigin = true,
                        selectedTab =
                            selectedYouContentTab,
                        tabletLayoutMode =
                            state.tabletLayoutMode,
                    )


                if (youContentWorkspace) {
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.layout_you), // YOUAUDIT01_THE_YOU_HEADER_IS_TRANSLATED_V1
                        listSubtitle =
                            youContentWorkspaceLabel(
                                selectedYouContentTab,
                            ).asString(),
                        listContent = { listModifier ->
                            mainYouProfileContent(
                                state.activeAccountUsername,
                                listModifier,
                                PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                null,
                                null,
                                null,
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text =
                                        youContentWorkspacePlaceholder(
                                            selectedYouContentTab,
                                        ).asString(),
                                    style =
                                        MaterialTheme.typography
                                            .titleMedium,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                        },
                    )
                } else if (youBlockedWorkspace) {
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.layout_you), // YOUAUDIT01_THE_YOU_HEADER_IS_TRANSLATED_V1
                        listSubtitle = stringResource(R.string.all_blocked),
                        listContent = { listModifier ->
                            mainYouProfileContent(
                                state.activeAccountUsername,
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                                null,
                                null,
                                { selectedUsername ->
                                    state.openUser(
                                        selectedUsername,
                                        fromBlockedList = true,
                                    )
                                },
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text =
                                        YOU_BLOCKED_WORKSPACE_PLACEHOLDER.asString(),
                                    style =
                                        MaterialTheme.typography
                                            .titleMedium,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                        },
                    )

                } else if (youDraftsWorkspace) {
                    // NEXT01A4C_DRAFTS_SPLIT_FROM_ENTRY_V1
                    ExpandedListDetailSurface(
                        // M3224_ONE_TITLE_PER_PANE_V1 (#224): the top bar already names the destination.
                        showListHeader = false,
scaffoldPadding = padding,
                        listTitle = stringResource(R.string.layout_you), // YOUAUDIT01_THE_YOU_HEADER_IS_TRANSLATED_V1
                        listSubtitle = stringResource(R.string.all_drafts),
                        listContent = { listModifier ->
                            mainYouProfileContent(
                                state.activeAccountUsername,
                                listModifier,
                                PaddingValues(
                                    horizontal = 8.dp,
                                    vertical = 8.dp,
                                ),
                                null,
                                null,
                                null,
                            )
                        },
                        detailContent = { detailModifier ->
                            Box(
                                modifier =
                                    detailModifier.fillMaxSize(),
                                contentAlignment =
                                    Alignment.Center,
                            ) {
                                Text(
                                    text =
                                        YOU_DRAFTS_WORKSPACE_PLACEHOLDER.asString(),
                                    style =
                                        MaterialTheme.typography
                                            .titleMedium,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                        },
                    )

                } else {
                    mainYouProfileContent(
                        state.activeAccountUsername,
                        Modifier.readingColumn(),
                        mainContentPadding(
                            scaffoldPadding = padding,
                            layoutDirection = layoutDirection,
                            horizontal = ScreenMargin,
                            topExtra = 4.dp,
                            bottomExtra =
                                stableMainContentBottomPadding,
                        ),
                        null,
                        null,
                        null,
                    )
                }
                // NEXT01A4A_YOU_CONTENT_WORKSPACE_MAIN_END_V1
            }
        }
    }
    }
}
}
}
