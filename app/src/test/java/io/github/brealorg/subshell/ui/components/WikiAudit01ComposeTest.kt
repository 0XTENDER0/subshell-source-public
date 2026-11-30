package io.github.brealorg.subshell.ui.components

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiFailureKind
import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiState
import io.github.brealorg.subshell.model.CommunityWikiPage
import io.github.brealorg.subshell.ui.resolveRedditTarget
import io.github.brealorg.subshell.ui.RedditTarget
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WIKIAUDIT01 (code review of the community wiki, 2026-11-27): what the wiki shows after a failed
 * authorization and while a page is read again, and links to Reddit's own wiki addresses.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class WikiAudit01ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(state: RedditCommunityWikiUiState, selectedPagePath: String?) {
        composeRule.setContent {
            SubshellTheme {
                LazyColumn {
                    communityWikiItems(
                        state = state,
                        communityName = "kotlin",
                        matches = true,
                        selectedPagePath = selectedPagePath,
                        showConfigurationPages = false,
                        onSelectedPagePathChange = {},
                        onShowConfigurationPagesChange = {},
                        onAuthorize = {},
                        onRetryIndex = {},
                        onRetryPage = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun shown(text: String) =
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    // WIKIAUDIT01_AN_AUTHORIZATION_FAILURE_IS_SHOWN_V1: a community whose name is too long to
    // authorize; the card offered "Enable Wiki access" again, for good.
    @Test
    fun aFailedAuthorizationSaysWhyAndOffersReddit() {
        show(
            RedditCommunityWikiUiState(
                accountStableId = "reddit:me",
                communityName = "kotlin",
                authorizationRequired = true,
                failureKind = RedditCommunityWikiUiFailureKind.UNAVAILABLE,
            ),
            selectedPagePath = null,
        )

        assertTrue(shown("Wiki unavailable"))
        assertTrue(shown("Open on reddit.com"))
        assertTrue(!shown("Enable Wiki access"))
    }

    // WIKIAUDIT01_A_WIKI_PAGE_IS_READ_AGAIN_AFTER_TEN_MINUTES_V1: the page stays while it is read again.
    @Test
    fun aPageReadAgainStaysOnScreen() {
        show(
            RedditCommunityWikiUiState(
                accountStableId = "reddit:me",
                communityName = "kotlin",
                page = CommunityWikiPage("kotlin", "faq", "The answer is here"),
                loading = true,
                loadingRequestKey = "page:faq",
            ),
            selectedPagePath = "faq",
        )

        assertTrue(shown("The answer is here"))
    }

    // WIKIAUDIT01_REDDITS_OWN_WIKI_ADDRESSES_ARE_NOT_PAGES_V1
    @Test
    fun redditsOwnWikiAddressesOpenTheListOrThePage() {
        assertEquals(RedditTarget.Community("kotlin", wikiPage = ""), resolveRedditTarget("https://www.reddit.com/r/kotlin/wiki/pages"))
        assertEquals(RedditTarget.Community("kotlin", wikiPage = "rules"), resolveRedditTarget("https://www.reddit.com/r/kotlin/wiki/revisions/rules"))
        assertEquals(RedditTarget.Community("kotlin", wikiPage = "faq/start"), resolveRedditTarget("https://www.reddit.com/r/kotlin/wiki/edit/faq/start"))
        // An ordinary page keeps its path.
        assertEquals(RedditTarget.Community("kotlin", wikiPage = "faq/start"), resolveRedditTarget("https://www.reddit.com/r/kotlin/wiki/faq/start"))
    }
}
