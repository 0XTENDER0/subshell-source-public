package io.github.brealorg.subshell.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.membershipFlowBusyFor
import io.github.brealorg.subshell.ui.app.CommunityMuteClockEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * COMMUNITYAUDIT01 (code review of joining, favourites and mutes, 2026-11-26): the mute clock on
 * return, the membership buttons after an account switch, and the per-row lookups.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommunityAudit01ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    // COMMUNITYAUDIT01_AN_EXPIRED_MUTE_ENDS_ON_RETURN_V1: a one-hour mute, the phone asleep for
    // three; the effect's delay runs on uptime and has not fired (the test clock does not advance).
    @Test
    fun anExpiredMuteEndsWhenTheAppComesBack() {
        var now = 1_000L
        val state = SubshellState(initialActiveAccountUsername = "root", currentTimeMillis = { now })
        assertTrue(state.muteCommunity("motogp", expiresAtEpochMillis = 2_000L))
        val owner = Owner().apply { registry.currentState = Lifecycle.State.RESUMED }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                CommunityMuteClockEffect(state)
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(setOf("motogp"), state.activeMutedCommunityNames())

        owner.registry.currentState = Lifecycle.State.CREATED
        now = 3L * 60L * 60L * 1_000L
        owner.registry.currentState = Lifecycle.State.RESUMED
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(emptySet<String>(), state.activeMutedCommunityNames())
    }

    // COMMUNITYAUDIT01_ANOTHER_ACCOUNTS_MEMBERSHIP_WRITE_LEAVES_THE_BUTTONS_V1: alice's authorization
    // is open in the browser when the reader switches to bob.
    @Test
    fun anotherAccountsMembershipFlowDoesNotHoldTheButtons() {
        val alices = CommunityMembershipUiState(
            phase = CommunityMembershipPhase.AWAITING_CALLBACK,
            accountStableId = "reddit:alice",
            communityName = "kotlin",
            action = CommunityMembershipAction.JOIN,
        )

        assertTrue(alices.membershipFlowBusyFor("reddit:alice"))
        assertFalse(alices.membershipFlowBusyFor("reddit:bob"))
        assertTrue(
            alices.copy(phase = CommunityMembershipPhase.AUTHORIZATION_REQUIRED).membershipFlowBusyFor("reddit:alice"),
        )
    }

    // COMMUNITYAUDIT01_ROW_LOOKUPS_READ_PREPARED_SETS_V1: the prepared sets follow every change.
    @Test
    fun favoriteAndMuteLookupsFollowEveryChange() {
        var now = 1_000L
        val state = SubshellState(initialActiveAccountUsername = "root", currentTimeMillis = { now })

        assertFalse(state.isCommunityFavorite("Kotlin"))
        state.toggleFavoriteCommunity("kotlin")
        assertTrue(state.isCommunityFavorite("r/KOTLIN"))
        state.toggleFavoriteCommunity("Kotlin")
        assertFalse(state.isCommunityFavorite("kotlin"))

        assertTrue(state.muteCommunity("MotoGP", expiresAtEpochMillis = 2_000L))
        assertEquals("motogp", state.communityMuteFor("r/motogp")?.communityName?.lowercase())
        now = 2_000L
        assertEquals(null, state.communityMuteFor("motogp"))
        assertTrue(state.muteCommunity("motogp", expiresAtEpochMillis = null))
        assertEquals(null, state.communityMuteFor("motogp")?.expiresAtEpochMillis)
        assertTrue(state.isCommunityMuted("MOTOGP"))
    }
}
