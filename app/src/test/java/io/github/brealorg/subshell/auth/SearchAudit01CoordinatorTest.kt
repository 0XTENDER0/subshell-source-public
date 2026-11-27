package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityDiscoveryFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityDiscoveryLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityDiscoveryResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityDiscoveryTarget
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditPeopleSearchResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditPeopleSearchTarget
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.model.CommunityDiscoveryItem
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import io.github.brealorg.subshell.model.RedditPeopleSearchItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEARCHAUDIT01 (code review of search, 2026-11-26): when the community and people searches ask
 * Reddit again and when they reuse what they hold.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAudit01CoordinatorTest {
    private val account = "reddit:me"

    private fun item(name: String, nsfw: Boolean = false) = CommunityDiscoveryItem(
        community = Community(id = "t5_$name", name = name, description = "", members = "1k", accent = 0xFF336699),
        nsfw = nsfw,
    )

    private class Loader(
        var refresh: AuthenticatedRedditCommunityDiscoveryResult,
    ) : AuthenticatedRedditCommunityDiscoveryLoader {
        val refreshed = mutableListOf<AuthenticatedRedditCommunityDiscoveryTarget>()
        val people = mutableListOf<AuthenticatedRedditPeopleSearchTarget>()

        override suspend fun cached(accountStableId: String, target: AuthenticatedRedditCommunityDiscoveryTarget) =
            AuthenticatedRedditCommunityDiscoveryResult.Loaded(emptyList(), fromCache = true)

        override suspend fun synchronize(
            accountStableId: String,
            target: AuthenticatedRedditCommunityDiscoveryTarget,
        ): AuthenticatedRedditCommunityDiscoveryResult {
            refreshed += target
            return refresh
        }

        override suspend fun searchPeople(
            accountStableId: String,
            target: AuthenticatedRedditPeopleSearchTarget,
        ): AuthenticatedRedditPeopleSearchResult {
            people += target
            return AuthenticatedRedditPeopleSearchResult.Loaded(
                listOf(RedditPeopleSearchItem(username = target.searchQuery, title = "", description = "")),
            )
        }
    }

    private fun CommunityDiscoveryCoordinator.searchCommunities(query: String) =
        loadRedditCommunityDiscovery(account, query, CommunityDiscoverySort.RELEVANCE, null, forceRefresh = false)

    // SEARCHAUDIT01_A_FAILED_REFRESH_IS_TRIED_AGAIN_V1: offline, the cached answer showed and the
    // refresh failed; the same search asked again (back online) goes to Reddit again.
    @Test
    fun aSearchWhoseRefreshFailedIsAskedAgain() = runTest(StandardTestDispatcher()) {
        val loader = Loader(
            AuthenticatedRedditCommunityDiscoveryResult.Failed(
                AuthenticatedRedditCommunityDiscoveryFailureKind.TRANSPORT,
                retryable = true,
            ),
        )
        val coordinator = CommunityDiscoveryCoordinator(loader, this)

        coordinator.searchCommunities("norge")
        advanceUntilIdle()
        loader.refresh = AuthenticatedRedditCommunityDiscoveryResult.Loaded(listOf(item("norge")), fromCache = false)
        coordinator.searchCommunities("norge")
        advanceUntilIdle()

        assertEquals(2, loader.refreshed.size)
        val state = coordinator.redditCommunityDiscoveryUiState.value
        assertEquals(listOf("norge"), state.items.map { it.community.name })
        assertEquals(null, state.failureKind)
    }

    // The other side: a search that settled is not sent again.
    @Test
    fun aSettledSearchIsNotSentAgain() = runTest(StandardTestDispatcher()) {
        val loader = Loader(AuthenticatedRedditCommunityDiscoveryResult.Loaded(listOf(item("norge")), fromCache = false))
        val coordinator = CommunityDiscoveryCoordinator(loader, this)

        coordinator.searchCommunities("norge")
        advanceUntilIdle()
        coordinator.searchCommunities("norge")
        advanceUntilIdle()

        assertEquals(1, loader.refreshed.size)
    }

    // SEARCHAUDIT01_A_LOADED_SEARCH_IS_REUSED_ONLY_WITH_THE_SAME_NSFW_CHOICE_V1
    @Test
    fun turningNsfwOnAsksTheSameSearchAgainWithNsfwCommunities() = runTest(StandardTestDispatcher()) {
        var nsfw = false
        val loader = Loader(AuthenticatedRedditCommunityDiscoveryResult.Loaded(listOf(item("art")), fromCache = false))
        val coordinator = CommunityDiscoveryCoordinator(loader, this, showNsfwPosts = { nsfw })

        coordinator.searchCommunities("art")
        advanceUntilIdle()
        nsfw = true
        coordinator.searchCommunities("art")
        advanceUntilIdle()

        assertEquals(listOf(false, true), loader.refreshed.map { it.listingIncludeOver18 == true })
    }

    // SEARCHAUDIT01_ONLY_A_SUBMITTED_SEARCH_LOOKS_UP_THE_EXACT_NAME_V1: a suggestion while typing
    // skips the exact-name lookup; the submitted search of the same words does it and is not
    // answered by the suggestion.
    @Test
    fun aSuggestionSkipsTheExactNameAndTheSubmittedSearchDoesIt() = runTest(StandardTestDispatcher()) {
        val loader = Loader(AuthenticatedRedditCommunityDiscoveryResult.NotCached)
        val coordinator = CommunityDiscoveryCoordinator(loader, this)

        coordinator.loadRedditPeopleSuggestions(account, "subshell_dev")
        advanceUntilIdle()
        coordinator.loadRedditCommunityDiscovery(account, "subshell_dev", null, null, forceRefresh = false)
        advanceUntilIdle()
        coordinator.loadRedditCommunityDiscovery(account, "subshell_dev", null, null, forceRefresh = false)
        advanceUntilIdle()

        assertEquals(listOf(false, true), loader.people.map { it.lookUpExactName })
    }
}
