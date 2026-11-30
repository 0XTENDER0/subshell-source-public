package io.github.brealorg.subshell.ui.app

import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.data.account.CustomFeedSummary
import io.github.brealorg.subshell.ui.MainDestination
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.availableFeedSorts
import androidx.compose.ui.platform.LocalContext
import io.github.brealorg.subshell.offline.OFFLINE_SAVE_POST_COUNT
import io.github.brealorg.subshell.offline.OfflineSaveScheduler
import io.github.brealorg.subshell.ui.error.LocalViewportErrorHostState
import io.github.brealorg.subshell.ui.noticeInfo
import io.github.brealorg.subshell.ui.toRedditFeedSort
import io.github.brealorg.subshell.ui.toRedditMainFeedOrNull
import io.github.brealorg.subshell.ui.components.MainScreenHeader
import io.github.brealorg.subshell.ui.components.chromeHorizontalSides
import io.github.brealorg.subshell.ui.screens.InboxContextualSelection
import io.github.brealorg.subshell.ui.symbols.Symbols

/**
 * The Scaffold's top bar: the inbox contextual-selection bar while activity
 * is selected, otherwise the main screen header with the feed sort, time
 * period, hide-read and search actions, plus the status-bar scrim above it.
 * Hidden inside a route and while a modmail thread is open.
 *
 * Moved out of SubshellApp verbatim. The hidden fraction arrives as the
 * animated State, so it is still read in the graphics layer only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTopBar(
    state: SubshellState,
    inContext: Boolean,
    modmailThreadOpen: Boolean,
    topBarHiddenFractionState: State<Float>,
    activeInboxContextualSelection: InboxContextualSelection?,
    activeCustomFeed: CustomFeedSummary?,
    subsCommunityActions: Boolean,
    pendingAuthenticatedLandingAccountIdState: MutableState<String?>,
) {
    val topBarHiddenFraction by topBarHiddenFractionState
    val context = LocalContext.current
    val userNotices = LocalViewportErrorHostState.current
    var pendingAuthenticatedLandingAccountId by pendingAuthenticatedLandingAccountIdState
    if (!inContext && !modmailThreadOpen) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = -size.height * topBarHiddenFraction
                    }
                    .windowInsetsPadding(
                        // M3223_CUTOUT_IS_SAFE_V1: clear of a landscape display cutout too.
                        WindowInsets.safeDrawing.only(chromeHorizontalSides() + WindowInsetsSides.Top),
                    ),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                val selection = activeInboxContextualSelection
                if (selection != null) {
                    TopAppBar(
                        title = {
                            Text(stringResource(R.string.selection_count, selection.selectedCount))
                        },
                        navigationIcon = {
                            IconButton(onClick = selection.onClose) {
                                Icon(
                                    Symbols.Close,
                                    contentDescription = stringResource(R.string.selection_exit),
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                enabled = selection.canMarkRead,
                                onClick = selection.onMarkRead,
                            ) {
                                Icon(
                                    Symbols.DoneAll,
                                    contentDescription = stringResource(R.string.selection_mark_read),
                                )
                            }
                            IconButton(onClick = selection.onDismiss) {
                                Icon(
                                    Symbols.VisibilityOff,
                                    contentDescription = stringResource(R.string.selection_dismiss),
                                )
                            }
                            IconButton(onClick = selection.onSelectAll) {
                                Icon(
                                    Symbols.SelectAll,
                                    contentDescription = if (
                                        selection.allVisibleSelected
                                    ) {
                                        stringResource(R.string.all_deselect_all_activity)
                                    } else {
                                        stringResource(R.string.all_select_all_activity)
                                    },
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                        ),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    )
                } else {
                    MainScreenHeader(
                        title = state.selectedSubreddit?.let(state::subredditLabel)
                            // NAVAUDIT01_A_CUSTOM_FEED_NAMES_ONLY_HOME_V1 (code review 2026-11-29): the
                            // feed stays chosen for Home when another tab is open.
                            ?: activeCustomFeed?.takeIf { state.destination == MainDestination.HOME }
                                ?.let { feed -> stringResource(R.string.top_bar_custom_feed, feed.displayName) }
                            ?: if (state.destination == MainDestination.HOME) stringResource(state.feedSource.labelRes) else stringResource(state.destination.labelRes),
                        state = state,
                        feedSort = if (
                            state.destination == MainDestination.HOME &&
                            activeCustomFeed == null
                        ) state.feedSort else null,
                        feedSortOptions = availableFeedSorts(state.feedSource),
                        onFeedSortSelected = { sort ->
                            pendingAuthenticatedLandingAccountId = null
                            state.updateFeedSort(sort)
                        },
                        listingTimePeriod = state.listingTimePeriod,
                        onListingTimePeriodSelected = { timePeriod ->
                            pendingAuthenticatedLandingAccountId = null
                            state.updateListingTimePeriod(timePeriod)
                        },
                        hideReadPosts = if (
                            state.destination == MainDestination.HOME &&
                            activeCustomFeed == null
                        ) {
                            state.hideReadPosts
                        } else {
                            null
                        },
                        hasReadPosts = state.readPostIds.isNotEmpty(),
                        onHideReadPostsChanged = state::updateHideReadPosts,
                        onResetReadPosts = state::resetReadPostHistory,
                        // ISSUE265_SAVE_FOR_OFFLINE_V1
                        onSaveForOffline = state.feedSource.toRedditMainFeedOrNull()
                            ?.takeIf {
                                state.destination == MainDestination.HOME &&
                                    activeCustomFeed == null &&
                                    state.activeAccountIsAuthenticated
                            }
                            ?.let { mainFeed ->
                                {
                                    OfflineSaveScheduler.enqueue(
                                        context = context,
                                        accountStableId = state.activeAccountId,
                                        mainFeed = mainFeed,
                                        sort = state.feedSort.toRedditFeedSort(),
                                        timePeriod = state.listingTimePeriod,
                                        includeNsfw = state.showNsfwPosts,
                                    )
                                    userNotices.noticeInfo(
                                        UiText.Resource(R.string.offline_saving_title),
                                        UiText.Resource(R.string.offline_saving, OFFLINE_SAVE_POST_COUNT),
                                    )
                                }
                            },
                        onSearchClick = if (subsCommunityActions) {
                            { state.openCommunityExplore(focusSearch = true) }
                        } else {
                            { state.openSearch() }
                        },
                        searchContentDescription = if (subsCommunityActions) {
                            stringResource(R.string.all_search_communities)
                        } else {
                            stringResource(R.string.all_search)
                        },
                        // ISSUE234_LAYOUT_CHOICE_BESIDE_THE_FEED_V1: Home and its custom feeds.
                        postLayoutButton = state.destination == MainDestination.HOME &&
                            state.selectedSubreddit == null,
                        searchBarMode = state.searchBarHeader,
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars),
                // M3223_STATUS_STRIP_MATCHES_THE_BAR_V1 (#223, foundations-06): the
                // strip behind the status bar is the bar's own colour, not surface.
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {}
        }
    }
}
