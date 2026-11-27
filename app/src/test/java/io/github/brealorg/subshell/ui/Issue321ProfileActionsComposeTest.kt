package io.github.brealorg.subshell.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.brealorg.subshell.ui.screens.ProfileActionsButton
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE321_ONE_BUTTON_OPENS_THE_PROFILE_ACTIONS_V1 (#321, owner): one
 * "Follow ▾" button opens Follow, Message, Block and Share; signed out only
 * Follow and Share.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue321ProfileActionsComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(authenticated: Boolean, following: Boolean = false, blocked: Boolean = false, followEnabled: Boolean = true) {
        composeRule.setContent {
            SubshellTheme {
                ProfileActionsButton(
                    username = "brealorg",
                    authenticated = authenticated,
                    following = following,
                    followEnabled = followEnabled,
                    followInProgress = false,
                    blocked = blocked,
                    blockEnabled = true,
                    blockInProgress = false,
                    onFollow = { calls += "follow" },
                    onMessage = { calls += "message" },
                    onBlock = { calls += "block" },
                    onUnblock = { calls += "unblock" },
                    onShare = { calls += "share" },
                )
            }
        }
    }

    @Test
    fun theButtonOpensFollowMessageBlockAndShare() {
        show(authenticated = true)
        composeRule.onNodeWithText("Follow").performClick()
        composeRule.waitForIdle()
        listOf("Message", "Block", "Share").forEach { composeRule.onNodeWithText(it).assertExists() }

        composeRule.onNodeWithText("Message").performClick()
        composeRule.onNodeWithText("Follow").performClick()
        // The menu's own Follow row (the button is the first node with the text).
        composeRule.onAllNodes(androidx.compose.ui.test.hasText("Follow"))[1].performClick()
        composeRule.onNodeWithText("Follow").performClick()
        composeRule.onNodeWithText("Block").performClick()
        composeRule.onNodeWithText("Follow").performClick()
        composeRule.onNodeWithText("Share").performClick()
        assertEquals(listOf("message", "follow", "block", "share"), calls)
    }

    @Test
    fun aFollowedAndBlockedUserOffersUnfollowAndUnblock() {
        show(authenticated = true, following = true, blocked = true)
        composeRule.onNodeWithText("Following").performClick()
        composeRule.onNodeWithText("Unfollow").performClick()
        composeRule.onNodeWithText("Following").performClick()
        composeRule.onNodeWithText("Unblock").performClick()
        assertEquals(listOf("follow", "unblock"), calls)
    }

    @Test
    fun signedOutOffersOnlyFollowAndShare() {
        show(authenticated = false)
        composeRule.onNodeWithText("Follow").performClick()
        composeRule.onNodeWithText("Share").assertExists()
        composeRule.onNodeWithText("Message").assertDoesNotExist()
        composeRule.onNodeWithText("Block").assertDoesNotExist()
    }

    @Test
    fun followWaitsWhileTheListIsUnread() {
        show(authenticated = true, followEnabled = false)
        composeRule.onNodeWithText("Follow").performClick()
        composeRule.onAllNodes(androidx.compose.ui.test.hasText("Follow"))[1].assertIsNotEnabled()
        composeRule.onNodeWithText("Share").assertExists()
    }
}
