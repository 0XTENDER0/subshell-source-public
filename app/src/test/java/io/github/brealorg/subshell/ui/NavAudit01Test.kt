package io.github.brealorg.subshell.ui

import androidx.activity.BackEventCompat
import io.github.brealorg.subshell.ui.app.predictiveBackShiftDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NAVAUDIT01 (code review of navigation and the app chrome, 2026-11-29). */
class NavAudit01Test {
    @Test
    fun aBackWithoutAnEdgeDoesNotSlide() {
        assertEquals(1f, predictiveBackShiftDirection(BackEventCompat.EDGE_LEFT))
        assertEquals(-1f, predictiveBackShiftDirection(BackEventCompat.EDGE_RIGHT))
        assertEquals(0f, predictiveBackShiftDirection(BackEventCompat.EDGE_NONE))
    }

    @Test
    fun aRestoredStackUnderACommunityPostKeepsTheSavedFeed() {
        val stack = SubshellRouteStack.restored(
            destination = MainDestination.HOME,
            source = FeedSource.POPULAR,
            sort = FeedSort.NEW,
            selectedCommunity = null,
            communitySort = CommunitySort.TOP,
            postRoute = FeedPostRoute(
                postId = "t3_abc123",
                focusedCommentId = null,
                visitId = 1,
                origin = FeedPostOrigin.Community(MainDestination.HOME, "kotlin", CommunitySort.NEW),
            ),
            mediaPostId = null,
            mediaIndex = 0,
        )
        val root = stack.entries.first() as SubshellRoute.Main
        assertEquals(FeedSource.POPULAR, root.source)
        assertEquals(FeedSort.NEW, root.sort)
    }

    @Test
    fun backOnSearchThatOnlyRestoresTheQueryIsNotAPageLeaving() {
        val state = SubshellState()
        state.openSearch()
        // An empty search: Back leaves it, so the page-leaving animation fits.
        assertFalse(state.searchBackStaysOnSearch)
        state.updateSearchQuery("cats")
        state.submitSearch()
        // Results: Back clears to the search hub; an edited query: Back restores "cats".
        assertTrue(state.searchBackStaysOnSearch)
        state.updateSearchQuery("dogs")
        assertTrue(state.searchBackStaysOnSearch)
    }
}
