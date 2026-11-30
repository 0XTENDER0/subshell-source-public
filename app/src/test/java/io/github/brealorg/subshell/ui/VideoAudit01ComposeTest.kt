package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.LocalVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.VideoPlaybackCoordinator
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.components.LocalVideoPlayer
import io.github.brealorg.subshell.ui.components.VideoPlayerPresentation
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * VIDEOAUDIT01 (code review of video, 2026-11-24): full-screen gestures and hints, and the feed's
 * motion tracker after a return from the background.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class VideoAudit01ComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val video: Post = SampleData.posts.first().copy(
        id = "t3_videoaudit01",
        kind = PostKind.VIDEO,
        localMediaUri = "content://media/picked/videoaudit01",
        localMediaMimeType = "video/mp4",
        remoteVideoUri = null,
        remoteVideoHlsUri = null,
        remoteVideoFallbackUri = null,
        mediaAsset = null,
        videoWidth = 720,
        videoHeight = 1280,
    )

    private fun showFullscreen(
        state: SubshellState,
        direction: LayoutDirection = LayoutDirection.Ltr,
        released: Boolean = true,
    ): VideoPlaybackCoordinator {
        ensureWorkManagerInitialized(context)
        val coordinator = testVideoPlaybackCoordinator(context).apply { if (released) release() }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalVideoPlaybackCoordinator provides coordinator,
                LocalLayoutDirection provides direction,
            ) {
                LocalVideoPlayer(
                    post = video,
                    state = state,
                    presentation = VideoPlayerPresentation.FULLSCREEN,
                    onExitFullscreen = {},
                )
            }
        }
        frames()
        return coordinator
    }

    private fun frames(count: Int = 30) {
        repeat(count) { composeRule.mainClock.advanceTimeByFrame() }
    }

    private val videoFrame = SemanticsMatcher("video frame") { node ->
        node.config.getOrNull(SemanticsActions.OnClick)?.label in setOf("Hide video controls", "Show video controls")
    }

    // VIDEOAUDIT01_THE_SEEK_HINT_SITS_ON_THE_SIDE_THAT_WAS_TAPPED_V1
    @Test
    fun inRightToLeftTheBackHintSitsOnTheLeftWhereTheReaderTapped() {
        val state = SubshellState(initialVideoDoubleTapSeek = true)
        state.playVideo(video.id)
        showFullscreen(state, direction = LayoutDirection.Rtl)

        composeRule.onNode(videoFrame).performTouchInput {
            click(centerLeft.copy(x = width * 0.2f))
            advanceEventTime(80)
            click(centerLeft.copy(x = width * 0.2f))
        }
        frames(4)

        val hint = composeRule.onNodeWithText("−10 s").getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("hint at ${hint.left}..${hint.right} of ${root.right}", hint.right < root.right / 2)
    }

    // VIDEOAUDIT01_THE_MOTION_EFFECT_FEEDS_THE_CURRENT_TRACKER_V1
    @Test
    fun aReturnFromTheBackgroundStartsTheMotionDistanceAfresh() {
        val state = SubshellState()
        val listState = LazyListState()
        composeRule.setContent {
            ObserveFeedVideoViewport(listState = listState, state = state)
            LazyColumn(state = listState) {
                items(80) { Box(Modifier.fillMaxWidth().height(100.dp)) }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { listState.dispatchRawDelta(600f) }
        composeRule.waitForIdle()
        val beforeBackground = state.feedViewportMotionMetricsForTest.distanceSinceDirectionChangePx
        assertTrue("moved before the background: $beforeBackground", beforeBackground >= 500f)

        val resumesBefore = state.foregroundResumeRequest
        composeRule.runOnIdle {
            state.playVideo("t3_playing")
            state.suspendVideoPlaybackForBackground()
            state.resumeVideoPlaybackAfterForeground()
        }
        composeRule.waitForIdle()
        assertTrue("a foreground resume happened", state.foregroundResumeRequest > resumesBefore)
        composeRule.runOnIdle { listState.dispatchRawDelta(100f) }
        composeRule.waitForIdle()

        val after = state.feedViewportMotionMetricsForTest.distanceSinceDirectionChangePx
        assertTrue("distance after the return counts from the return: $after", after < 300f)
    }
}
