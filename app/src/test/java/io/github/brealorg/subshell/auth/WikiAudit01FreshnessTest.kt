package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiTarget
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.model.CommunityWikiPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * WIKIAUDIT01_A_WIKI_PAGE_IS_READ_AGAIN_AFTER_TEN_MINUTES_V1 (code review of the community wiki,
 * 2026-11-27): a page read earlier was shown for the rest of the process.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WikiAudit01FreshnessTest {
    private val account = "reddit:me"
    private var now = 0L
    private var reads = 0

    private val loader = object : AuthenticatedRedditCommunityWikiLoader {
        override suspend fun load(accountStableId: String, target: AuthenticatedRedditCommunityWikiTarget): AuthenticatedRedditCommunityWikiResult {
            reads += 1
            return AuthenticatedRedditCommunityWikiResult.PageLoaded(
                CommunityWikiPage(target.communityName, target.pagePath!!, "read $reads"),
            )
        }
    }

    @Test
    fun aPageIsReusedForTenMinutesAndThenReadAgain() = runTest(StandardTestDispatcher()) {
        val c = CommunityWikiCoordinator(
            wikiLoader = loader,
            wikiAuthorizer = null,
            wikiClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAuthenticatedAccountStableId = { account },
            scope = this,
            nowMillis = { now },
        )
        c.loadRedditCommunityWikiPage(account, "kotlin", "faq")
        advanceUntilIdle()

        now = 9L * 60_000L
        c.loadRedditCommunityWikiPage(account, "kotlin", "faq")
        advanceUntilIdle()
        assertEquals(1, reads)

        now = 11L * 60_000L
        c.loadRedditCommunityWikiPage(account, "kotlin", "faq")
        advanceUntilIdle()
        assertEquals(2, reads)
        assertEquals("read 2", c.redditCommunityWikiUiState.value.page?.markdown)
    }
}
