package io.github.brealorg.subshell.communityposts

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import java.security.MessageDigest

/**
 * ISSUE239_SEEN_POSTS_STAY_ON_THE_DEVICE_V1: the newest post seen per account
 * and community, with when it was checked. Device-local (never in a backup):
 * a restored or new phone starts with a silent baseline.
 *
 * NOTIFAUDIT01_WHAT_WAS_SEEN_IS_SEALED_V1 (code review 2026-11-24): the keys used to name each
 * watched community (and the account) in plain text in an unsealed file, while the watch list
 * itself is sealed (PRIVATEPREFS01). Each account now has one sealed value holding its
 * communities; the key carries only a digest of the account. The old plain keys are dropped once,
 * so every watched community starts again with a silent baseline after the update.
 */
internal class CommunityPostSeenStore(context: Context) {
    private val preferences: SharedPreferences =
        SealedKeysPreferences.named(context.applicationContext, COMMUNITY_POST_SEEN_PREFERENCES)

    init {
        dropPlainTextKeys()
    }

    /**
     * The watermark to compare with, or null for a new baseline: never
     * checked, or checked so long ago (the phone was off, the account was not
     * active) that everything since would arrive at once.
     */
    fun watermark(
        accountStableId: String,
        communityName: String,
        nowEpochMillis: Long,
        stream: CommunityStream = CommunityStream.POSTS,
    ): Long? {
        val entry = read(accountStableId)[entryKey(communityName, stream)] ?: return null
        if (nowEpochMillis - entry.checkedAt > COMMUNITY_POST_BASELINE_MAX_AGE_MILLIS) return null
        return entry.watermark
    }

    fun save(
        accountStableId: String,
        communityName: String,
        watermark: Long?,
        nowEpochMillis: Long,
        stream: CommunityStream = CommunityStream.POSTS,
    ) {
        val entries = read(accountStableId).toMutableMap()
        entries[entryKey(communityName, stream)] = Seen(watermark, nowEpochMillis)
        write(accountStableId, entries)
    }

    /** Drops what was seen in communities no longer watched, so watching again starts silently. */
    fun forgetAllBut(accountStableId: String, watched: Collection<String>) {
        val keep = watched.mapTo(hashSetOf()) { it.lowercase() }
        val entries = read(accountStableId)
        val kept = entries.filterKeys { key -> key.community in keep }
        if (kept.size != entries.size) write(accountStableId, kept)
    }

    /** NOTIFAUDIT01_LOGOUT_FORGETS_COMMUNITY_NOTIFICATIONS_V1: everything [accountStableId] saw. */
    fun forgetAccount(accountStableId: String) {
        preferences.edit().remove(accountKey(accountStableId)).apply()
    }

    private data class EntryKey(val community: String, val stream: CommunityStream)

    private data class Seen(val watermark: Long?, val checkedAt: Long)

    private fun entryKey(communityName: String, stream: CommunityStream) =
        EntryKey(communityName.lowercase(), stream)

    private fun read(accountStableId: String): Map<EntryKey, Seen> {
        val text = runCatching { preferences.getString(accountKey(accountStableId), null) }.getOrNull()
            ?: return emptyMap()
        return text.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 4) return@mapNotNull null
            val stream = CommunityStream.entries.firstOrNull { it.name == parts[1] } ?: return@mapNotNull null
            val checkedAt = parts[3].toLongOrNull() ?: return@mapNotNull null
            EntryKey(parts[0], stream) to Seen(parts[2].toLongOrNull(), checkedAt)
        }.toMap()
    }

    private fun write(accountStableId: String, entries: Map<EntryKey, Seen>) {
        val key = accountKey(accountStableId)
        if (entries.isEmpty()) {
            preferences.edit().remove(key).apply()
            return
        }
        val text = entries.entries.joinToString("\n") { (entry, seen) ->
            "${entry.community}\t${entry.stream.name}\t${seen.watermark ?: ""}\t${seen.checkedAt}"
        }
        preferences.edit().putString(key, text).apply()
    }

    private fun accountKey(accountStableId: String): String =
        SEEN_KEY_PREFIX + communityAccountKey(accountStableId)

    private fun dropPlainTextKeys() {
        runCatching {
            if (preferences.getInt(KEY_FORMAT_KEY, 1) >= KEY_FORMAT) return
            val plain = preferences.all.keys.filter { it.startsWith(PLAIN_SEEN_KEY_PREFIX) }
            preferences.edit()
                .apply { plain.forEach(::remove) }
                .putInt(KEY_FORMAT_KEY, KEY_FORMAT)
                .apply()
        }
    }
}

/**
 * A digest of the account for keys and notification tags, so neither names the account.
 * NOTIFAUDIT01_ONE_ACCOUNT_KEY_FOR_THE_STORE_AND_THE_SHADE_V1: the seen store and the
 * notification groups share it (they kept two copies of an encoding in step by hand).
 */
internal fun communityAccountKey(accountStableId: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(accountStableId.trim().toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(digest.copyOf(16), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/** What is watched in a community; each keeps its own newest-seen id. */
internal enum class CommunityStream {
    POSTS,
    // ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1
    COMMENTS,
}

internal const val COMMUNITY_POST_SEEN_PREFERENCES = SealedKeysPreferences.COMMUNITY_POST_SEEN_PREFERENCES_NAME

/** The sealed value per account (SealedKeysPreferences seals keys of this file with this prefix). */
internal const val SEEN_KEY_PREFIX = "seen."
private const val PLAIN_SEEN_KEY_PREFIX = "seen:"
private const val KEY_FORMAT_KEY = "key_format"
private const val KEY_FORMAT = 2

/**
 * NOTIFAUDIT01_A_CHECK_HELD_BACK_BY_ANDROID_STILL_NOTIFIES_V1 (code review 2026-11-24): was two
 * hours, as the Inbox's was (INBOXAUDIT01 made it seven days): a check Android held back
 * overnight (Doze, a standby bucket, no network) started again silently and announced nothing.
 * The store is per account, so another account's turn needs no age rule; a check still
 * notifies at most [MAX_NOTIFIED_POSTS_PER_COMMUNITY] per community.
 */
internal const val COMMUNITY_POST_BASELINE_MAX_AGE_MILLIS = 7L * 24L * 60L * 60L * 1000L
