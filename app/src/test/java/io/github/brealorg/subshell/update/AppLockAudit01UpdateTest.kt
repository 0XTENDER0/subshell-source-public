package io.github.brealorg.subshell.update

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.brealorg.subshell.BuildConfig
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * APPLOCKAUDIT01 (code review of the update path, 2026-11-25): a rejected manifest is not "up to
 * date", a finished update leaves no copy, Android's question after a process death is notified,
 * and the update goes on after a recreation on the way back from "Install unknown apps".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLockAudit01UpdateTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = composeRule.activity.applicationContext

    private val release = UpdateManifestRelease(
        schemaVersion = 1,
        channel = "beta",
        versionCode = BuildConfig.VERSION_CODE + 1,
        versionName = "9.99",
        publishedAt = "2026-11-13T00:00:00Z",
        releaseUrl = "https://github.com/brealorg/subshell/releases/tag/v9.99",
        apkSha256 = "a".repeat(64),
        headline = "A release",
        highlights = listOf("One"),
    )

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        UpdateInstallCoordinator.resetForTest()
    }

    @After
    fun tearDown() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        File(context.noBackupFilesDir, "update").listFiles()?.forEach { it.delete() }
        UpdateInstallCoordinator.resetForTest()
        context.getSharedPreferences(UpdateStateStore.PREFERENCES_NAME, 0).edit().clear().commit()
    }

    // APPLOCKAUDIT01_A_REJECTED_MANIFEST_IS_NOT_UP_TO_DATE_V1
    @Test
    fun aRejectedManifestIsNotUpToDate() = runBlocking {
        val rejected = object : UpdateManifestSource {
            override suspend fun fetch() = UpdateManifestFetch.Completed(release = null)
        }
        val outcome = UpdateCheckCoordinator.checkOutcome(context, force = true, client = rejected, enabled = true)

        assertEquals(UpdateCheckOutcome.UNUSABLE, outcome)
        assertEquals(UPDATES_CHECK_UNUSABLE, updatesCheckMessage(outcome, available = null))
        assertEquals(UPDATES_UP_TO_DATE, updatesCheckMessage(UpdateCheckOutcome.CHECKED, available = null))
        assertEquals(UPDATES_CHECK_FAILED, updatesCheckMessage(UpdateCheckOutcome.FAILED, available = null))
    }

    @Test
    fun checkNowSaysTheInformationCouldNotBeRead() {
        composeRule.setContent {
            SubshellTheme { UpdatesScreen(onBack = {}, runtimeEnabled = true, checkNow = { UpdateCheckOutcome.UNUSABLE }) }
        }
        composeRule.onNodeWithText("Check now").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("The update information couldn't be read. Try again later.").assertExists()
        composeRule.onNodeWithText("You have the latest version.").assertDoesNotExist()
    }

    // APPLOCKAUDIT01_A_FINISHED_UPDATE_LEAVES_NO_COPY_V1
    @Test
    fun theNewVersionRemovesTheCopyItWasInstalledFrom() {
        val kept = File(File(context.noBackupFilesDir, "update").apply { mkdirs() }, "update-9.99.apk")
        kept.writeBytes(ByteArray(16))

        UpdatePackageReplacedReceiver().handle(
            context,
            Intent(Intent.ACTION_MY_PACKAGE_REPLACED),
            // Off: the copy goes in every build, and no periodic check is left for other tests.
            runtimeEnabled = false,
            versionCode = BuildConfig.VERSION_CODE,
        )

        assertFalse(kept.exists())
    }

    // APPLOCKAUDIT01_A_CONFIRMATION_AFTER_A_PROCESS_DEATH_IS_NOTIFIED_V1: the process that started
    // the install is gone; Android starts a new one for the answer.
    @Test
    fun androidsQuestionAfterAProcessDeathIsNotified() {
        shadowOf(composeRule.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val question = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("com.android.packageinstaller")

        UpdateInstallResultReceiver().onReceive(
            context,
            Intent()
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(PackageInstaller.EXTRA_SESSION_ID, 12)
                .putExtra(Intent.EXTRA_INTENT, question),
        )

        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications
        assertTrue(shown.any { it.notification.extras.getCharSequence("android.title")?.toString() == "Finish the subshell update" })
    }

    // APPLOCKAUDIT01_THE_UPDATE_GOES_ON_AFTER_A_RECREATION_V1
    @Test
    fun theUpdateGoesOnAfterARecreationOnTheWayBack() {
        // A checked copy kept from an earlier try: the update goes on without the network.
        val bytes = ByteArray(32) { it.toByte() }
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val kept = release.copy(apkSha256 = sha)
        File(File(context.noBackupFilesDir, "update").apply { mkdirs() }, "update-${kept.versionName}.apk").writeBytes(bytes)
        UpdateStateStore(context).saveAvailableRelease(kept)
        val packageManager = shadowOf(context.packageManager)
        packageManager.setCanRequestPackageInstalls(false)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            SubshellTheme { UpdatesScreen(onBack = {}, runtimeEnabled = true) }
        }
        composeRule.onNodeWithText("Update").performScrollTo().performClick()
        composeRule.onNodeWithText("Open Android settings").performClick()
        composeRule.waitForIdle()

        packageManager.setCanRequestPackageInstalls(true)
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertNotEquals(UpdateInstallState.Idle, UpdateInstallCoordinator.state.value)
        composeRule.waitUntil(5_000) { UpdateInstallCoordinator.state.value !is UpdateInstallState.Downloading }
    }
}
