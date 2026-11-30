package io.github.brealorg.subshell.auth

import android.os.Bundle
import androidx.activity.ComponentActivity
import io.github.brealorg.subshell.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * AUTHAUDIT04_A_RECREATED_WINDOW_DELIVERS_ITS_INTERRUPTED_RESULT_V1: a login
 * window recreated after it handled the callback (rotation or process death
 * while the callback was being stored) used to stay open with Allow blocked
 * and Back doing nothing. It now goes back to the app at once with an
 * "interrupted" result, which the app resolves from the store.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit04InterruptedLoginWindowTest {
    private fun intent() = RedReaderCompatibilityLoginActivity.createIntent(
        context = Robolectric.buildActivity(ComponentActivity::class.java).setup().get(),
        authorizationUrl = AUTHORIZATION_URL,
    )

    @Test
    fun aWindowRecreatedAfterItsCallbackGoesBackWithTheInterruptedResult() {
        val saved = Bundle().apply { putBoolean(CALLBACK_HANDLED_STATE, true) }

        val window = Robolectric.buildActivity(RedReaderCompatibilityLoginActivity::class.java, intent())
            .create(saved)
            .get()

        assertTrue(window.isFinishing)
        val back = shadowOf(window).nextStartedActivity
        assertEquals(MainActivity::class.java.name, back.component?.className)
        assertEquals(
            RedReaderCompatibilityLoginActivity.INTERRUPTED_RESULT_TOKEN,
            back.getStringExtra(AUTH_CALLBACK_RESULT_EXTRA),
        )
    }

    @Test
    fun aWindowRecreatedBeforeItsCallbackStaysOpen() {
        val saved = Bundle().apply { putBoolean(CALLBACK_HANDLED_STATE, false) }

        val window = Robolectric.buildActivity(RedReaderCompatibilityLoginActivity::class.java, intent())
            .create(saved)
            .get()

        assertFalse(window.isFinishing)
        assertNull(shadowOf(window).nextStartedActivity)
    }

    private companion object {
        const val CALLBACK_HANDLED_STATE = "subshell.login.callback_handled"
        const val AUTHORIZATION_URL =
            "https://www.reddit.com/api/v1/authorize.compact?client_id=test&redirect_uri=redreader%3A%2F%2Frr_oauth_redir"
    }
}
