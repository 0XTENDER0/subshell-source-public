package io.github.brealorg.subshell.backup

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.screens.BackupRestoreScreen
import io.github.brealorg.subshell.ui.screens.FoundBackupDialog
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BACKUPPATH01-03 (owner 2026-11-21): "Later" on the backup folder question is asked once
 * more a week later; the question names synced folders; a backup from another phone found
 * in the chosen folder can be reviewed at once, and nothing is restored without Restore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class BackupPath01To03Test {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val day = 24L * 60L * 60L * 1_000L

    private fun freshRepository(now: Long) = SettingsBackupRepository(application, appVersion = "test", now = { now })

    private fun clearPreferences() {
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    // BACKUPPATH01_ONE_MORE_ASK_A_WEEK_AFTER_LATER_V1
    @Test
    fun theNudgeDecision() {
        assertFalse(backupFolderNudgeDue(false, false, laterAtEpochMillis = null, nowEpochMillis = 100 * day))
        assertFalse(backupFolderNudgeDue(false, false, laterAtEpochMillis = 0L, nowEpochMillis = 6 * day))
        assertTrue(backupFolderNudgeDue(false, false, laterAtEpochMillis = 0L, nowEpochMillis = 7 * day))
        assertFalse(backupFolderNudgeDue(true, false, laterAtEpochMillis = 0L, nowEpochMillis = 7 * day))
        assertFalse(backupFolderNudgeDue(false, true, laterAtEpochMillis = 0L, nowEpochMillis = 7 * day))
    }

    @Test
    fun laterStartsTheWeekAndTheNudgeComesOnce() {
        clearPreferences()
        val start = 1_000 * day
        freshRepository(start).dismissFolderOnboarding()
        assertFalse(freshRepository(start + 6 * day).backupFolderNudgeDue())
        // A second Later does not restart the week.
        freshRepository(start + 3 * day).dismissFolderOnboarding()
        val due = freshRepository(start + 7 * day)
        assertTrue(due.backupFolderNudgeDue())
        due.markBackupFolderNudgeShown()
        assertFalse(freshRepository(start + 30 * day).backupFolderNudgeDue())
    }

    // BACKUPPATH03_A_FOUND_BACKUP_CAN_BE_RESTORED_AT_ONCE_V1
    @Test
    fun theFoundBackupIsTheNewestFromAnotherPhone() {
        fun snapshot(id: String, device: String, at: Long) = SettingsSnapshot(
            id = id, name = id, createdAtEpochMillis = at, appVersion = "t",
            kind = SnapshotKind.MANUAL, deviceId = device, settings = SubshellSettings(),
        )
        val found = newestFromAnotherDevice(
            listOf(snapshot("old", "pixel6", 1), snapshot("mine", "here", 9), snapshot("new", "pixel6", 5)),
            thisDeviceId = "here",
        )
        assertEquals("new", found?.id)
        assertNull(newestFromAnotherDevice(listOf(snapshot("mine", "here", 9)), thisDeviceId = "here"))
    }

    @Test
    fun theFoundBackupDialogSaysWhatItFoundAndReviewIsTheOnlyWayOn() {
        clearPreferences()
        val saved = freshRepository(System.currentTimeMillis()).saveCurrent(name = "Old phone", settings = SubshellSettings())
        var reviewed = 0
        composeRule.setContent {
            SubshellTheme { FoundBackupDialog(snapshot = saved, onReview = { reviewed += 1 }, onNotNow = {}) }
        }
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithText("Old phone", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Review and restore").performClick()
        assertEquals(1, reviewed)
    }

    @Test
    fun reviewOpensThatBackupsPreviewAndNothingElse() {
        ensureWorkManagerInitialized(application)
        clearPreferences()
        val repository = freshRepository(System.currentTimeMillis())
        val wanted = repository.saveCurrent(name = "Old phone", settings = SubshellSettings())
        val state = SubshellState()
        state.pendingBackupRestoreId = wanted.id
        composeRule.setContent {
            SubshellTheme { BackupRestoreScreen(state = state, repository = repository, onBack = {}) }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Restore Old phone?").fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(state.pendingBackupRestoreId)
    }
}
