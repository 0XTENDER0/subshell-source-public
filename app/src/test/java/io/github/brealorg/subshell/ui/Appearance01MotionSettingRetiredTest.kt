package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.ui.screens.settingsSearchEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APPEARANCE01_MOTION_FOLLOWS_ANDROID_ONLY_V1 (owner 2026-11-28): the app's Reduce motion switch
 * doubled Android's Remove animations and is gone. New backups leave its key out; an older backup
 * that carries it (on or off) restores as before and drops it quietly; Android's setting alone
 * reduces motion (SettingsReview01Test).
 */
class Appearance01MotionSettingRetiredTest {
    @Test
    fun aNewBackupHasNoReduceMotionKey() {
        assertTrue(SubshellSettings.REDUCE_MOTION in SubshellSettings.RETIRED_SETTING_KEYS)
        assertFalse(SubshellSettings.REDUCE_MOTION in SubshellSettings.storageKeys)
        assertNull(SubshellSettings().toStorageMap()[SubshellSettings.REDUCE_MOTION])
    }

    @Test
    fun anOlderBackupWithTheSettingOffOrOnRestoresCleanly() {
        listOf("false", "true").forEach { value ->
            val older = SubshellSettings(videoDoubleTapSeek = false).toStorageMap() +
                (SubshellSettings.REDUCE_MOTION to value)

            val (readable, unread) = SubshellSettings.splitBackupSettingsValues(older)

            assertTrue("nothing set aside as unreadable for $value", unread.isEmpty())
            assertFalse(SubshellSettings.REDUCE_MOTION in readable)
            assertEquals(false, SubshellSettings.fromStorageMap(readable).videoDoubleTapSeek)
        }
    }

    @Test
    fun theStateFollowsAndroidOnly() {
        val state = SubshellState()
        assertFalse(state.motionReduced)
        state.systemRemovesAnimations = true
        assertTrue(state.motionReduced)
        assertTrue(settingsSearchEntries.none { it.key == "reduced-motion" })
    }
}
