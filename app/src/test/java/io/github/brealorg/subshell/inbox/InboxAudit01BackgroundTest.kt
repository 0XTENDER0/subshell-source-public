package io.github.brealorg.subshell.inbox

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.RedditModmailConversation
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import io.github.brealorg.subshell.model.MessageBubble
import io.github.brealorg.subshell.ui.SubshellSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * INBOXAUDIT01 (code review of inbox, Modmail and Direct Chat, 2026-11-24): the background check
 * announces what came in while Android held it back, and one conversation is one notification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InboxAudit01BackgroundTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences("subshell_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(SubshellSettings.INBOX_NOTIFICATIONS_ENABLED, true)
            .commit()
    }

    // INBOXAUDIT01_A_CHECK_HELD_BACK_BY_ANDROID_STILL_NOTIFIES_V1: Doze, an App Standby bucket or no
    // network can hold the 15-minute check for hours.
    @Test
    fun aCheckHeldBackOvernightStillAnnouncesWhatCameIn() {
        var now = 1_000_000_000L
        val store = InboxBackgroundEventStore(context) { now }
        store.reconcile("reddit:alice", listOf("message:t4_old"))

        now += 9L * 60L * 60L * 1_000L
        val morning = store.reconcile("reddit:alice", listOf("message:t4_new", "message:t4_old"))

        assertEquals(listOf("message:t4_new"), morning.newEventKeys)
    }

    // INBOXAUDIT01_ANOTHER_ACCOUNTS_TURN_RETAKES_THE_BASELINE_V1: what the age rule was for.
    @Test
    fun comingBackFromAnotherAccountRetakesTheBaselineSilently() {
        var now = 1_000_000_000L
        val store = InboxBackgroundEventStore(context) { now }
        InboxBackgroundSyncScheduler.schedule(context, "reddit:alice")
        store.reconcile("reddit:alice", listOf("message:t4_old"))

        InboxBackgroundSyncScheduler.schedule(context, "reddit:bob")
        InboxBackgroundSyncScheduler.schedule(context, "reddit:alice")
        now += 60L * 1_000L
        val back = store.reconcile("reddit:alice", listOf("message:t4_while_bob", "message:t4_old"))

        assertFalse(back.initializedBefore)
        assertEquals(emptyList<String>(), back.newEventKeys)
    }

    @Test
    fun theSameAccountScheduledAgainKeepsItsBaseline() {
        var now = 1_000_000_000L
        val store = InboxBackgroundEventStore(context) { now }
        InboxBackgroundSyncScheduler.schedule(context, "reddit:alice")
        store.reconcile("reddit:alice", listOf("message:t4_old"))

        InboxBackgroundSyncScheduler.schedule(context, "reddit:alice")
        now += 60L * 1_000L
        val next = store.reconcile("reddit:alice", listOf("message:t4_new", "message:t4_old"))

        assertEquals(listOf("message:t4_new"), next.newEventKeys)
    }

    private fun thread(newestIncoming: String) = InboxItem(
        id = "t4_thread",
        kind = ActivityKind.MESSAGE,
        title = "About the beta",
        sender = "bob",
        age = "now",
        preview = "text $newestIncoming",
        unread = true,
        conversation = listOf(
            MessageBubble(id = "t4_thread", sender = "bob", age = "1h", body = "first", createdEpochSeconds = 1L),
            MessageBubble(id = newestIncoming, sender = "bob", age = "now", body = "text $newestIncoming", createdEpochSeconds = 2L),
        ),
    )

    private fun postThread(item: InboxItem) {
        InboxNotificationCenter.postNewEvents(
            context = context,
            accountStableId = "reddit:alice",
            items = listOf(item),
            locallySeenIds = emptySet(),
            newEventKeys = listOf(item.inboxBackgroundEventKey()),
        )
    }

    // INBOXAUDIT01_ONE_CONVERSATION_IS_ONE_NOTIFICATION_V1
    @Test
    fun aSecondMessageInAConversationUpdatesItsNotification() {
        postThread(thread("t4_second"))
        postThread(thread("t4_third"))

        assertEquals(1, manager.activeNotifications.size)
        assertEquals(1, storedRecords())
    }

    private fun modmail(updated: Long) = RedditModmailConversation(
        id = "abc1",
        communityName = "test",
        subject = "Subject",
        participantName = null,
        preview = "preview $updated",
        lastUpdatedEpochSeconds = updated,
        unread = true,
        isInternal = false,
        messageCount = 1,
    )

    @Test
    fun aSecondModmailMessageInAConversationUpdatesItsNotification() {
        listOf(modmail(1L), modmail(2L)).forEach { conversation ->
            InboxNotificationCenter.postNewModmailEvents(
                context = context,
                accountStableId = "reddit:alice",
                conversations = listOf(conversation),
                newEventKeys = listOf(conversation.modmailBackgroundEventKey()),
            )
        }

        assertEquals(1, manager.activeNotifications.size)
        assertEquals(1, storedRecords())
    }

    private fun storedRecords(): Int =
        context.getSharedPreferences("subshell_inbox_notifications", Context.MODE_PRIVATE)
            .getStringSet("posted_notification_records_v1", emptySet())
            .orEmpty()
            .size
}
