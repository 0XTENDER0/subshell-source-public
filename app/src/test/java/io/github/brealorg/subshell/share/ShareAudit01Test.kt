package io.github.brealorg.subshell.share

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.ui.ComposerMediaAttachment
import io.github.brealorg.subshell.ui.ComposerMediaKind
import io.github.brealorg.subshell.ui.ComposerPostType
import io.github.brealorg.subshell.ui.SharedPostContent
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.app.sharedMediaReferencedUris
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SHAREAUDIT01 (code review of share, widgets and shortcuts, 2026-11-29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareAudit01Test {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000L
        while (!condition() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aSlowEarlierShareDoesNotReplaceTheNewestOne() {
        val photosCopied = CountDownLatch(1)
        val photosDone = CountDownLatch(1)
        val photos = SharedPostContent(type = ComposerPostType.MEDIA, title = "Ten photos")
        val link = SharedPostContent(type = ComposerPostType.LINK, linkUrl = "https://example.org/")
        val viewModel = ShareImportViewModel(
            readShare = { _, intent ->
                if (intent.getStringExtra("which") == "photos") {
                    photosCopied.await(5, TimeUnit.SECONDS)
                    photosDone.countDown()
                    photos
                } else {
                    link
                }
            },
        )

        viewModel.read(context, Intent(Intent.ACTION_SEND).putExtra("which", "photos"), requestId = 1L)
        viewModel.read(context, Intent(Intent.ACTION_SEND).putExtra("which", "link"), requestId = 2L)
        waitFor { viewModel.launch != null }
        assertEquals(2L, viewModel.launch?.requestId)

        photosCopied.countDown()
        photosDone.await(5, TimeUnit.SECONDS)
        waitFor { false }
        assertEquals(2L, viewModel.launch?.requestId)
        assertEquals(link, viewModel.launch?.content)
    }

    @Test
    fun aCopyAnUnsentMessageUsesIsNotPruned() {
        val directory = sharedMediaDirectory(context).apply { mkdirs() }
        val reply = File(directory, "reply.png").apply { writeText("r"); setLastModified(0L) }
        val newMessage = File(directory, "new-message.png").apply { writeText("n"); setLastModified(0L) }
        val orphan = File(directory, "orphan.png").apply { writeText("o"); setLastModified(0L) }
        fun uri(name: String) = "content://${context.packageName}.files/shared_into_subshell/$name"
        val state = SubshellState()
        state.updateMessageConversationMedia(
            accountStableId = state.activeAccountId,
            inboxItemId = "t4_abc",
            media = ComposerMediaAttachment(uri("reply.png"), "image/png", ComposerMediaKind.IMAGE),
        )
        SharedMediaInUse.hold(uri("new-message.png"))
        try {
            pruneSharedMedia(context, sharedMediaReferencedUris(state))
        } finally {
            SharedMediaInUse.release(uri("new-message.png"))
        }

        assertTrue("a conversation reply's picture stays", reply.exists())
        assertTrue("a new message's picture on screen stays", newMessage.exists())
        assertTrue("nothing else holds this one", !orphan.exists())
    }
}
