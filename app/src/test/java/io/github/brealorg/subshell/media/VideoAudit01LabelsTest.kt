package io.github.brealorg.subshell.media

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * VIDEOAUDIT01_PLAYBACK_LABELS_COME_FROM_RESOURCES_V1 (code review of video, 2026-11-24): the
 * picture-in-picture Play/Pause (read by TalkBack) and the speed list's "Normal" follow the app's
 * language. ("Normal" reads the same in nb, so only its resource is checked.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "nb")
class VideoAudit01LabelsTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test
    fun thePictureInPicturePlayButtonIsReadInTheAppsLanguage() {
        assertEquals("Spill av", pictureInPicturePlayPauseLabel(playing = false, resources = resources))
        assertEquals(resources.getString(R.string.comp_pip_pause), pictureInPicturePlayPauseLabel(playing = true, resources = resources))
    }

    @Test
    fun normalSpeedIsReadFromTheResources() {
        assertEquals(resources.getString(R.string.comp_speed_normal), videoSpeedLabel(1f, resources))
        assertEquals("1.5×", videoSpeedLabel(1.5f, resources))
    }
}
