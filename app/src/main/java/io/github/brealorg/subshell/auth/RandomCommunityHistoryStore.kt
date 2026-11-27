package io.github.brealorg.subshell.auth

import android.content.SharedPreferences

// ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1: the latest picks per account,
// kept on this device only (never in a backup) and sealed like the reader's
// other histories (key prefix RANDOM_COMMUNITY_PICKS_KEY_PREFIX in
// SealedKeysPreferences' device file).
internal const val RANDOM_COMMUNITY_PICKS_KEY_PREFIX = "random_community_picks.v1."

internal fun randomCommunityPicksKey(account: String): String =
    RANDOM_COMMUNITY_PICKS_KEY_PREFIX + account.trim().lowercase()

internal class RandomCommunityHistoryStore(
    private val preferences: () -> SharedPreferences,
    private val limit: Int = RANDOM_COMMUNITY_HISTORY_SIZE,
) : RandomCommunityHistory {
    private val memory = HashMap<String, List<String>>()

    @Synchronized
    override fun recent(account: String): List<String> = memory.getOrPut(account) {
        preferences().getString(randomCommunityPicksKey(account), null)
            ?.lineSequence()?.filter(String::isNotBlank)?.toList()
            .orEmpty()
    }

    @Synchronized
    override fun add(account: String, community: String) {
        val updated = (recent(account).filterNot { it.equals(community, ignoreCase = true) } + community).takeLast(limit)
        memory[account] = updated
        preferences().edit().putString(randomCommunityPicksKey(account), updated.joinToString("\n")).apply()
    }
}
