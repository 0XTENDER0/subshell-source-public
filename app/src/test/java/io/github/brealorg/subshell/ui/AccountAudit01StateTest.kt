package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ACCOUNTAUDIT01 (code review of account switching, 2026-11-23): the switch in SubshellState. */
class AccountAudit01StateTest {
    private fun account(name: String) = AccountSessionSummary(
        stableId = "reddit:$name",
        username = name,
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val alice = account("alice")
    private val bob = account("bob")

    private fun state() = SubshellState(
        initialAccountSessions = listOf(alice, bob),
        initialActiveAccountId = alice.stableId,
    )

    // ACCOUNTAUDIT01_EVERY_ACCOUNT_CHANGE_LEAVES_THE_OLD_ACCOUNTS_SCREENS_V1
    @Test
    fun anAccountChangeFromTheDirectoryLeavesTheOldAccountsScreens() {
        val state = state()
        state.openInboxNotificationRoot()
        assertEquals(MainDestination.INBOX, state.destination)

        // Signing bob in (or logging alice out) in Settings changes the directory's active account.
        state.synchronizeAccountSessions(AccountSessionDirectorySnapshot(listOf(alice, bob), bob.stableId))

        assertEquals(bob.stableId, state.activeAccountId)
        assertEquals("as a switch from the switcher does", MainDestination.HOME, state.destination)
    }

    // ACCOUNTAUDIT01_PICKING_THE_ACTIVE_ACCOUNT_CHANGES_NOTHING_V1
    @Test
    fun pickingTheAccountThatIsAlreadyActiveKeepsTheOpenPost() {
        val state = state()
        val post = SampleData.posts.first()
        state.openFromMainFeed(post)
        assertEquals(post.id, state.selectedPost?.id)
        val routeBefore = state.currentNavigationRoute

        state.switchAccount(alice.stableId)

        assertEquals(routeBefore, state.currentNavigationRoute)
        assertTrue(state.selectedPost?.id == post.id)
    }
}
