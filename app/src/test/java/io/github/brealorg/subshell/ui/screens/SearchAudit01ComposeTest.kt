package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditCommunityDiscoveryUiState
import io.github.brealorg.subshell.data.account.RedditPeopleSearchUiState
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.LocalVideoPlaybackCoordinator
import io.github.brealorg.subshell.model.RedditPeopleSearchItem
import io.github.brealorg.subshell.ui.SearchScope
import io.github.brealorg.subshell.ui.SubshellState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEARCHAUDIT01 (code review of search, 2026-11-26): the Search workspace with Reddit's answers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAudit01ComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val account = AccountSessionSummary(
        stableId = "reddit:test",
        username = "connected-user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val loads = mutableListOf<String>()
    private val postSearches = mutableListOf<String>()
    private val history = mutableMapOf<String, List<String>>()
    private val discovery = mutableStateOf(RedditCommunityDiscoveryUiState())

    private fun state() = SubshellState(
        repository = FakeSubshellRepository(),
        initialAccountSessions = listOf(account),
        initialActiveAccountId = account.stableId,
        initialInteractionSideConfigured = true,
        loadSearchHistory = { history[it].orEmpty() },
        persistSearchHistory = { id, list -> history[id] = list },
    ).apply {
        openSearch(refocus = false)
    }

    private fun show(state: SubshellState) {
        val coordinator = testVideoPlaybackCoordinator(ApplicationProvider.getApplicationContext<Application>())
        composeRule.setContent {
            CompositionLocalProvider(LocalVideoPlaybackCoordinator provides coordinator) {
                SearchScreen(
                    state = state,
                    redditCommunityDiscoveryState = discovery.value,
                    onLoadRedditCommunityDiscovery = { _, query, sort, over18, _ -> loads += "$query|$sort|$over18" },
                    onRefreshRedditSearch = { _, query, _, _ -> postSearches += query },
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun count(text: String) = composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private fun people(query: String, vararg names: String) = RedditPeopleSearchUiState(
        accountStableId = account.stableId,
        searchQuery = query,
        items = names.map { RedditPeopleSearchItem(username = it, title = it, description = "") },
        loaded = true,
        contentRevision = 1L,
    )

    // SEARCHAUDIT01_A_SUBMITTED_SEARCH_LOADS_AGAIN_AFTER_EDITING_V1: the reader submits "cats",
    // edits (a suggestion takes the coordinator's job), then goes Back to "cats".
    @Test
    fun backToTheSubmittedWordsAsksForTheSubmittedSearchAgain() {
        val state = state()
        show(state)
        composeRule.runOnIdle {
            state.updateSearchQuery("cats")
            state.submitSearch()
        }
        composeRule.waitForIdle()
        val submitted = "cats|RELEVANCE|null"
        assertEquals(1, loads.count { it == submitted })

        composeRule.runOnIdle { state.updateSearchQuery("catsx") }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state.handleSearchBack() }
        composeRule.waitForIdle()

        assertEquals(loads.toString(), 2, loads.count { it == submitted })
    }

    // SEARCHAUDIT01_A_PERSON_ROW_KEY_NEVER_MEETS_A_HEADING_V1: u/results-title is a valid name.
    @Test
    fun aPersonNamedLikeTheHeadingDoesNotBreakTheList() {
        val state = state().apply {
            updateSearchScope(SearchScope.USERS)
            updateSearchQuery("results")
            submitSearch()
        }
        discovery.value = RedditCommunityDiscoveryUiState(
            accountStableId = account.stableId,
            peopleSearch = people("results", "results-title", "results_fan"),
        )

        show(state)

        assertTrue(count("results_fan") >= 1)
    }

    // SEARCHAUDIT01_A_LINK_IS_OPENED_NOT_SEARCHED_V1: a link opened from Search is kept in recent
    // searches; tapping it later opens it again, it is not sent to Reddit's post search.
    @Test
    fun aLinkInRecentSearchesIsOpenedNotSearched() {
        val link = "https://www.reddit.com/r/subshell/comments/abc123/a_post/"
        history[account.stableId] = listOf(link)
        val state = state()
        show(state)

        composeRule.onAllNodes(hasClickAction() and hasText("reddit.com/r/subshell", substring = true))
            .onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), postSearches)
        assertNull(state.currentSavedSearch)
    }

    // SEARCHAUDIT01_A_DRAFT_PEOPLE_QUERY_IS_NORMALIZED_LIKE_THE_ANSWER_V1: the coordinator keeps
    // "john smith" for "john  smith".
    @Test
    fun peopleSuggestionsShowForAQueryWithTwoSpaces() {
        discovery.value = RedditCommunityDiscoveryUiState(
            accountStableId = account.stableId,
            peopleSearch = people("john smith", "john_smith_99"),
        )
        val state = state().apply {
            updateSearchScope(SearchScope.USERS)
            updateSearchQuery("john  smith")
        }

        show(state)

        assertTrue(count("john_smith_99") >= 1)
    }
}
