package io.github.brealorg.subshell.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.brealorg.subshell.ui.SubshellState
import kotlinx.coroutines.delay

/**
 * Moves the community mute clock on when the next timed mute ends, so Home stops hiding its posts.
 *
 * COMMUNITYAUDIT01_AN_EXPIRED_MUTE_ENDS_ON_RETURN_V1 (code review 2026-11-26): the delay runs on
 * uptime, which stands still while the phone sleeps; a one-hour mute and a phone asleep for three
 * kept Home hiding the community after it had ended (the community screen and the post menu read
 * the wall clock and already showed it unmuted). The clock is also read again on every return.
 * One effect for the app bridge and Home (they kept two copies).
 */
@Composable
internal fun CommunityMuteClockEffect(state: SubshellState) {
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        state.refreshCommunityMuteClock()
    }
    val nextCommunityMuteExpiry = state.nextCommunityMuteExpiryEpochMillis
    LaunchedEffect(state.activeAccountId, nextCommunityMuteExpiry) {
        val delayMillis = state.millisUntilNextCommunityMuteExpiry()
            ?: return@LaunchedEffect
        delay(delayMillis + 50L)
        state.refreshCommunityMuteClock()
    }
}
