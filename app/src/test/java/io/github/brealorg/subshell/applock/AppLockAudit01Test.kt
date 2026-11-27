package io.github.brealorg.subshell.applock

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.communityposts.CommunityPostNotificationCenter
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * APPLOCKAUDIT01 (code review of the app lock, 2026-11-25): a prompt Android closed asks again,
 * hiding content hides the community notifications already shown, and only a trip that comes back
 * is exempt.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLockAudit01Test {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun lockOff() {
        AppLockSettingsStore.write(context, AppLockSettings())
    }

    // APPLOCKAUDIT01_A_PROMPT_ANDROID_CLOSED_ASKS_AGAIN_V1: Android 11+, Home while the prompt is open.
    @Test
    fun aPromptAndroidClosedWhenTheReaderLeftAsksAgainOnReturn() {
        val gate = AppUnlockPromptGate()
        assertTrue(gate.shouldPrompt(locked = true))

        gate.onStopped() // Home: the prompt is still open
        gate.onPromptFinished(unlocked = false, closedByAndroid = true) // ERROR_CANCELED

        assertTrue(gate.shouldPrompt(locked = true))
    }

    @Test
    fun aPromptTheReaderCancelledStaysClosed() {
        val gate = AppUnlockPromptGate()
        gate.shouldPrompt(locked = true)

        gate.onPromptFinished(unlocked = false, closedByAndroid = false) // Back

        assertFalse(gate.shouldPrompt(locked = true))
    }

    private fun post(id: String) = Post(
        id = "t3_$id",
        community = "secretcommunity",
        author = "someone",
        age = "1m",
        title = "A title nobody else should read",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
        permalink = "/r/secretcommunity/comments/$id/slug/",
    )

    // APPLOCKAUDIT01_HIDING_CONTENT_REDACTS_SHOWN_COMMUNITY_NOTIFICATIONS_V1
    @Test
    fun hidingContentRedactsTheCommunityNotificationsAlreadyShown() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AppLockSettingsStore.write(context, AppLockSettings(enabled = true))
        CommunityPostNotificationCenter.postNewPosts(
            context,
            "reddit:redreader_compatibility:t2_reader",
            "secretcommunity",
            listOf(post("a"), post("b")),
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        val before = manager.activeNotifications.size
        assertTrue(before >= 2)

        AppLockSettingsStore.write(context, AppLockSettings(enabled = true, hideNotificationContent = true))

        val after = manager.activeNotifications
        assertEquals(before, after.size)
        after.forEach { shown ->
            val extras = shown.notification.extras
            val said = listOf("android.title", "android.text", "android.bigText")
                .joinToString(" ") { key -> extras.getCharSequence(key)?.toString().orEmpty() }
            assertFalse(said, said.contains("secretcommunity", ignoreCase = true))
            assertFalse(said, said.contains("nobody else"))
            assertTrue("the tap still opens the post", shown.notification.contentIntent != null || shown.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0)
        }
    }

    // APPLOCKAUDIT01_ONLY_A_TRIP_THAT_COMES_BACK_IS_EXEMPT_V1
    @Test
    fun onlyATripThatComesBackIsExempt() {
        val own = context.packageName
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        val share = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain"), "Share")
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
        val signInWindow = Intent().setComponent(ComponentName(own, "$own.auth.RedReaderCompatibilityLoginActivity"))

        assertFalse(startsAnExemptAppLockTrip(-1, browser, own, authorizationLaunch = false))
        assertFalse(startsAnExemptAppLockTrip(-1, share, own, authorizationLaunch = false))
        assertTrue(startsAnExemptAppLockTrip(7, picker, own, authorizationLaunch = false))
        assertTrue(startsAnExemptAppLockTrip(-1, signInWindow, own, authorizationLaunch = false))
        assertTrue("sign-in in a plain browser", startsAnExemptAppLockTrip(-1, browser, own, authorizationLaunch = true))
    }
}
