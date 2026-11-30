package io.github.brealorg.subshell.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.data.reading.ReadingStats
import io.github.brealorg.subshell.data.reading.ReadingStatsStore
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.MessageBubble
import io.github.brealorg.subshell.share.ShareImportViewModel
import io.github.brealorg.subshell.share.sharedMediaDirectory
import io.github.brealorg.subshell.ui.app.settingsRootAreaOf
import io.github.brealorg.subshell.ui.screens.ContentFilterEntryChips
import io.github.brealorg.subshell.ui.screens.ContentFilterEntryView
import io.github.brealorg.subshell.ui.screens.ReadingStatsPanel
import io.github.brealorg.subshell.ui.screens.SettingsDestination
import io.github.brealorg.subshell.ui.screens.SettingsScreen
import io.github.brealorg.subshell.ui.screens.conversationDayLabel
import io.github.brealorg.subshell.ui.screens.settingsRootDestinationsFor
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** PRERELEASE01 (review of everything since 1.0.9 before 1.0.10, 2026-11-29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class PreRelease01Test {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun tearDown() {
        ReadingStats.installForTest(null)
    }

    private fun text(id: Int) = context.getString(id)
    private fun shown(text: String) = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    // PRERELEASE01_A_KEPT_PAGE_ONLY_SEEDS_THE_SCREEN_V1
    @Test
    fun aKeptPageStartsTheScreenOnceAndALaterRequestWins() {
        ensureWorkManagerInitialized(context)
        val state = SubshellState(initialInteractionSideConfigured = true)
        val repository = SettingsBackupRepository(context, "test")
        var requested by mutableStateOf(SettingsDestination.ROOT.name)
        composeRule.setContent {
            SubshellTheme {
                SettingsScreen(
                    state = state,
                    backupRepository = repository,
                    onBack = {},
                    initialDestinationName = requested,
                    onInitialDestinationConsumed = { requested = SettingsDestination.ROOT.name },
                    restoredDestinationName = SettingsDestination.NAVIGATION.name,
                )
            }
        }
        composeRule.waitForIdle()
        val navigation = text(R.string.settings_destination_navigation_gestures_title)
        val accounts = text(R.string.settings_destination_accounts_title)
        assertTrue("starts on the kept page", shown(navigation) >= 1)
        assertEquals(
            "not on the list of areas",
            0,
            shown(text(R.string.settings_destination_controls_side_menu_navigation_bars_and_description)),
        )

        // Manage accounts (a request) opens Accounts; once used up, the screen stays there.
        composeRule.runOnIdle { requested = SettingsDestination.ACCOUNTS.name }
        composeRule.waitForIdle()
        assertTrue(shown(accounts) >= 1)
        assertEquals(0, shown(navigation))
    }

    // PRERELEASE01_THE_LIST_MARKS_THE_AREA_OF_A_SUB_PAGE_V1
    @Test
    fun aSubPageMarksTheAreaThatHoldsIt() {
        val roots = settingsRootDestinationsFor(debug = false)
        assertEquals(SettingsDestination.MEDIA.name, settingsRootAreaOf(SettingsDestination.VIDEO.name, roots))
        assertEquals(SettingsDestination.MEDIA.name, settingsRootAreaOf(SettingsDestination.MEDIA.name, roots))
    }

    // PRERELEASE01_DIAGNOSTICS_FROM_HELP_RETURNS_TO_HELP_V1
    @Test
    fun diagnosticsOpenedFromHelpReturnsToHelp() {
        ensureWorkManagerInitialized(context)
        val state = SubshellState(initialInteractionSideConfigured = true)
        state.openSecondary(SecondaryDestination.HELP)
        state.settingsPageLeavesOnBack = SettingsDestination.DIAGNOSTICS.name
        state.openSecondaryOverCurrent(SecondaryDestination.SETTINGS)
        var left = false
        val repository = SettingsBackupRepository(context, "test")
        composeRule.setContent {
            SubshellTheme {
                SettingsScreen(
                    state = state,
                    backupRepository = repository,
                    onBack = { left = true; state.closeSecondary() },
                    initialDestinationName = SettingsDestination.DIAGNOSTICS.name,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(text(R.string.all_back)).performClick()
        composeRule.waitForIdle()
        assertTrue("Back leaves Settings", left)
        assertEquals(
            SecondaryDestination.HELP,
            (state.currentNavigationRoute as SubshellRoute.Secondary).secondaryDestination,
        )
    }

    // PRERELEASE01_UNREADABLE_COUNTS_CAN_BE_CLEARED_V1
    @Test
    fun unreadableCountsStillOfferClearAndTurnOff() {
        ensureWorkManagerInitialized(context)
        val directory = Files.createTempDirectory("prerelease01").toFile()
        val state = SubshellState(initialInteractionSideConfigured = true)
        ReadingStatsStore(directory, today = { 20_000L }, sealOf = { CipherCachePayloadSeal(SoftwareAesCipher(1)) }).apply {
            load()
            setEnabled(true)
            record(state.activeAccountId, "kotlin", opens = 1, seconds = 60)
        }
        val later = ReadingStatsStore(directory, today = { 20_030L }, sealOf = { CipherCachePayloadSeal(SoftwareAesCipher(2)) })
        later.load()
        ReadingStats.installForTest(later)
        composeRule.setContent { SubshellTheme { ReadingStatsPanel(state) } }
        composeRule.waitUntil(5_000) { shown(text(R.string.reading_counts_could_not_be_read)) == 1 }
        assertEquals(1, shown(text(R.string.scr_clear)))
        assertEquals(1, shown(text(R.string.scr_turn_off)))
    }

    // PRERELEASE01_ONLY_THE_CROSS_REMOVES_A_FILTER_V1
    @Test
    fun aTapOnTheChipKeepsTheFilterAndTheCrossRemovesIt() {
        val removed = mutableListOf<String>()
        val entry = ContentFilterEntryView(value = "spoiler", community = null)
        composeRule.setContent {
            SubshellTheme { ContentFilterEntryChips(listOf(entry)) { removed += it.value } }
        }
        // The chip's own click (Robolectric gives text almost no width, so a finger tap there
        // lands inside the cross's expanded touch target).
        composeRule.onNode(hasText("spoiler") and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), removed)
        composeRule.onNodeWithContentDescription(context.getString(R.string.scr_remove, "spoiler")).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("spoiler"), removed)
    }

    // PRERELEASE01_A_CANCELLED_SHARE_LEAVES_NO_COPIES_V1
    @Test
    fun aCancelledShareRemovesWhatItCopied() {
        val directory = sharedMediaDirectory(context).apply { mkdirs() }
        val copied = File(directory, "slow-photo.png")
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val viewModel = ShareImportViewModel(
            readShare = { _, intent ->
                if (intent.getStringExtra("which") == "photos") {
                    copied.writeText("p")
                    started.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    done.countDown()
                    SharedPostContent(
                        type = ComposerPostType.MEDIA,
                        media = listOf(
                            ComposerMediaAttachment(
                                "content://${context.packageName}.files/shared_into_subshell/slow-photo.png",
                                "image/png",
                                ComposerMediaKind.IMAGE,
                            ),
                        ),
                    )
                } else {
                    SharedPostContent(type = ComposerPostType.LINK, linkUrl = "https://example.org/")
                }
            },
        )
        viewModel.read(context, Intent(Intent.ACTION_SEND).putExtra("which", "photos"), requestId = 1L)
        started.await(5, TimeUnit.SECONDS)
        viewModel.read(context, Intent(Intent.ACTION_SEND).putExtra("which", "link"), requestId = 2L)
        release.countDown()
        done.await(5, TimeUnit.SECONDS)
        val until = System.currentTimeMillis() + 5_000
        while ((copied.exists() || viewModel.launch == null) && System.currentTimeMillis() < until) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertFalse("the cancelled share's copy is gone", copied.exists())
        assertEquals(2L, viewModel.launch?.requestId)
    }

    // PRERELEASE01_THE_DAY_DIVIDER_READS_ITS_AGE_IN_THE_APPS_LANGUAGE_V1
    @Config(qualifiers = "nb-w411dp-h891dp")
    @Test
    fun aDayDividerWithoutATimeReadsTheAppsLanguage() {
        val message = MessageBubble(id = "m1", sender = "someone", age = "5d", body = "hei")
        val label = conversationDayLabel(message, todayLabel = "I dag", yesterdayLabel = "I går")
        assertEquals("5 d", shortAgeText(label, context.resources))
    }
}
