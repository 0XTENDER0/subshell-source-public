package io.github.brealorg.subshell.backup.sync

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.app.syncDevicesOnce
import io.github.brealorg.subshell.ui.screens.DeviceSyncSection
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SYNC02_THE_DEVICE_LIST_IS_READ_AGAIN_AFTER_EVERY_ROUND_V1 (Pixel 11 + Pixel 6, 2026-11-22):
 * with Backup & restore open, the other phone's first file arrived and a sync round applied
 * it, but the screen still said no other device had synced until it was left and reopened.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sync02DeviceListRefreshComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()

    private fun has(text: String) =
        composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aDeviceThatAppearsWhileTheScreenIsOpenIsListedAfterTheNextRound() {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val folder = MemoryFolder()
        val repository = SettingsBackupRepository(application, "test", { 2_000L }, folder)
        repository.setDeviceSyncEnabled(true)
        val state = SubshellState()
        composeRule.setContent { SubshellTheme { DeviceSyncSection(state = state, repository = repository) } }
        composeRule.waitUntil(5_000) { has("No other device has synced") }

        folder.files[syncFileName("tablet")] = encodeSyncFile(SyncFile("tablet", "Test tablet", 1_000, emptyList()))
        composeRule.runOnIdle { runBlocking { syncDevicesOnce(state, repository, "Before syncing") } }

        composeRule.waitUntil(5_000) { has("Test tablet") }
    }

    @Test
    fun notNowOnTheFirstSyncDialogTurnsTheSwitchOffOnTheOpenScreen() {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val repository = SettingsBackupRepository(application, "test", { 2_000L }, MemoryFolder())
        repository.setDeviceSyncEnabled(true)
        val state = SubshellState()
        composeRule.setContent { SubshellTheme { DeviceSyncSection(state = state, repository = repository) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(isToggleable() and isOn()).fetchSemanticsNodes().isNotEmpty() }

        // What the dialog's Not now does.
        composeRule.runOnIdle {
            repository.setDeviceSyncEnabled(false)
            state.deviceSyncRounds += 1
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(isToggleable() and isOff()).fetchSemanticsNodes().isNotEmpty() }
    }
}
