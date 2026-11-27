package io.github.brealorg.subshell.data.account

import io.github.brealorg.subshell.data.normalizeRedditCommunityName
import io.github.brealorg.subshell.data.error.FailureDetails

enum class CommunityMembershipAction {
    JOIN,
    LEAVE,
}

enum class CommunityMembershipPhase {
    IDLE,
    SENDING,
    AUTHORIZATION_REQUIRED,
    AUTHORIZING,
    AWAITING_CALLBACK,
    SUCCEEDED,
    FAILED,
}

enum class CommunityMembershipFailureKind {
    VALIDATION,
    ACCOUNT_CHANGED,
    CONFIGURATION,
    AUTHORIZATION,
    CALLBACK,
    BROWSER_LAUNCH,
    SESSION,
    HTTP,
    PROTOCOL,
    OUTCOME_UNKNOWN,
    NOT_CONFIRMED,
}

internal data class CommunityMembershipRequest(
    val accountStableId: String,
    val communityName: String,
    val action: CommunityMembershipAction,
)

data class CommunityMembershipUiState(
    val phase: CommunityMembershipPhase = CommunityMembershipPhase.IDLE,
    val accountStableId: String? = null,
    val communityName: String? = null,
    val action: CommunityMembershipAction? = null,
    val failureKind: CommunityMembershipFailureKind? = null,
    val failureRetryable: Boolean = false,
    val failureStatusCode: Int? = null,
    val failureDetails: FailureDetails? = null,
    val message: String? = null,
    val completionRevision: Long = 0L,
    // COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1: earlier writes still being
    // read back (a join that succeeded or whose answer was lost) when another community's began.
    val earlier: List<CommunityMembershipUiState> = emptyList(),
) {
    init {
        require(completionRevision >= 0L) {
            "Community membership completion revision cannot be negative"
        }
    }

    val inProgress: Boolean
        get() = phase in setOf(
            CommunityMembershipPhase.SENDING,
            CommunityMembershipPhase.AUTHORIZING,
            CommunityMembershipPhase.AWAITING_CALLBACK,
        )

    // LOW_DATA_MEMBERSHIP_MATCH_NEEDS_A_NAME_V1 (OCB-601): an unnamed state
    // (a failure for a blank name) matches no community, instead of every
    // community whose name does not normalize (null == null).
    fun matches(
        accountStableId: String,
        communityName: String,
    ): Boolean {
        val own = this.communityName ?: return false
        val asked = normalizeCommunityMembershipNameOrNull(communityName) ?: return false
        return this.accountStableId == accountStableId.trim() && own.equals(asked, ignoreCase = true)
    }
}

internal fun CommunityMembershipRequest.normalizedCommunityMembershipRequest():
    CommunityMembershipRequest {
    val account = accountStableId.trim()
    require(account.isNotEmpty()) {
        "Community membership account cannot be blank"
    }
    require(account.length <= COMMUNITY_MEMBERSHIP_ACCOUNT_MAX_CHARS) {
        "Community membership account is too long"
    }
    return copy(
        accountStableId = account,
        communityName = normalizeCommunityMembershipName(communityName),
    )
}

internal fun normalizeCommunityMembershipName(value: String): String {
    // ISSUE321: following u/name joins u_name, and a username may carry a
    // hyphen; only this flow accepts one (community names never do).
    val trimmed = value.trim()
    if (trimmed.startsWith(FOLLOWED_USER_PREFIX, ignoreCase = true) && '-' in trimmed) {
        val username = trimmed.drop(FOLLOWED_USER_PREFIX.length)
        require(username.length in 1..MAX_FOLLOWED_USERNAME_LENGTH && username.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            "Reddit username contains unsupported characters"
        }
        return trimmed.lowercase()
    }
    return normalizeRedditCommunityName(value)
}

private const val MAX_FOLLOWED_USERNAME_LENGTH = 20

internal fun normalizeCommunityMembershipNameOrNull(value: String): String? =
    runCatching { normalizeCommunityMembershipName(value) }.getOrNull()

private const val COMMUNITY_MEMBERSHIP_ACCOUNT_MAX_CHARS = 256

/** ISSUE321: Reddit's name for a user's profile as a subscription: following u/name joins u_name. */
internal const val FOLLOWED_USER_PREFIX = "u_"
