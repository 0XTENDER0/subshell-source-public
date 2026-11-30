package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.ui.screens.settingsSearchEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #311 (owner 2026-11-22): playback speed is offered in every video, so the
 * Playback speed setting is gone. ISSUE311_PLAYBACK_SPEED_IS_ALWAYS_OFFERED_V1:
 * new backups leave its key out; an older backup that carries it (on or off)
 * restores as before and drops it quietly. The UI side is in Video07ExtrasTest.
 */
class Issue311PlaybackSpeedSettingRetiredTest {
    @Test
    fun aNewBackupHasNoPlaybackSpeedKey() {
        assertTrue(SubshellSettings.VIDEO_SPEED_CONTROLS in SubshellSettings.RETIRED_SETTING_KEYS)
        assertFalse(SubshellSettings.VIDEO_SPEED_CONTROLS in SubshellSettings.storageKeys)
        assertNull(SubshellSettings().toStorageMap()[SubshellSettings.VIDEO_SPEED_CONTROLS])
    }

    @Test
    fun anOlderBackupWithTheSettingOffOrOnRestoresCleanly() {
        listOf("false", "true").forEach { value ->
            val older = SubshellSettings(videoDoubleTapSeek = false).toStorageMap() +
                (SubshellSettings.VIDEO_SPEED_CONTROLS to value)

            val (readable, unread) = SubshellSettings.splitBackupSettingsValues(older)

            assertTrue("nothing set aside as unreadable for $value", unread.isEmpty())
            assertFalse(SubshellSettings.VIDEO_SPEED_CONTROLS in readable)
            assertFalse(SubshellSettings.VIDEO_SPEED_CONTROLS in SubshellSettings.includedStorageKeys(readable))
            assertEquals(false, SubshellSettings.fromStorageMap(readable).videoDoubleTapSeek)
        }
    }

    @Test
    fun settingsSearchNoLongerHasAPlaybackSpeedRow() {
        assertTrue(settingsSearchEntries.none { it.key == "video-speed-controls" })
    }
}
