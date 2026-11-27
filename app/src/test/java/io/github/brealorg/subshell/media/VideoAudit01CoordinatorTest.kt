package io.github.brealorg.subshell.media

import android.app.Application
import android.os.Looper
import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.releaseWithoutHanging
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * VIDEOAUDIT01 (code review of video, 2026-11-24), on the real coordinator: videos played outside
 * the feed do not pile up and push the feed's preloads out, and a retry uses the freshest links.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoAudit01CoordinatorTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var coordinator: VideoPlaybackCoordinator
    private lateinit var server: HttpServer
    private val asked = CopyOnWriteArrayList<String>()
    private val owner = Any()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(application)
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            asked += exchange.requestURI.toString()
            // Every link has expired, as Reddit answers a stale signature.
            exchange.sendResponseHeaders(403, -1)
            exchange.close()
        }
        server.start()
        coordinator = testVideoPlaybackCoordinator(application)
    }

    @After
    fun tearDown() {
        coordinator.releaseWithoutHanging()
        shadowOf(Looper.getMainLooper()).idle()
        server.stop(0)
    }

    private fun remote(id: String, signature: String) = VideoMedia(
        mediaId = id,
        sources = listOf(
            VideoMediaSource(
                uri = "http://127.0.0.1:${server.address.port}/$id/DASH_720.mp4?sig=$signature",
                kind = VideoMediaSourceKind.PROGRESSIVE,
                mimeType = MimeTypes.VIDEO_MP4,
            ),
        ),
    )

    private fun local(id: String) = VideoMedia(
        mediaId = id,
        sources = listOf(
            VideoMediaSource(
                uri = "content://media/picked/$id",
                kind = VideoMediaSourceKind.PROGRESSIVE,
                mimeType = MimeTypes.VIDEO_MP4,
            ),
        ),
    )

    private fun pumpUntil(timeoutMs: Long = 20_000L, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!done()) {
            assertTrue("timed out; asked=$asked state=${coordinator.uiState}", System.currentTimeMillis() < deadline)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            Thread.sleep(10)
        }
    }

    // VIDEOAUDIT01_A_VIDEO_OUTSIDE_THE_FEED_IS_NOT_KEPT_FOREVER_V1: post screens and the viewer
    // register their videos outside the feed's ranks.
    @Test
    fun manyVideosOpenedOutsideTheFeedLeaveTheFeedsPreloadsAlone() {
        coordinator.attach(owner, local("t3_open"), muted = true, transitionId = 1L, rank = VIDEO_UNRANKED, playWhenReady = false)
        repeat(30) { index -> coordinator.registerMedia(local("t3_post_$index"), rank = VIDEO_UNRANKED) }

        coordinator.registerMedia(local("t3_feed_0"), rank = 0)
        coordinator.registerMedia(local("t3_feed_1"), rank = 1)

        assertEquals(2, coordinator.preloadSourceCountForTest)
        assertNotNull("the video on screen stays", coordinator.registeredMediaForTest("t3_open"))
        assertNotNull(coordinator.registeredMediaForTest("t3_feed_0"))
        assertNotNull(coordinator.registeredMediaForTest("t3_feed_1"))
        assertTrue(
            "outside-the-feed videos are bounded: ${coordinator.registeredMediaCountForTest}",
            coordinator.registeredMediaCountForTest <= 2 + 4, // VIDEO_MAX_UNRANKED_MEDIA
        )
    }

    // VIDEOAUDIT01_A_RETRY_USES_THE_FRESHEST_LINKS_V1: the feed was read again after the failure
    // (fresh signatures); the reader's retry must ask with those.
    @Test
    fun aRetryAfterTheFeedWasReadAgainAsksWithTheFreshLinks() {
        coordinator.attach(owner, remote("t3_signed", "old"), muted = true, transitionId = 1L, rank = 0, playWhenReady = true)
        pumpUntil { coordinator.uiState.phase == VideoPlaybackPhase.ERROR }

        coordinator.attach(owner, remote("t3_signed", "new"), muted = true, transitionId = 2L, rank = 0, playWhenReady = true)
        coordinator.retry(owner)
        pumpUntil { asked.any { it.endsWith("sig=new") } }

        assertTrue("asked: $asked", asked.any { it.endsWith("sig=new") })
    }
}
