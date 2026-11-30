package io.github.brealorg.subshell.widget

import android.app.Application
import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.applock.AppLockSettings
import io.github.brealorg.subshell.applock.AppLockSettingsStore
import io.github.brealorg.subshell.data.cache.CachePayloadSeal
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager

/**
 * APPLOCKAUDIT01_THE_WIDGET_SETUP_ASKS_FOR_THE_UNLOCK_V1 (code review of the app lock, 2026-11-25):
 * the launcher starts the Posts widget's setup from the home screen, and it listed the joined
 * communities with the app lock on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AppLockAudit01WidgetSetupTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sealBefore = CachePayloadSeal.production
    private val widgetId = 41

    @Before
    fun setUp() {
        CachePayloadSeal.production = { CipherCachePayloadSeal(SoftwareAesCipher(keyByte = 1)) }
        ensureWorkManagerInitialized(context)
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(
            widgetId,
            AppWidgetProviderInfo().apply { provider = ComponentName(context, PostsWidgetReceiver::class.java) },
        )
    }

    @After
    fun tearDown() {
        AppLockSettingsStore.write(context, AppLockSettings())
        CachePayloadSeal.production = sealBefore
    }

    private fun screenLock(on: Boolean) {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(on)
        Shadow.extract<ShadowBiometricManager>(context.getSystemService(BiometricManager::class.java)).apply {
            setCanAuthenticate(on)
            setAuthenticatorType(
                if (on) BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL else 0,
            )
        }
    }

    private fun openSetup(): ActivityScenario<PostsWidgetConfigureActivity> =
        ActivityScenario.launch(
            Intent(context, PostsWidgetConfigureActivity::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
        )

    @Test
    fun withTheAppLockOnTheCommunitiesWaitForTheUnlock() {
        screenLock(on = true)
        AppLockSettingsStore.write(context, AppLockSettings(enabled = true))

        openSetup().use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Show posts from").assertDoesNotExist()
        }
    }

    @Test
    fun withTheAppLockOffThePickerOpens() {
        screenLock(on = true)

        openSetup().use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Show posts from").assertExists()
        }
    }

    @Test
    fun withoutAScreenLockTheLockCannotBeEnforcedAndThePickerOpens() {
        screenLock(on = false)
        AppLockSettingsStore.write(context, AppLockSettings(enabled = true))

        openSetup().use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Show posts from").assertExists()
        }
    }
}
