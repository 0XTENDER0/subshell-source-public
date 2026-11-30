package io.github.brealorg.subshell.data.cache

import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import io.github.brealorg.subshell.model.MessageBubble
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * INBOXAUDIT01_A_REFRESHED_MESSAGE_IS_REDDITS_CURRENT_ONE_V1 (code review 2026-11-24): a refreshed
 * thread keeps its older stored messages, but a message Reddit sent again is shown as Reddit has
 * it now, not as it was stored.
 */
class InboxAudit01ThreadMergeTest {
    private fun bubble(id: String, body: String, at: Long) =
        MessageBubble(id = id, sender = "bob", age = "now", body = body, createdEpochSeconds = at)

    private fun thread(vararg bubbles: MessageBubble) = InboxItem(
        id = "t4_root",
        kind = ActivityKind.MESSAGE,
        title = "Subject",
        sender = "bob",
        age = "now",
        preview = "",
        conversation = bubbles.toList(),
    )

    @Test
    fun aMessageInBothCopiesTakesRedditsCurrentText() {
        val stored = thread(bubble("t4_older", "older", 1L), bubble("t4_root", "as stored", 2L))
        val fresh = thread(bubble("t4_root", "[deleted]", 2L))

        val merged = mergeRefreshedInboxItem(stored, fresh)

        assertEquals(listOf("t4_older", "t4_root"), merged.conversation.map { it.id })
        assertEquals("[deleted]", merged.conversation.single { it.id == "t4_root" }.body)
    }
}
