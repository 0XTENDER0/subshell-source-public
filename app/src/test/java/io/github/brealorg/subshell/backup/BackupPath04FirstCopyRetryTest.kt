package io.github.brealorg.subshell.backup

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BACKUPPATH04_THE_FIRST_COPY_TO_A_NEW_FOLDER_IS_TRIED_AGAIN_V1 (Pixel 11, 2026-11-22): a Google
 * Drive folder refused the first copy right after it was chosen and took it seconds later.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupPath04FirstCopyRetryTest {
    @Test
    fun choosingAFolderTriesTheFirstCopyAgainBeforeSayingItCannotBeReached() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val slept = mutableListOf<Long>()
        val repository = SettingsBackupRepository(application, "test", { 1_000L }, null, { slept += it })
        // No provider answers this folder, so every try fails, as Drive's first calls did.
        val connection = repository.connectFolder(Uri.parse("content://nobody.home/tree/primary%3ABackups"))
        assertFalse(connection.isProtected)
        assertEquals(FIRST_FOLDER_COPY_RETRY_DELAYS_MS, slept)
    }

    @Test
    fun aFolderThatRefusesTheFirstCallsIsTriedAgainUntilItTakesTheCopy() {
        val slept = mutableListOf<Long>()
        var calls = 0
        val protected = retryFirstFolderCopy(sleep = { slept += it }) { ++calls >= 3 }
        assertTrue(protected)
        assertEquals(3, calls)
        assertEquals(listOf(2_000L, 4_000L), slept)
    }

    @Test
    fun aFolderThatWorksAtOnceIsNotWaitedFor() {
        val slept = mutableListOf<Long>()
        assertTrue(retryFirstFolderCopy(sleep = { slept += it }) { true })
        assertEquals(emptyList<Long>(), slept)
    }

    @Test
    fun aFolderThatNeverWorksIsReportedAfterTheLastTry() {
        val slept = mutableListOf<Long>()
        var calls = 0
        assertFalse(retryFirstFolderCopy(sleep = { slept += it }) { calls++; false })
        assertEquals(4, calls)
        assertEquals(FIRST_FOLDER_COPY_RETRY_DELAYS_MS, slept)
    }
}
