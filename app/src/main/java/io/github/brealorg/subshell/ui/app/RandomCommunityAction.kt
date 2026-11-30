package io.github.brealorg.subshell.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick
import io.github.brealorg.subshell.ui.RandomCommunityPlacement
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.ui.components.InlineProgressIndicator
import io.github.brealorg.subshell.ui.error.ErrorPresentation
import io.github.brealorg.subshell.ui.error.ErrorPresentationKind
import io.github.brealorg.subshell.ui.error.ViewportErrorHostState
import io.github.brealorg.subshell.ui.symbols.Symbols
import kotlinx.coroutines.launch

// ISSUE211_RANDOM_NSFW_COMMUNITY_V1 / ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1:
// one pick action for every placement (Search, Communities, navigation menu)
// and both kinds. A tap shows "Finding a community…" at once (the owner could
// not tell a tap had registered), another tap while one runs does nothing,
// and the pick opens only for the account that asked.

/** The picker as SubshellApp receives it: account, kind and what never to draw. */
internal typealias RandomCommunityPicker =
    suspend (account: String, kind: RandomCommunityKind, isExcluded: (String) -> Boolean) -> RandomCommunityPick

internal typealias RandomCommunityPrefill =
    (account: String, kind: RandomCommunityKind, isExcluded: (String) -> Boolean) -> Unit

@Stable
internal class RandomCommunityAction(
    private val onStart: (RandomCommunityKind) -> Unit,
    private val onPrefill: (RandomCommunityKind) -> Unit,
) {
    /** The kind being drawn now, or null. */
    var inProgress by mutableStateOf<RandomCommunityKind?>(null)
        internal set

    fun start(kind: RandomCommunityKind) {
        if (inProgress == null) onStart(kind)
    }

    fun prefill(kind: RandomCommunityKind) = onPrefill(kind)
}

internal val LocalRandomCommunityAction =
    staticCompositionLocalOf<RandomCommunityAction?> { null }

internal const val RANDOM_COMMUNITY_SCOPE = "random-community"

@Composable
internal fun rememberRandomCommunityAction(
    state: SubshellState,
    pick: RandomCommunityPicker?,
    prefill: RandomCommunityPrefill?,
    noticeHost: ViewportErrorHostState,
): RandomCommunityAction? {
    val scope = rememberCoroutineScope()
    val currentPick by rememberUpdatedState(pick)
    val currentPrefill by rememberUpdatedState(prefill)
    if (pick == null) return null
    return remember(state, noticeHost) {
        lateinit var action: RandomCommunityAction
        action = RandomCommunityAction(
            onStart = { kind ->
                val picker = currentPick ?: return@RandomCommunityAction
                val account = state.activeAccountId
                action.inProgress = kind
                noticeHost.clear(RANDOM_COMMUNITY_SCOPE)
                scope.launch {
                    try {
                        val result = picker(account, kind, state::excludesFromRandomCommunity)
                        if (state.activeAccountId != account) return@launch
                        if (result is RandomCommunityPick.Found) {
                            state.openRandomCommunity(result.name, kind)
                            // The next tap should not wait for Reddit.
                            currentPrefill?.invoke(account, kind, state::excludesFromRandomCommunity)
                        } else {
                            noticeHost.present(
                                scopeKey = RANDOM_COMMUNITY_SCOPE,
                                presentation = randomCommunityNotice(result, kind),
                                failureDetails = null,
                                onRetry = null,
                            )
                        }
                    } finally {
                        action.inProgress = null
                    }
                }
            },
            onPrefill = { kind ->
                currentPrefill?.invoke(state.activeAccountId, kind, state::excludesFromRandomCommunity)
            },
        )
        action
    }
}

private fun randomCommunityNotice(pick: RandomCommunityPick, kind: RandomCommunityKind): ErrorPresentation {
    val nsfw = kind == RandomCommunityKind.NSFW
    val (title, message) = when (pick) {
        // ISSUE263_NO_NSFW_COMMUNITY_OFFERED_IS_NOT_A_FAILURE_V1: for NSFW, Reddit's
        // own answer is not one a retry changes (ISSUE263_NSFW_SEARCH_PREFERENCE_NOTICE_V1).
        is RandomCommunityPick.NoneOffered -> if (nsfw) {
            R.string.notice_randomnsfwco_reddit_offered_no_nsfw_communities to
                R.string.notice_randomnsfwco_reddit_returned_none_for_this_account_trying
        } else {
            R.string.notice_random_reddit_offered_no_community to R.string.notice_random_none_could_be_opened
        }
        RandomCommunityPick.NoneInShownLanguages -> if (nsfw) {
            R.string.notice_randomnsfwco_no_nsfw_community_in_your_languages to
                R.string.notice_randomnsfwco_every_nsfw_community_reddit_offered_is_in
        } else {
            R.string.notice_random_no_community_in_your_languages to
                R.string.notice_random_every_community_reddit_offered_is_in
        }
        else -> (
            if (nsfw) R.string.notice_randomnsfwco_couldn_t_find_an_nsfw_community
            else R.string.notice_random_couldn_t_find_a_community
            ) to R.string.notice_randomnsfwco_couldn_t_reach_reddit_try_again_in
    }
    return ErrorPresentation(
        kind = ErrorPresentationKind.DEGRADED,
        title = UiText.Resource(title),
        message = UiText.Resource(message),
    )
}

/** "Random" and, while NSFW posts show, "Random NSFW" at [placement], side by side. */
@Composable
internal fun RandomCommunityButtons(
    state: SubshellState,
    placement: RandomCommunityPlacement,
    modifier: Modifier = Modifier,
) {
    val action = LocalRandomCommunityAction.current ?: return
    if (!state.offersRandomCommunity(placement)) return
    val nsfw = state.offersRandomNsfwCommunity(placement)
    // Fill the pools while the buttons are on screen, so a tap rarely waits.
    LaunchedEffect(action, state.activeAccountId, nsfw) {
        action.prefill(RandomCommunityKind.SFW)
        if (nsfw) action.prefill(RandomCommunityKind.NSFW)
    }
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RandomCommunityChip(action, RandomCommunityKind.SFW, R.string.random_community_chip)
        if (nsfw) RandomCommunityChip(action, RandomCommunityKind.NSFW, R.string.random_nsfw_community_chip)
    }
}

@Composable
internal fun RandomCommunityChip(
    action: RandomCommunityAction,
    kind: RandomCommunityKind,
    label: Int,
    modifier: Modifier = Modifier,
) {
    val running = action.inProgress == kind
    AssistChip(
        modifier = modifier,
        onClick = { action.start(kind) },
        enabled = action.inProgress == null,
        label = {
            Text(if (running) stringResource(R.string.notice_randomnsfwco_finding_a_community) else stringResource(label))
        },
        leadingIcon = {
            Row {
                if (running) {
                    InlineProgressIndicator()
                } else {
                    Icon(Symbols.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        },
    )
}

/**
 * ISSUE319_ANOTHER_ONE_REPLACES_THE_RANDOM_COMMUNITY_V1: on a community Random
 * opened, the same chip draws another of the same kind in its place.
 */
@Composable
internal fun RandomCommunityAnotherOne(state: SubshellState, modifier: Modifier = Modifier) {
    val action = LocalRandomCommunityAction.current ?: return
    val kind = state.randomKindOfCurrentCommunity() ?: return
    if (kind == RandomCommunityKind.NSFW && !state.showNsfwPosts) return
    RandomCommunityChip(action, kind, R.string.random_community_another_one, modifier)
}
