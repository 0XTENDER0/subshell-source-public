package io.github.brealorg.subshell.ui.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.InteractionSide
import io.github.brealorg.subshell.ui.RedditLinkHandlingState
import io.github.brealorg.subshell.ui.RedditLinkHandlingStatus
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.error.ViewportErrorHostState
import io.github.brealorg.subshell.ui.screens.BackupFolderConnector
import io.github.brealorg.subshell.ui.screens.readRedditConfiguration
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** STARTUP02 (code audit of the startup flow, 2026-11-22): the setup flow's fixes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Startup02SetupComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val backupPrefs = application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE)
    private val noFolder = Uri.parse("content://nobody.home/tree/primary%3ABackups")

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(application)
        backupPrefs.edit().clear().commit()
        application.getSharedPreferences(NUDGE_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun tap(text: String) {
        val node = composeRule.onNode(hasText(text) and hasClickAction())
        runCatching { node.performScrollTo() }
        node.performClick()
        composeRule.waitForIdle()
    }

    private fun shows(text: String) =
        composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** A picker that answers at once with [uri], as the folder picker would. */
    private fun pickerAnswering(uri: Uri) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                dispatchResult(requestCode, uri)
            }
        }
    }

    @Test
    fun theLinkPageStaysWhenTheReaderTurnsLinksOnAndNextGoesOnToBackups() {
        var links by mutableStateOf(RedditLinkHandlingState(supported = true, status = RedditLinkHandlingStatus.DISABLED))
        val repository = SettingsBackupRepository(application, "test")
        composeRule.setContent {
            SubshellTheme {
                FirstRunSetupScreen(SubshellState(), repository, links, onOpenRedditLinkSettings = {}, onDismissRedditLinkPrompt = {})
            }
        }
        repeat(3) { tap("Next") }
        assertTrue(shows("Open Reddit links here?"))
        tap("Set up")
        // Back from Android's page with every Reddit address ticked.
        composeRule.runOnIdle { links = RedditLinkHandlingState(supported = true, status = RedditLinkHandlingStatus.ENABLED) }
        composeRule.waitForIdle()

        assertTrue("still on the link page", shows("Open Reddit links here?"))
        assertTrue("its Back is still there", shows("Back"))
        tap("Next")
        assertTrue("Next goes on, not back to Look", shows("Keep your setup safe"))
    }

    @Test
    fun theHandChoiceSurvivesTheAppBeingRebuiltDuringSetup() {
        val repository = SettingsBackupRepository(application, "test")
        var state = SubshellState()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            SubshellTheme {
                FirstRunSetupScreen(state, repository, RedditLinkHandlingState(), onOpenRedditLinkSettings = {}, onDismissRedditLinkPrompt = {})
            }
        }
        tap("Left hand")
        tap("Next")
        // Android ended the process while the reader was away; the state is read back from settings.
        state = SubshellState()
        assertEquals(InteractionSide.RIGHT, state.interactionSide)
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertTrue(shows("How should it look?"))
        assertEquals(InteractionSide.LEFT, state.interactionSide)
    }

    @Test
    fun aFolderThatNeverTookACopyIsNotShownAsChosen() {
        backupPrefs.edit().putString("tree_uri", noFolder.toString()).commit()
        val repository = SettingsBackupRepository(application, "test")
        composeRule.setContent {
            SubshellTheme {
                FirstRunSetupScreen(SubshellState(), repository, RedditLinkHandlingState(), onOpenRedditLinkSettings = {}, onDismissRedditLinkPrompt = {})
            }
        }
        repeat(3) { tap("Next") }
        assertTrue("Choose is offered again", composeRule.onAllNodes(hasText("Choose") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        tap("Next")
        assertTrue(shows("Not chosen"))
    }

    @Test
    fun laterAfterAFolderThatNeverTookACopyStillAsksAgainAWeekLater() {
        backupPrefs.edit().putString("tree_uri", noFolder.toString()).commit()
        var now = 1_000L
        val repository = SettingsBackupRepository(application, "test", { now }, null)
        repository.dismissFolderOnboarding()
        now += 8L * 24L * 60L * 60L * 1_000L
        assertTrue(repository.backupFolderNudgeDue())
    }

    @Test
    fun theSetupHoldsItsButtonsWhileTheFirstCopyIsTriedAndThenSaysItFailed() {
        val release = CountDownLatch(1)
        val repository = SettingsBackupRepository(application, "test", { 1_000L }, null, { release.await(10, TimeUnit.SECONDS) })
        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides pickerAnswering(noFolder)) {
                SubshellTheme {
                    FirstRunSetupScreen(SubshellState(), repository, RedditLinkHandlingState(), onOpenRedditLinkSettings = {}, onDismissRedditLinkPrompt = {})
                }
            }
        }
        repeat(3) { tap("Next") }
        tap("Choose")
        composeRule.waitUntil(5_000) { shows("Copying to the folder") }
        assertTrue("Next waits", composeRule.onAllNodes(hasText("Next") and isNotEnabled()).fetchSemanticsNodes().isNotEmpty())
        assertTrue("Skip waits", composeRule.onAllNodes(hasText("Skip") and isNotEnabled()).fetchSemanticsNodes().isNotEmpty())

        release.countDown()
        composeRule.waitUntil(10_000) { shows("Couldn't use that folder") }
        assertTrue(composeRule.onAllNodes(hasText("Next") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun whatAFolderChoiceFoundIsKeptAcrossARebuild() {
        val repository = SettingsBackupRepository(application, "test")
        val snapshot = repository.saveCurrent(name = "From the tablet", settings = SubshellSettings())
        // Filled as a successful choice would fill it.
        val connector = BackupFolderConnector().apply {
            succeeded = true
            importedSnapshots = 3
            found = snapshot
        }

        val saver = BackupFolderConnector.saver(repository)
        val saved = with(saver) { SaverScope { true }.save(connector) }!!
        val restored = saver.restore(saved)!!

        assertTrue(restored.succeeded)
        assertEquals(3, restored.importedSnapshots)
        assertEquals(snapshot.id, restored.found?.id)
    }

    @Test
    fun aNewInstallIsNudgedAboutSettingsAfterItsSetup() {
        val state = SubshellState()
        assertTrue(state.commentActionOnboardingVisible)
        val prefs = application.getSharedPreferences(NUDGE_PREFERENCES, Context.MODE_PRIVATE)
        composeRule.setContent {
            // As in SubshellApp: the clock before the setup, the nudge after it.
            SettingsReviewNewInstallClock(state, clock = { 5_000L })
            if (!state.commentActionOnboardingVisible) {
                SettingsReviewNudge(state, ViewportErrorHostState(), clock = { 6_000L })
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state.confirmInteractionSide() }
        composeRule.waitForIdle()

        assertFalse("not marked as an old install", prefs.getBoolean("done", false))
        assertEquals(5_000L, prefs.getLong("first_run_at_epoch_ms", -1L))
    }

    @Test
    fun aCancelledConfigurationReadIsNotAFailure() {
        runBlocking {
            try {
                readRedditConfiguration { throw CancellationException("replaced by Retry") }
                fail("the cancellation was folded into a result")
            } catch (expected: CancellationException) {
                assertNotNull(expected)
            }
            assertTrue(readRedditConfiguration { throw IllegalStateException("disk") }.isFailure)
        }
    }
}
