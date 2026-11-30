package io.github.brealorg.subshell.auth

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.DirectChatReactionPresentationCache
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditDirectChatLiveReader
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditDirectChatLiveResult
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import io.github.brealorg.subshell.model.MessageBubble
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * INBOXAUDIT01 (code review of inbox, Modmail and Direct Chat, 2026-11-24): Direct Chat's state is
 * written atomically from every thread, and its reaction cache stays off the main thread.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InboxAudit01DirectChatTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val cacheExecutor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "cache-io") }

    @After
    fun tearDown() {
        scope.cancel()
        cacheExecutor.shutdownNow()
    }

    private class Callbacks(
        val onConnected: () -> Unit,
        val onMessages: (List<MessageBubble>) -> Unit,
    )

    private class Reader : AuthenticatedRedditDirectChatLiveReader {
        val callbacks = CompletableDeferred<Callbacks>()

        override suspend fun stream(
            accountStableId: String,
            participantUsername: String,
            since: String?,
            onConnected: () -> Unit,
            onCursor: (String) -> Unit,
            onMessages: (List<MessageBubble>) -> Unit,
            onPeerTyping: (Boolean) -> Unit,
            onRedactions: (List<String>) -> Unit,
        ): AuthenticatedRedditDirectChatLiveResult {
            callbacks.complete(Callbacks(onConnected, onMessages))
            CompletableDeferred<Unit>().await()
            error("not reached")
        }
    }

    private fun coordinator(reader: Reader, cache: DirectChatReactionPresentationCache? = null) = DirectChatCoordinator(
        directChatStartWriter = null,
        directChatLiveReader = reader,
        directChatTypingWriter = null,
        directChatRedactionWriter = null,
        directChatReactionWriter = null,
        directChatReactionPresentationCache = cache,
        directChatReactionRelationsProbeReader = null,
        onChatStarted = {},
        scope = scope,
        cacheDispatcher = cacheExecutor.asCoroutineDispatcher(),
    )

    // INBOXAUDIT01_DIRECT_CHAT_STATE_IS_WRITTEN_ATOMICALLY_V1: onConnected runs on the reader's
    // thread; with a separate read and write it put back a stale copy over a write made meanwhile.
    @Test
    fun aConnectOnTheReadersThreadLosesNoWriteMadeMeanwhile() {
        val reader = Reader()
        val chat = coordinator(reader)
        chat.startRedditDirectChatLive("reddit:alice", "t4_chat", "bob")
        val callbacks = runBlocking { withTimeout(2_000) { reader.callbacks.await() } }
        val batches = 4_000
        val start = CountDownLatch(1)
        val connects = Thread {
            start.await()
            repeat(batches) { callbacks.onConnected() }
        }
        val messages = Thread {
            start.await()
            repeat(batches) { index ->
                callbacks.onMessages(
                    listOf(MessageBubble(id = "\$m$index", sender = "bob", age = "now", body = "$index", createdEpochSeconds = index.toLong())),
                )
            }
        }
        connects.start()
        messages.start()
        start.countDown()
        connects.join()
        messages.join()

        // Each batch raises the revision once; a write lost to a stale copy lowers the total.
        assertEquals(batches.toLong(), chat.directChatLiveUiState.value.contentRevision)
    }

    /** Records which thread reads the cache, and how many reads overlap. */
    private class Recording(private val delegate: SharedPreferences) : SharedPreferences by delegate {
        val threads = mutableListOf<String>()
        val inside = AtomicInteger()
        val mostAtOnce = AtomicInteger()
        var holdFirst: CountDownLatch? = null

        override fun getString(key: String?, defValue: String?): String? {
            val now = inside.incrementAndGet()
            mostAtOnce.accumulateAndGet(now, ::maxOf)
            synchronized(threads) { threads += Thread.currentThread().name }
            holdFirst?.also { holdFirst = null }?.await(300, TimeUnit.MILLISECONDS)
            return delegate.getString(key, defValue).also { inside.decrementAndGet() }
        }
    }

    private fun recordingCache(): Pair<Recording, DirectChatReactionPresentationCache> {
        val preferences = Recording(context.getSharedPreferences("inbox_audit_01_reactions", Context.MODE_PRIVATE))
        return preferences to DirectChatReactionPresentationCache(
            preferences = preferences,
            json = SubshellNetworkJson.providerJson,
        )
    }

    // INBOXAUDIT01_THE_REACTION_CACHE_IS_READ_OFF_THE_MAIN_THREAD_V1
    @Test
    fun openingAChatReadsTheReactionCacheOffTheCallersThread() {
        val (preferences, cache) = recordingCache()
        val reader = Reader()
        coordinator(reader, cache).startRedditDirectChatLive("reddit:alice", "t4_chat", "bob")
        runBlocking { withTimeout(2_000) { reader.callbacks.await() } }

        assertEquals(listOf("cache-io"), synchronized(preferences.threads) { preferences.threads.map { it.substringBefore(" @coroutine") } })
    }

    @Test
    fun twoSavesOfOneChatDoNotMergeAtTheSameTime() {
        val (preferences, cache) = recordingCache()
        preferences.holdFirst = CountDownLatch(1)
        val save = {
            cache.save(
                accountStableId = "reddit:alice",
                inboxItemId = "t4_chat",
                participantUsername = "bob",
                messages = emptyList(),
                reactions = emptyList(),
            )
        }
        val first = Thread { save() }
        first.start()
        Thread.sleep(50)
        val second = Thread { save() }
        second.start()
        first.join()
        second.join()

        assertEquals(1, preferences.mostAtOnce.get())
    }
}
