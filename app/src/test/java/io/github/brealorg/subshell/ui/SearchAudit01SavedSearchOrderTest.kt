package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.RedditListingTimePeriod
import io.github.brealorg.subshell.data.RedditSearchOrder
import io.github.brealorg.subshell.data.RedditSearchSort
import io.github.brealorg.subshell.data.search.decodeSavedSearches
import io.github.brealorg.subshell.data.search.encodeSavedSearches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEARCHAUDIT01_A_SAVED_SEARCH_KEEPS_ITS_ORDER_V1 (code review of search, 2026-11-26; owner's OK
 * for the optional fields): a saved search runs in the order it was saved with.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAudit01SavedSearchOrderTest {
    private val topWeek = RedditSearchOrder(RedditSearchSort.TOP, RedditListingTimePeriod.WEEK)

    @Test
    fun aSavedSearchRunsInItsOwnOrder() {
        val state = SubshellState(repository = FakeSubshellRepository())
        state.updateSearchOrder(RedditSearchOrder(RedditSearchSort.NEW))

        state.applySavedSearch(SavedSearch("motogp", SearchScope.POSTS, SearchArea.ALL_SUBSHELL, order = topWeek))

        assertEquals(topWeek, state.searchOrder)
    }

    @Test
    fun aSearchSavedBeforeTheOrderWasKeptRunsInTheDefaultOrder() {
        val state = SubshellState(repository = FakeSubshellRepository())
        state.updateSearchOrder(topWeek)

        state.applySavedSearch(SavedSearch("motogp", SearchScope.POSTS, SearchArea.ALL_SUBSHELL))

        assertEquals(RedditSearchOrder.DEFAULT, state.searchOrder)
    }

    @Test
    fun theOrderIsStoredAndAnOlderEntryReadsWithoutOne() {
        val saved = SavedSearch("motogp", SearchScope.POSTS, SearchArea.ALL_SUBSHELL, order = topWeek)

        assertEquals(listOf(saved), decodeSavedSearches(encodeSavedSearches(listOf(saved))))
        val older = """[{"query":"motogp","scope":"POSTS","area":"ALL_SUBSHELL"}]"""
        assertNull(decodeSavedSearches(older).single().order)
    }

    @Test
    fun twoOrdersAreTwoSearchesAndTheDefaultKeepsTheOldKey() {
        val plain = SavedSearch("motogp", SearchScope.POSTS, SearchArea.ALL_SUBSHELL)
        val relevance = plain.copy(order = RedditSearchOrder.DEFAULT)

        assertEquals(plain.identityKey(), relevance.identityKey())
        assertEquals("motogp\u0000POSTS\u0000ALL_SUBSHELL\u0000", plain.identityKey())
        assertFalse(plain.identityKey() == plain.copy(order = topWeek).identityKey())
    }
}
