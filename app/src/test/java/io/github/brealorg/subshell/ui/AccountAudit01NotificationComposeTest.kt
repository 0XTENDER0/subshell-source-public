package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditInboxUiFailureKind
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.inbox.InboxNotificationTarget
import io.github.brealorg.subshell.inbox.ModmailNotificationTarget
import io.github.brealorg.subshell.ui.app.AppEffectsBridge
import io.github.brealorg.subshell.ui.app.FeedEntryPoints
import io.github.brealorg.subshell.ui.app.InboxEntryPoints
import io.github.brealorg.subshell.ui.app.ModmailEntryPoints
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ACCOUNTAUDIT01_A_NOTIFICATION_SWITCHES_ONCE_V1 (code review of account switching, 2026-11-23):
 * a notification for bob switched to bob; when bob's inbox did not load, every later switch away
 * from bob switched straight back to him.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AccountAudit01NotificationComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun account(name: String) = AccountSessionSummary(
        stableId = "reddit:$name",
        username = name,
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val alice = account("alice")
    private val bob = account("bob")

    /** bob's inbox fails and never loads. */
    private val bobsInboxFailed = RedditInboxUiState(
        accountStableId = "reddit:bob",
        failureKind = RedditInboxUiFailureKind.TRANSPORT,
        failureRetryable = true,
    )

    private fun host(inbox: InboxEntryPoints = InboxEntryPoints(), modmail: ModmailEntryPoints = ModmailEntryPoints()): SubshellState {
        val state = SubshellState(
            initialAccountSessions = listOf(alice, bob),
            initialActiveAccountId = alice.stableId,
        )
        ensureWorkManagerInitialized(ApplicationProvider.getApplicationContext<Application>())
        composeRule.setContent {
            AppEffectsBridge(
                state = state,
                redditInbox = inbox,
                redditModmail = modmail,
                redditFeed = FeedEntryPoints(),
                inContext = false,
                drawerState = DrawerState(DrawerValue.Closed),
                youInteractionSource = MutableInteractionSource(),
                hapticFeedback = NoHapticFeedback,
                accountSwitcherVisibleState = mutableStateOf(false),
                suppressYouClickState = mutableStateOf(false),
            )
        }
        composeRule.waitForIdle()
        return state
    }

    @Test
    fun anInboxNotificationForAnotherAccountSwitchesOnlyOnce() {
        val state = host(
            inbox = InboxEntryPoints(
                redditInboxState = bobsInboxFailed,
                onLoadRedditInbox = { _, _ -> },
                inboxNotificationTarget = InboxNotificationTarget(
                    accountStableId = bob.stableId,
                    inboxItemId = "t4_new",
                    eventKey = "event-bob",
                ),
                onInboxNotificationConsumed = {},
            ),
        )
        assertEquals("the notification switched to bob", bob.stableId, state.activeAccountId)

        state.switchAccount(alice.stableId)
        composeRule.waitForIdle()

        assertEquals("the reader leaves bob and stays on alice", alice.stableId, state.activeAccountId)
    }

    @Test
    fun aModmailNotificationForAnotherAccountSwitchesOnlyOnce() {
        val state = host(
            modmail = ModmailEntryPoints(
                modmailNotificationTarget = ModmailNotificationTarget(
                    accountStableId = bob.stableId,
                    conversationId = "c1",
                    eventKey = "event-bob-mod",
                ),
                onModmailNotificationConsumed = {},
            ),
        )
        assertEquals(bob.stableId, state.activeAccountId)

        state.switchAccount(alice.stableId)
        composeRule.waitForIdle()

        assertEquals(alice.stableId, state.activeAccountId)
    }

    private object NoHapticFeedback : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
    }
}
