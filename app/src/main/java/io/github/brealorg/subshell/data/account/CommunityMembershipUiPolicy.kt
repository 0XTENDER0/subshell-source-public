package io.github.brealorg.subshell.data.account

internal fun communityMembershipActionForJoined(
    joined: Boolean,
): CommunityMembershipAction =
    if (joined) {
        CommunityMembershipAction.LEAVE
    } else {
        CommunityMembershipAction.JOIN
    }

internal fun CommunityMembershipUiState.projectedJoined(
    accountStableId: String,
    communityName: String,
    authoritativeJoined: Boolean,
): Boolean {
    val own = stateFor(accountStableId, communityName) ?: return authoritativeJoined
    if (own.phase != CommunityMembershipPhase.SUCCEEDED) return authoritativeJoined

    return when (own.action) {
        CommunityMembershipAction.JOIN -> true
        CommunityMembershipAction.LEAVE -> false
        null -> authoritativeJoined
    }
}

internal fun CommunityMembershipUiState.inProgressFor(
    accountStableId: String,
    communityName: String,
): Boolean =
    inProgress &&
        matches(accountStableId, communityName)

/**
 * Whether a membership write or authorization of [accountStableId] is under way, so every Join and
 * Leave of that account waits for it.
 *
 * COMMUNITYAUDIT01_ANOTHER_ACCOUNTS_MEMBERSHIP_WRITE_LEAVES_THE_BUTTONS_V1 (code review
 * 2026-11-26): the check ignored the account, so an authorization left open in the browser by the
 * previous account greyed out every button of the next one until its callback came.
 */
internal fun CommunityMembershipUiState.membershipFlowBusyFor(accountStableId: String): Boolean =
    this.accountStableId == accountStableId.trim() &&
        (inProgress || phase == CommunityMembershipPhase.AUTHORIZATION_REQUIRED)

internal fun CommunityMembershipUiState.blocksActionFor(
    accountStableId: String,
    communityName: String,
): Boolean {
    val own = stateFor(accountStableId, communityName) ?: return false

    return own.inProgress ||
        own.phase == CommunityMembershipPhase.SUCCEEDED ||
        (
            own.phase == CommunityMembershipPhase.FAILED &&
                own.failureKind ==
                CommunityMembershipFailureKind.OUTCOME_UNKNOWN
        )
}

/**
 * The state of [communityName]'s latest write for [accountStableId]: the current one, or an earlier
 * one still being read back (COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1).
 */
internal fun CommunityMembershipUiState.stateFor(
    accountStableId: String,
    communityName: String,
): CommunityMembershipUiState? =
    if (matches(accountStableId, communityName)) {
        this
    } else {
        earlier.firstOrNull { state -> state.matches(accountStableId, communityName) }
    }

internal fun CommunityMembershipUiState.failureMessageFor(
    accountStableId: String,
    communityName: String,
): String? {
    if (
        phase != CommunityMembershipPhase.FAILED ||
        !matches(accountStableId, communityName)
    ) {
        return null
    }

    message?.takeIf(String::isNotBlank)?.let {
        return it
    }

    return when (failureKind) {
        CommunityMembershipFailureKind.VALIDATION ->
            "This community membership request is invalid."

        CommunityMembershipFailureKind.ACCOUNT_CHANGED ->
            "The active Reddit account changed. Try again."

        CommunityMembershipFailureKind.CONFIGURATION ->
            "Community membership changes are unavailable for this account."

        CommunityMembershipFailureKind.AUTHORIZATION,
        CommunityMembershipFailureKind.CALLBACK,
        CommunityMembershipFailureKind.BROWSER_LAUNCH,
        ->
            "Reddit authorization did not complete."

        CommunityMembershipFailureKind.SESSION ->
            "Your Reddit session needs attention."

        CommunityMembershipFailureKind.HTTP ->
            if (failureStatusCode == 429) {
                "Reddit is rate limiting this action. Try again later."
            } else {
                failureStatusCode?.let { status ->
                    "Reddit rejected the membership change (HTTP $status)."
                } ?: "Reddit rejected the membership change."
            }

        CommunityMembershipFailureKind.PROTOCOL ->
            "Reddit returned an unexpected response."

        CommunityMembershipFailureKind.OUTCOME_UNKNOWN ->
            "Reddit may have received the membership change. " +
                "Refresh before trying again."

        CommunityMembershipFailureKind.NOT_CONFIRMED ->
            NOT_CONFIRMED_MEMBERSHIP_MESSAGE

        null -> null
    }
}

internal const val NOT_CONFIRMED_MEMBERSHIP_MESSAGE =
    "Reddit still doesn't show this change. It may not have gone through. " +
        "Check the community and try again."

internal const val NOT_CHECKED_MEMBERSHIP_MESSAGE =
    "subshell couldn't check with Reddit whether this change went through. " +
        "Refresh the community before trying again."
