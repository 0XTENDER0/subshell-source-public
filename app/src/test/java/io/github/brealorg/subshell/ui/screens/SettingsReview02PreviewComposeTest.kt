package io.github.brealorg.subshell.ui.screens

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import io.github.brealorg.subshell.ui.FullscreenCaptionMode
import io.github.brealorg.subshell.ui.MediaCaptionMode
import io.github.brealorg.subshell.ui.VideoAutoplay
import io.github.brealorg.subshell.ui.VideoTimelineSize
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SETTINGSREVIEW02_EACH_PAGE_PREVIEWS_ITS_OWN_ROWS_V1 (owner 2026-11-29, review finding 7). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SettingsReview02PreviewComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(focus: MediaPreviewFocus) {
        composeRule.setContent {
            SubshellTheme {
                MediaSettingsPreview(
                    focus = focus,
                    sensitiveMediaPreviewMode = null,
                    videoAutoplay = VideoAutoplay.ALWAYS,
                    startVideosMuted = true,
                    videoTimelineSize = VideoTimelineSize.entries.first(),
                    mediaCaptionMode = MediaCaptionMode.OVERLAY,
                    fullscreenCaptionMode = FullscreenCaptionMode.ALWAYS_VISIBLE,
                    mediaLabelsVisible = true,
                    landscapeVideoGesturesEnabled = true,
                    landscapeBrightnessGestureEnabled = true,
                    landscapeVolumeGestureEnabled = true,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun count(text: String) = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun mediaPreviewsCaptionsAndLabelsNotTheVideoGestures() {
        render(MediaPreviewFocus.MEDIA)
        assertEquals(1, count("Evening light over the fjord"))
        assertEquals(1, count("Video"))
        assertEquals(0, count("Brightness"))
        assertEquals(0, count("Volume"))
    }

    @Test
    fun videoPreviewsTheGesturesNotTheGalleryCaptions() {
        render(MediaPreviewFocus.VIDEO)
        assertEquals(1, count("Brightness"))
        assertEquals(1, count("Volume"))
        assertEquals(0, count("Evening light over the fjord"))
        assertEquals(0, count("Video"))
    }
}
