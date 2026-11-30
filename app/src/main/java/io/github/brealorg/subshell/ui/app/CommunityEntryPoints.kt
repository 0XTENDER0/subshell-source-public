package io.github.brealorg.subshell.ui.app

import io.github.brealorg.subshell.data.account.RedditCommunityPinnedPostsUiState
import io.github.brealorg.subshell.data.RedditFeedSort
import io.github.brealorg.subshell.data.RedditListingTimePeriod
import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.RedditCommunityDiscoveryUiState
import io.github.brealorg.subshell.data.account.RedditFavoriteUiState
import io.github.brealorg.subshell.data.account.RedditCommunityInfoUiState
import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiState
import io.github.brealorg.subshell.data.account.RedditPeopleSearchUiState
import io.github.brealorg.subshell.model.CommunityDiscoverySort

/**
 * The community runtime as SubshellApp receives it from MainActivity: the
 * community feed refresh/append, the wiki, community info, membership and
 * discovery UI states with their entry points and authorizations. Property
 * names and defaults are the former SubshellApp parameters, unchanged.
 */
data class CommunityEntryPoints(
    val onRefreshRedditCommunityFeed: (
        String,
        String,
        RedditFeedSort,
        RedditListingTimePeriod,
    ) -> Unit = { _, _, _, _ -> },
    val onAppendRedditCommunityFeed: (
        String,
        String,
        RedditFeedSort,
        RedditListingTimePeriod,
    ) -> Unit = { _, _, _, _ -> },
    val redditCommunityWikiState: RedditCommunityWikiUiState =
        RedditCommunityWikiUiState(),
    val onLoadRedditCommunityWikiIndex: (String, String, Boolean) -> Unit =
        { _, _, _ -> },
    val onLoadRedditCommunityWikiPage: (String, String, String, Boolean) -> Unit =
        { _, _, _, _ -> },
    val onAuthorizeRedditCommunityWiki: (String, String) -> Unit = { _, _ -> },
    val redditCommunityInfoState: RedditCommunityInfoUiState =
        RedditCommunityInfoUiState(),
    val onLoadRedditCommunityInfo: (String, String, Boolean) -> Unit =
        { _, _, _ -> },
    // ISSUE230_PINNED_POSTS_FIRST_V1
    val redditPinnedPostsState: RedditCommunityPinnedPostsUiState = RedditCommunityPinnedPostsUiState(),
    val onLoadRedditPinnedPosts: (String, String, Boolean) -> Unit = { _, _, _ -> },
    val communityMembershipState: CommunityMembershipUiState =
        CommunityMembershipUiState(),
    val onChangeCommunityMembership: (
        String,
        String,
        CommunityMembershipAction,
    ) -> Unit = { _, _, _ -> },
    val onAuthorizeCommunityMembership: () -> Unit = {},
    val redditCommunityDiscoveryState: RedditCommunityDiscoveryUiState =
        RedditCommunityDiscoveryUiState(),
    val onLoadRedditCommunityDiscovery: (
        String,
        String?,
        CommunityDiscoverySort?,
        Boolean?,
        Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    // ISSUE229_MENTION_SEARCH_HAS_ITS_OWN_SLOT_V1: a composer's u/ suggestions
    // from Reddit (account, query), apart from the Search workspace's people.
    val redditMentionSearchState: RedditPeopleSearchUiState = RedditPeopleSearchUiState(),
    val onSearchMentions: (String, String) -> Unit = { _, _ -> },
    // SEARCHAUDIT01_ONLY_A_SUBMITTED_SEARCH_LOOKS_UP_THE_EXACT_NAME_V1: people suggested while typing
    // in Search (account, query); null asks through onLoadRedditCommunityDiscovery as before.
    val onSuggestPeople: ((String, String) -> Unit)? = null,
    // REDDITFAV02_FAVORITE_WRITE_V1
    val redditFavoriteState: RedditFavoriteUiState = RedditFavoriteUiState(),
    val onUpdateRedditFavorite: (String, String, Boolean) -> Unit = { _, _, _ -> },
    val onDismissRedditFavoriteFailure: () -> Unit = {},
    val onAuthorizeRedditFavorite: () -> Unit = {},
    // REDDITFAV04_CUSTOM_FEED_FAVORITES_V1
    val onUpdateRedditCustomFeedFavorite: (String, String, Boolean) -> Unit = { _, _, _ -> },
    // ISSUE211_QUARANTINE_OPT_IN_V1: "View anyway" on a quarantined community.
    val onViewQuarantinedCommunity:
        (suspend (String, String) -> io.github.brealorg.subshell.data.account.QuarantineOptInResult)? = null,
    // ISSUE211/ISSUE319: a random community of a kind for an account, and the
    // pool filled ahead of a tap.
    val randomCommunity: RandomCommunityPicker? = null,
    val prefillRandomCommunity: RandomCommunityPrefill? = null,
)
