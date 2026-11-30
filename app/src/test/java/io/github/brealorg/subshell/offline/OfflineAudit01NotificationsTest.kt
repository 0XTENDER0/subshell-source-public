package io.github.brealorg.subshell.offline

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * OFFLINEAUDIT01 (code review of Save for offline, 2026-11-26): a stopped save leaves no progress
 * behind, and its texts are the app's language.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineAudit01NotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    @Before
    fun allowNotifications() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun ongoing() = manager.activeNotifications.filter { it.notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0 }

    // OFFLINEAUDIT01_A_STOPPED_SAVE_LEAVES_NO_PROGRESS_BEHIND_V1: the network went mid-save.
    @Test
    fun aSaveAndroidStoppedLeavesNoProgressInTheShade() = runBlocking {
        val notifications = OfflineSaveNotifications(context)
        try {
            notifications.clearedIfStopped {
                notifications.progress(12, 50)
                assertEquals(1, ongoing().size)
                throw CancellationException("constraints not met")
            }
            fail("the stop goes on")
        } catch (_: CancellationException) {
        }

        assertTrue(ongoing().isEmpty())
    }

    @Test
    fun aSaveThatFailedSaysSoInsteadOfSavingForever() = runBlocking {
        val notifications = OfflineSaveNotifications(context)
        try {
            notifications.clearedIfStopped {
                notifications.progress(3, 50)
                throw IllegalStateException("database")
            }
            fail("the failure goes on")
        } catch (_: IllegalStateException) {
        }

        assertTrue(ongoing().isEmpty())
        assertEquals(1, manager.activeNotifications.size)
    }

    // OFFLINEAUDIT01_OFFLINE_SAVE_TEXTS_ARE_RESOURCES_V1
    @Test
    @Config(qualifiers = "nb")
    fun theSaveSpeaksTheAppsLanguage() {
        OfflineSaveNotifications(context).progress(3, 50)
        val shown = manager.activeNotifications.single().notification
        assertEquals("Lagrer for frakoblet lesing", shown.extras.getCharSequence("android.title").toString())
        assertEquals("3 av 50 innlegg", shown.extras.getCharSequence("android.text").toString())
        assertEquals("Frakoblet", manager.getNotificationChannel(OFFLINE_SAVE_CHANNEL_ID).name.toString())

        OfflineSaveNotifications(context).finished(OfflineSaveRun(posts = 2, threads = 1, images = 5, feedFailed = false))
        assertEquals(
            "2 innlegg, 1 kommentartråd og 5 bilder er klare for frakoblet lesing.",
            manager.activeNotifications.single().notification.extras.getCharSequence("android.text").toString(),
        )
    }
}
