package io.github.brealorg.subshell.backup.sync

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.applock.LocalAppLocked
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.PortableBackupState
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.app.DeviceSyncEffect
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * APPLOCKAUDIT01_THE_FIRST_SYNC_QUESTION_WAITS_FOR_THE_UNLOCK_V1 (code review of the app lock,
 * 2026-11-25): the first-sync question opened over the app lock, and Sync or Not now worked
 * without an unlock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLockAudit01SyncDialogComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun theFirstSyncQuestionWaitsUntilTheAppIsUnlocked() {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val folder = MemoryFolder()
        val repository = SettingsBackupRepository(application, "test", { 2_000L }, folder).also { it.setDeviceSyncEnabled(true) }
        val lists = PortableBackupState(
            settings = SubshellSettings(),
            joinedCommunityIdsByAccount = emptyMap(),
            favoriteCommunityNamesByAccount = emptyMap(),
            favoriteCustomFeedPathsByAccount = emptyMap(),
            hiddenCommunityNamesByAccount = emptyMap(),
            communityMutesByAccount = emptyMap(),
            postComposerDraftsByAccount = emptyMap(),
            moderatorSavedResponses = emptyList(),
            userTagsByAccount = emptyMap(),
        )
        val state = SubshellState()
        state.pendingDeviceSyncPlan = planDeviceSync(folder, "phone", lists, SyncModule.entries.toSet(), 2_000L, null)
        var locked by mutableStateOf(true)

        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalAppLocked provides locked) { DeviceSyncEffect(state, repository) }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sync with your other devices?").assertDoesNotExist()

        composeRule.runOnIdle { locked = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sync with your other devices?").assertExists()
    }
}
