package io.github.brealorg.subshell.data.drafts

import android.content.SharedPreferences
import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.account.CommentWriteMediaAttachment
import io.github.brealorg.subshell.data.account.CommentWriteRequest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/** A comment whose send answer was lost, kept until Reddit has been read back for it. */
data class UnknownCommentSubmit(
    val request: CommentWriteRequest,
    val attemptStartedEpochSeconds: Long,
)

/**
 * WRITEAUDIT01_AN_UNCONFIRMED_COMMENT_SURVIVES_THE_PROCESS_V1 (code review of writes,
 * 2026-11-23): the rule "a comment with an unknown outcome is never sent again before Reddit is
 * read back" lived only in memory, so after the process died (or the screen's scope was cleared)
 * Send posted the same comment a second time. Text posts keep the same rule on disk
 * ([TextPostSubmitAttemptStore]); comments now do too. Device-local (sealed, never backed up):
 * it only guards a send in flight on this device.
 */
class CommentSubmitUnknownOutcomeStore(
    private val preferences: SharedPreferences,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<UnknownCommentSubmit> = synchronized(LOCK) { readStored().entries }

    fun save(entries: List<UnknownCommentSubmit>) = synchronized(LOCK) {
        val stored = readStored()
        val editor = preferences.edit()
        if (stored.unparseable != null && !preferences.contains(UNREADABLE_KEY)) {
            editor.putString(UNREADABLE_KEY, stored.unparseable)
        }
        val rows = entries.map { entry -> json.encodeToJsonElement(Stored.serializer(), Stored.from(entry)) } + stored.unreadable
        if (rows.isEmpty()) {
            editor.remove(KEY).apply()
        } else {
            editor.putString(KEY, JsonArray(rows).toString()).apply()
        }
    }

    // SEALAUDIT01_ONE_BAD_COMMENT_ENTRY_KEEPS_THE_OTHERS_V1: as DATALOSS01 for posts, entries are read
    // one by one; one that no longer reads (a field a later build needs, a renamed sort) is written
    // back as it was, and a value that is not a list at all is copied aside before it is replaced.
    // It was read as one list: one bad entry read as no entries, and the next save dropped every
    // account's guard.
    private fun readStored(): StoredEntries {
        val encoded = preferences.getString(KEY, null) ?: return StoredEntries()
        val root = runCatching { json.parseToJsonElement(encoded) }.getOrNull() as? JsonArray
            ?: return StoredEntries(unparseable = encoded)
        val entries = mutableListOf<UnknownCommentSubmit>()
        val unreadable = mutableListOf<JsonElement>()
        root.forEach { element ->
            runCatching { json.decodeFromJsonElement(Stored.serializer(), element).toEntry() }
                .onSuccess(entries::add)
                .onFailure { unreadable += element }
        }
        return StoredEntries(entries, unreadable)
    }

    private class StoredEntries(
        val entries: List<UnknownCommentSubmit> = emptyList(),
        val unreadable: List<JsonElement> = emptyList(),
        val unparseable: String? = null,
    )

    @Serializable
    private data class Stored(
        val accountStableId: String,
        val postId: String,
        val targetStableKey: String,
        val parentFullname: String,
        val text: String,
        val sort: String,
        val mediaUri: String? = null,
        val mediaMimeType: String? = null,
        val mediaSourceLinkUri: String? = null,
        val attemptStartedEpochSeconds: Long,
    ) {
        fun toEntry() = UnknownCommentSubmit(
            request = CommentWriteRequest(
                accountStableId = accountStableId,
                postId = postId,
                targetStableKey = targetStableKey,
                parentFullname = parentFullname,
                text = text,
                sort = RedditCommentSort.valueOf(sort),
                media = mediaUri?.let { uri ->
                    CommentWriteMediaAttachment(uri = uri, mimeType = mediaMimeType.orEmpty(), sourceLinkUri = mediaSourceLinkUri)
                },
            ),
            attemptStartedEpochSeconds = attemptStartedEpochSeconds,
        )

        companion object {
            fun from(entry: UnknownCommentSubmit) = Stored(
                accountStableId = entry.request.accountStableId,
                postId = entry.request.postId,
                targetStableKey = entry.request.targetStableKey,
                parentFullname = entry.request.parentFullname,
                text = entry.request.text,
                sort = entry.request.sort.name,
                mediaUri = entry.request.media?.uri,
                mediaMimeType = entry.request.media?.mimeType,
                mediaSourceLinkUri = entry.request.media?.sourceLinkUri,
                attemptStartedEpochSeconds = entry.attemptStartedEpochSeconds,
            )
        }
    }

    companion object {
        // Internal so the sealed-preferences test can check it against SealedKeysPreferences.
        internal const val KEY = "comment_submit_unknown_outcomes_v1"
        internal const val UNREADABLE_KEY = "comment_submit_unknown_outcomes_v1.unreadable"
        private val LOCK = Any()
    }
}
