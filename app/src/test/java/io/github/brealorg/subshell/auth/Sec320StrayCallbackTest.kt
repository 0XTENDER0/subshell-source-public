package io.github.brealorg.subshell.auth

import android.content.Intent
import android.net.Uri
import io.github.brealorg.subshell.data.auth.AuthCallbackFailureKind
import io.github.brealorg.subshell.data.auth.AuthCallbackResult
import io.github.brealorg.subshell.data.auth.OAuthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * SEC320_A_STRAY_CALLBACK_LEAVES_THE_APP_ALONE_V1 (#320 adb run, A5): the callback address is
 * exported (the release alias too), and a callback that was not the sign-in's answer still
 * started MainActivity with CLEAR_TOP. That closed an open RedReader login window and left
 * Accounts on "Waiting for Reddit". A callback that answers no waiting sign-in now starts
 * nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sec320StrayCallbackTest {
    @Test
    fun aStrayCallbackStartsNothing() {
        val callback = Robolectric.buildActivity(
            AuthCallbackActivity::class.java,
            Intent(Intent.ACTION_VIEW, Uri.parse("subshell-auth-test://oauth/callback?state=x&code=y")),
        ).setup().get()
        repeat(50) {
            ShadowLooper.idleMainLooper()
            if (callback.isFinishing) return@repeat
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()

        assertTrue(callback.isFinishing)
        assertNull("nothing started over the task", shadowOf(callback).nextStartedActivity)
    }

    @Test
    fun onlyAnAnswerToAWaitingSignInIsHandedOn() {
        assertNull(externalCallbackResultToken(null))
        assertNull(externalCallbackResultToken(AuthCallbackResult.Rejected(AuthCallbackFailureKind.NO_PENDING_AUTHORIZATION)))
        assertNull(externalCallbackResultToken(AuthCallbackResult.Rejected(AuthCallbackFailureKind.STATE_MISMATCH)))
        assertNull(externalCallbackResultToken(AuthCallbackResult.Rejected(AuthCallbackFailureKind.REDIRECT_URI_MISMATCH)))

        assertEquals("accepted", externalCallbackResultToken(AuthCallbackResult.Accepted(OAuthProvider.REDDIT, denied = false)))
        assertEquals("denied", externalCallbackResultToken(AuthCallbackResult.Accepted(OAuthProvider.REDDIT, denied = true)))
        assertEquals(
            "rejected:PENDING_AUTHORIZATION_EXPIRED",
            externalCallbackResultToken(AuthCallbackResult.Rejected(AuthCallbackFailureKind.PENDING_AUTHORIZATION_EXPIRED)),
        )
        assertEquals(
            "rejected:MALFORMED_CALLBACK",
            externalCallbackResultToken(AuthCallbackResult.Rejected(AuthCallbackFailureKind.MALFORMED_CALLBACK)),
        )
    }
}
