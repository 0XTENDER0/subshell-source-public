package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.language.ContentLanguages
import io.github.brealorg.subshell.data.account.NsfwPreferencesResult
import io.github.brealorg.subshell.data.account.QuarantineOptInResult
import io.github.brealorg.subshell.data.account.RedditAccessCheckResult
import io.github.brealorg.subshell.data.account.RedditCommunityAccessService
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick

/**
 * #216: the #211 community access block moved out of AuthConnectViewModel —
 * the account's NSFW preference read, the random community pick (#319) and the
 * quarantine opt-in. Each answer is bound to [activeAccountId].
 */
internal class CommunityAccessCoordinator(
    private val accessService: RedditCommunityAccessService?,
    randomSource: RandomCommunitySource?,
    randomHistory: RandomCommunityHistory?,
    private val activeAccountId: () -> String?,
) {
    private val randomPicker = if (randomSource != null && randomHistory != null) {
        RandomCommunityPicker(randomSource, randomHistory)
    } else {
        null
    }

    // ISSUE211_ACCOUNT_NSFW_PREFERENCE_V1 (#211): the account's own over_18,
    // read for the tray notice; Failed while it is not the active account.
    suspend fun readNsfwAccountPreferences(account: String): NsfwPreferencesResult {
        val reader = accessService
            ?: return NsfwPreferencesResult.Failed
        val result = reader.read(account) { activeAccountId() == account }
        authDebugLog(
            "subshell-nsfw",
            "account-prefs account=${account.takeLast(6)} result=$result",
        )
        return result
    }

    // REDDITCHECK01_CHECK_REDDIT_ACCESS_V1: Diagnostics › Check Reddit access.
    suspend fun checkRedditAccess(account: String): RedditAccessCheckResult {
        val checker = accessService ?: return RedditAccessCheckResult.NotChecked
        return checker.check(account) { activeAccountId() == account }
    }

    // ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1 (#319): a random community
    // of [kind] for the active account (RandomCommunityPicker); NoneOffered
    // when Reddit offers none that may be drawn (#263), Failed when it could
    // not be asked. [isExcluded] are the reader's hidden and muted communities.
    suspend fun randomCommunity(
        account: String,
        kind: RandomCommunityKind,
        isExcluded: (String) -> Boolean,
    ): RandomCommunityPick {
        val picker = randomPicker ?: return RandomCommunityPick.Failed
        if (activeAccountId() != account) return RandomCommunityPick.Failed
        val pick = picker.pick(account, kind, isExcluded, ContentLanguages::hidesCommunity)
        authDebugLog("subshell-random", "random kind=$kind result=${pick::class.simpleName}")
        return pick
    }

    /** Fills the pool ahead of a tap while the button is on screen. */
    suspend fun prefillRandomCommunity(
        account: String,
        kind: RandomCommunityKind,
        isExcluded: (String) -> Boolean,
    ) {
        val picker = randomPicker ?: return
        picker.keepOnly(account)
        if (activeAccountId() != account) return
        picker.prefill(account, kind, isExcluded, ContentLanguages::hidesCommunity)
    }

    // ISSUE211_QUARANTINE_OPT_IN_V1: "View anyway" on a quarantined community,
    // sent once on the reader's tap; the caller reloads the feed (read-back).
    suspend fun optInToQuarantinedCommunity(
        account: String,
        communityName: String,
    ): QuarantineOptInResult {
        val service = accessService
            ?: return QuarantineOptInResult.Refused(null)
        val result = service.optIn(account, communityName) {
            activeAccountId() == account
        }
        authDebugLog("subshell-nsfw", "quarantine-optin community=$communityName result=$result")
        return result
    }
}
