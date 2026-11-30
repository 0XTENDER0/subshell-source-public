package io.github.brealorg.subshell

import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.applock.AppLockSettings
import io.github.brealorg.subshell.applock.AppLockSettingsStore
import io.github.brealorg.subshell.applock.AppLockViewModel
import io.github.brealorg.subshell.auth.AuthRuntimePreparation
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.shortcuts.LAUNCHER_SHORTCUT_ACTION
import io.github.brealorg.subshell.shortcuts.LAUNCHER_SHORTCUT_KIND_EXTRA
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import org.robolectric.shadows.ShadowLooper

/**
 * SEC320_NOTHING_FROM_OUTSIDE_RUNS_UNDER_THE_LOCK_V1 (#320 adb run, L1/L2) on the real
 * MainActivity: with the app lock on, an intent from outside is left untouched while the lock
 * shows and is handled once the reader unlocks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Sec320LockGateActivityTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(application)
        AuthRuntimePreparation.clearForTests()
        runBlocking { runCatching { AuthRuntimePreparation.prepare(application).await() } }
        AppLockSettingsStore.write(application, AppLockSettings(enabled = true, delayMinutes = 0))
        shadowOf(application.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Shadow.extract<ShadowBiometricManager>(application.getSystemService(BiometricManager::class.java)).apply {
            setCanAuthenticate(true)
            setAuthenticatorType(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        }
    }

    @After
    fun tearDown() {
        AuthRuntimePreparation.clearForTests()
        AppLockSettingsStore.write(application, AppLockSettings(enabled = false, delayMinutes = 0))
    }

    private fun shortcutIntent() = Intent(application, MainActivity::class.java)
        .setAction(LAUNCHER_SHORTCUT_ACTION)
        .putExtra(LAUNCHER_SHORTCUT_KIND_EXTRA, "inbox")

    @Test
    fun aLaunchIntentWaitsUnderTheLockAndRunsAfterTheUnlock() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, shortcutIntent()).setup()
        ShadowLooper.idleMainLooper()
        val activity = controller.get()

        assertEquals("untouched while locked", "inbox", activity.intent.getStringExtra(LAUNCHER_SHORTCUT_KIND_EXTRA))

        ViewModelProvider(activity)[AppLockViewModel::class.java].controller(activity).unlock()
        ShadowLooper.idleMainLooper()

        assertNull("handled after the unlock", activity.intent.getStringExtra(LAUNCHER_SHORTCUT_KIND_EXTRA))
        controller.destroy()
    }
}
