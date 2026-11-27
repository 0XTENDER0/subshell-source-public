package io.github.brealorg.subshell.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.data.account.blocksActionFor
import io.github.brealorg.subshell.data.account.communityMembershipActionForJoined
import io.github.brealorg.subshell.data.account.inProgressFor
import io.github.brealorg.subshell.data.account.membershipFlowBusyFor
import io.github.brealorg.subshell.data.account.projectedJoined
import io.github.brealorg.subshell.data.account.FOLLOWED_USER_PREFIX
import io.github.brealorg.subshell.ui.redditWebUrl
import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.ui.error.ViewportErrorHostState
import io.github.brealorg.subshell.ui.error.communityMembershipErrorPresentation
import io.github.brealorg.subshell.ui.noticeFailure
import io.github.brealorg.subshell.ui.error.ErrorPresentation
import io.github.brealorg.subshell.ui.symbols.Symbols

/**
 * ISSUE321_FOLLOWING_A_USER_IS_JOINING_THEIR_PROFILE_V1 (#321): what a profile
 * needs to follow people on Reddit. Following u/name is Reddit's join of u_name,
 * so it goes through the community membership flow (its account checks, lost
 * answers read back from the subscriptions list, authorization) unchanged; the
 * subscriptions list says who is followed.
 */
data class ProfileFollowEntryPoints(
    val subscriptions: RedditSubscriptionsUiState = RedditSubscriptionsUiState(),
    val membership: CommunityMembershipUiState = CommunityMembershipUiState(),
    val onChangeMembership: (String, String, CommunityMembershipAction) -> Unit = { _, _, _ -> },
    val onAuthorize: () -> Unit = {},
    /** Reads the subscriptions list again: (account, force). */
    val onRefresh: (String, Boolean) -> Unit = { _, _ -> },
)

/** Whether [username] is followed by [accountStableId] and what Follow may do now. */
internal data class ProfileFollowState(
    /** Null while Reddit's list has not been read this run. */
    val followed: Boolean?,
    val enabled: Boolean,
    val inProgress: Boolean,
    val authorizationRequired: Boolean,
    val error: ErrorPresentation?,
    val action: CommunityMembershipAction,
)

internal fun followedUserProfileName(username: String): String = FOLLOWED_USER_PREFIX + username.trim()

internal fun ProfileFollowEntryPoints.followStateFor(
    accountStableId: String,
    username: String,
): ProfileFollowState {
    val target = followedUserProfileName(username)
    val list = subscriptions.takeIf { it.matches(accountStableId) }?.followedUsernames
    val authoritative = list?.any { name -> name.equals(username.trim(), ignoreCase = true) }
    val followed = authoritative?.let { known ->
        membership.projectedJoined(accountStableId, target, known)
    }
    val authorizationRequired = membership.matches(accountStableId, target) &&
        membership.phase == CommunityMembershipPhase.AUTHORIZATION_REQUIRED
    val inProgress = membership.inProgressFor(accountStableId, target)
    val error = if (
        membership.phase == CommunityMembershipPhase.FAILED &&
        membership.matches(accountStableId, target)
    ) {
        communityMembershipErrorPresentation(membership)
    } else {
        null
    }
    return ProfileFollowState(
        followed = followed,
        enabled = followed != null &&
            !subscriptions.loading &&
            !membership.membershipFlowBusyFor(accountStableId) &&
            !membership.blocksActionFor(accountStableId, target),
        inProgress = inProgress,
        authorizationRequired = authorizationRequired,
        error = error,
        action = communityMembershipActionForJoined(followed == true),
    )
}

/**
 * PROFILEAUDIT01_WHO_YOU_FOLLOW_IS_READ_UNTIL_IT_IS_KNOWN_V1: while Reddit's list of followed users
 * is unknown for [accountStableId], ask for it once per visit as soon as no other read runs. The
 * list was asked for only when the tab opened with nothing loading; a failed read, or a cache-only
 * read in flight then, left "Loading…" and a greyed Follow for good.
 */
@Composable
internal fun ReadFollowedUsersOnce(follows: ProfileFollowEntryPoints, accountStableId: String) {
    val subscriptions = follows.subscriptions
    val known = subscriptions.takeIf { it.matches(accountStableId) }?.followedUsernames != null
    var askedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(accountStableId, subscriptions.loading, known) {
        if (!known && !subscriptions.loading && askedFor != accountStableId) {
            askedFor = accountStableId
            follows.onRefresh(accountStableId, true)
        }
    }
}

/** Reddit's answer when the followed users could not be read, or null. */
internal fun ProfileFollowEntryPoints.followedUsersFailure(accountStableId: String) =
    subscriptions.takeIf { it.matches(accountStableId) && !it.loading && it.followedUsernames == null }
        ?.failureKind

/** The web address of u/[username], for Share. */
internal fun userProfileWebUrl(username: String): String = redditWebUrl("/user/${username.trim()}/")

internal fun shareUserProfile(context: Context, username: String, notices: ViewportErrorHostState?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "u/${username.trim()}")
        putExtra(Intent.EXTRA_TEXT, userProfileWebUrl(username))
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.profile_share_title)))
    }.onFailure {
        notices.noticeFailure(
            UiText.Resource(R.string.profile_couldn_t_share),
            UiText.Resource(R.string.sysact_no_app_on_this_device_can_share),
        )
    }
}

/**
 * ISSUE321_ONE_BUTTON_OPENS_THE_PROFILE_ACTIONS_V1 (#321, owner): another
 * user's profile has one button, "Follow ▾" / "Following ▾", that opens Follow,
 * Message, Block and Share (no ⋮ menu). Signed out, Follow is the local list
 * and only Follow and Share are offered.
 */
@Composable
internal fun ProfileActionsButton(
    username: String,
    authenticated: Boolean,
    following: Boolean,
    followEnabled: Boolean,
    followInProgress: Boolean,
    blocked: Boolean,
    blockEnabled: Boolean,
    blockInProgress: Boolean,
    onFollow: () -> Unit,
    onMessage: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onShare: () -> Unit,
) {
    var expanded by rememberSaveable(username) { mutableStateOf(false) }
    val label = stringResource(if (following) R.string.scr_following else R.string.scr_follow)
    val actionsDescription = stringResource(R.string.profile_actions_for, username)
    Box {
        val buttonModifier = Modifier
            .height(40.dp)
            .semantics { contentDescription = "$label, $actionsDescription" }
        val content: @Composable () -> Unit = {
            if (following) {
                Icon(Symbols.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label)
            Spacer(Modifier.width(2.dp))
            Icon(Symbols.ArrowDropDown, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        if (following) {
            FilledTonalButton(
                onClick = { expanded = true },
                modifier = buttonModifier,
                contentPadding = PaddingValues(start = 14.dp, end = 8.dp),
            ) { content() }
        } else {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = buttonModifier,
                contentPadding = PaddingValues(start = 14.dp, end = 8.dp),
            ) { content() }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        when {
                            followInProgress && following -> stringResource(R.string.profile_unfollowing)
                            followInProgress -> stringResource(R.string.profile_following_in_progress)
                            following -> stringResource(R.string.profile_unfollow)
                            else -> stringResource(R.string.scr_follow)
                        },
                    )
                },
                leadingIcon = { Icon(if (following) Symbols.Check else Symbols.PersonAdd, contentDescription = null) },
                enabled = followEnabled && !followInProgress,
                onClick = {
                    expanded = false
                    onFollow()
                },
            )
            if (authenticated) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.profile_message)) },
                    leadingIcon = { Icon(Symbols.Mail, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onMessage()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            // [blocked] is optimistic: it is already the wished state while the
                            // write is in flight.
                            when {
                                blockInProgress && blocked -> stringResource(R.string.all_blocking)
                                blockInProgress -> stringResource(R.string.all_unblocking)
                                blocked -> stringResource(R.string.all_unblock)
                                else -> stringResource(R.string.all_block)
                            },
                        )
                    },
                    leadingIcon = { Icon(Symbols.Block, contentDescription = null) },
                    enabled = blockEnabled && !blockInProgress,
                    onClick = {
                        expanded = false
                        if (blocked) onUnblock() else onBlock()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_share)) },
                leadingIcon = { Icon(Symbols.Share, contentDescription = null) },
                onClick = {
                    expanded = false
                    onShare()
                },
            )
        }
    }
}

/**
 * ISSUE321_YOUR_OWN_PROFILE_IS_NOT_SOMEONE_YOU_FOLLOW_V1 (dev1 on the Pixel, 2026-11-27):
 * Reddit subscribes every account to its own `u_` profile, so the list it gives back
 * named the reader among the people they follow. Their own name is left out, by name.
 */
internal fun usersYouFollow(followed: Set<String>, ownUsername: String?): List<String> =
    followed
        .filterNot { name -> ownUsername != null && name.equals(ownUsername.removePrefix("u/"), ignoreCase = true) }
        .sortedBy { name -> name.lowercase() }
