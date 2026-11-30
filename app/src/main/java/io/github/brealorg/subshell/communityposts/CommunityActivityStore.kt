package io.github.brealorg.subshell.communityposts

import android.content.Context
import android.content.SharedPreferences
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * ISSUE322_WHAT_A_WATCHED_COMMUNITY_BROUGHT_IS_KEPT_V1 (#322): every new post or
 * comment the community check found, per account, so Inbox › Activity can list it
 * after its notification is gone (or when notifications are off). One sealed value
 * per account beside what was seen (`activity.<account digest>`), device-local and
 * never in a backup; the newest [MAX_ENTRIES] within [MAX_AGE_MILLIS] are kept.
 */
internal class CommunityActivityStore(
    private val preferences: SharedPreferences,
) {
    constructor(context: Context) : this(
        SealedKeysPreferences.named(context.applicationContext, COMMUNITY_POST_SEEN_PREFERENCES),
    )

    /** Keeps what [found] lists, found at [nowEpochMillis]; an id already kept stays as it was. */
    fun record(accountStableId: String, found: List<CommunityActivityEntry>, nowEpochMillis: Long) {
        if (found.isEmpty()) return
        update(accountStableId, nowEpochMillis) { entries ->
            val known = entries.mapTo(hashSetOf()) { it.thingId }
            entries + found.filter { it.thingId !in known }
        }
    }

    fun entries(accountStableId: String, nowEpochMillis: Long): List<CommunityActivityEntry> =
        bounded(read(accountStableId), nowEpochMillis)

    /** Marks [thingIds] read (an entry opened from Activity, its notification or anywhere else). */
    fun markRead(accountStableId: String, thingIds: Collection<String>, nowEpochMillis: Long) {
        if (thingIds.isEmpty()) return
        val ids = thingIds.toHashSet()
        update(accountStableId, nowEpochMillis) { entries ->
            entries.map { entry -> if (entry.thingId in ids && !entry.read) entry.copy(read = true) else entry }
        }
    }

    /** Mark all read in Inbox includes these. */
    fun markAllRead(accountStableId: String, nowEpochMillis: Long) {
        update(accountStableId, nowEpochMillis) { entries -> entries.map { it.copy(read = true) } }
    }

    /** NOTIFAUDIT01_LOGOUT_FORGETS_COMMUNITY_NOTIFICATIONS_V1, for what was found too. */
    fun forgetAccount(accountStableId: String) {
        preferences.edit().remove(accountKey(accountStableId)).apply()
        bump()
    }

    private fun update(
        accountStableId: String,
        nowEpochMillis: Long,
        change: (List<CommunityActivityEntry>) -> List<CommunityActivityEntry>,
    ) {
        synchronized(lock) {
            val before = read(accountStableId)
            val after = bounded(change(before), nowEpochMillis)
            if (after == before) return
            val key = accountKey(accountStableId)
            if (after.isEmpty()) {
                preferences.edit().remove(key).apply()
            } else {
                preferences.edit().putString(key, json.encodeToString(SERIALIZER, after)).apply()
            }
        }
        bump()
    }

    private fun read(accountStableId: String): List<CommunityActivityEntry> {
        val text = runCatching { preferences.getString(accountKey(accountStableId), null) }.getOrNull()
            ?: return emptyList()
        return runCatching { json.decodeFromString(SERIALIZER, text) }.getOrDefault(emptyList())
    }

    private fun bounded(entries: List<CommunityActivityEntry>, nowEpochMillis: Long): List<CommunityActivityEntry> =
        entries
            .filter { nowEpochMillis - it.foundAtEpochMillis <= MAX_AGE_MILLIS }
            .sortedByDescending { it.foundAtEpochMillis }
            .take(MAX_ENTRIES)

    private fun accountKey(accountStableId: String): String =
        ACTIVITY_KEY_PREFIX + communityAccountKey(accountStableId)

    companion object {
        const val MAX_ENTRIES = 200
        const val MAX_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000

        private val lock = Any()
        private val json = Json { ignoreUnknownKeys = true }
        private val SERIALIZER = ListSerializer(CommunityActivityEntry.serializer())
        private val mutableRevision = MutableStateFlow(0L)

        /** Bumped on every change in this process, so an open Inbox reads the store again. */
        val revision: StateFlow<Long> = mutableRevision.asStateFlow()

        private fun bump() {
            mutableRevision.value += 1
        }
    }
}

/** One post or comment a watched community brought. */
@Serializable
internal data class CommunityActivityEntry(
    val stream: CommunityStream,
    val community: String,
    /** The post's id (no t3_) or the comment's fullname (t1_…): unique per account. */
    val thingId: String,
    /** The post the entry opens (its own id for a post). */
    val postId: String,
    /** The post's title (for a comment, the post it is on). */
    val title: String,
    /** A comment's text, cut short; null for a post. */
    val excerpt: String? = null,
    val author: String,
    val permalink: String? = null,
    val nsfw: Boolean = false,
    /** When the check found it: the rows are grouped per community and check. */
    val foundAtEpochMillis: Long,
    val read: Boolean = false,
)

/** The sealed value per account in the seen file (SealedKeysPreferences seals this prefix too). */
internal const val ACTIVITY_KEY_PREFIX = "activity."

/** A comment's text as kept: one line, at most this long. */
internal const val COMMUNITY_ACTIVITY_EXCERPT_LENGTH = 200
