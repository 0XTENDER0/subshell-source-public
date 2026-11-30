package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import androidx.window.core.layout.WindowSizeClass
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import io.github.brealorg.subshell.ui.app.hingeAlignedListPanePx
import io.github.brealorg.subshell.ui.components.rememberRouteTopBarScrollBehavior
import io.github.brealorg.subshell.ui.screens.InboxContextualSelection
import io.github.brealorg.subshell.ui.screens.InboxScreen
import io.github.brealorg.subshell.ui.theme.LocalUiScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** TABLETAUDIT01 (code review of tablets and foldables, 2026-11-29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp")
class TabletAudit01Test {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = AccountSessionSummary(
        stableId = "reddit:test",
        username = "connected-user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )

    private fun text(id: Int) = context.getString(id)
    private fun count(text: String): Int = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun app(mode: TabletLayoutMode): SubshellState {
        ensureWorkManagerInitialized(context)
        SettingsBackupRepository(context, appVersion = "test").dismissFolderOnboarding()
        val state = SubshellState(
            repository = FakeSubshellRepository(),
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        state.updateTabletLayoutMode(mode)
        composeRule.setContent {
            SubshellApp(videoPlaybackCoordinator = testVideoPlaybackCoordinator(context), state = state)
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state.openSecondary(SecondaryDestination.SETTINGS) }
        composeRule.waitForIdle()
        return state
    }

    private fun selectedRow(title: String) = composeRule.onAllNodes(
        hasText(title) and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true),
        useUnmergedTree = false,
    ).fetchSemanticsNodes().size

    // TABLETAUDIT01_SETTINGS_FOLLOWS_THE_TABLET_LAYOUT_V1
    @Test
    fun settingsIsOnePaneWhenTheReaderChoseOnePane() {
        assertTrue(useExpandedSettingsListDetail(expandedWindow = true, tabletLayoutMode = TabletLayoutMode.SPLIT))
        assertFalse(useExpandedSettingsListDetail(expandedWindow = true, tabletLayoutMode = TabletLayoutMode.SINGLE))

        app(TabletLayoutMode.SINGLE)
        val notifications = text(R.string.all_notifications)
        // The root list, and no area picked beside it.
        assertTrue(count(text(R.string.settings_destination_appearance_title)) >= 1)
        assertEquals(0, selectedRow(text(R.string.settings_destination_accounts_title)))
        assertEquals(0, selectedRow(notifications))
    }

    // TABLETAUDIT01_A_FOLD_KEEPS_THE_SETTINGS_AREA_V1
    @Test
    fun aLayoutChangeKeepsTheSettingsAreaTheReaderIsIn() {
        val state = app(TabletLayoutMode.SPLIT)
        val notifications = text(R.string.all_notifications)
        val appearance = text(R.string.settings_destination_appearance_title)
        composeRule.onAllNodes(hasText(notifications) and hasClickAction()).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, selectedRow(notifications))

        // One pane (a fold to the cover screen does the same): still Notifications, not the list.
        composeRule.runOnIdle { state.updateTabletLayoutMode(TabletLayoutMode.SINGLE) }
        composeRule.waitForIdle()
        assertEquals("the area list is not shown", 0, count(appearance))
        assertTrue(count(notifications) >= 1)

        // Two panes again: Notifications is the picked area, not the first one.
        composeRule.runOnIdle { state.updateTabletLayoutMode(TabletLayoutMode.SPLIT) }
        composeRule.waitForIdle()
        assertEquals(1, selectedRow(notifications))
        assertEquals(0, selectedRow(text(R.string.settings_destination_accounts_title)))
    }

    // TABLETAUDIT01_THE_SPLIT_STEERS_CLEAR_OF_THE_HINGE_V1
    @Test
    fun theSplitLinesUpWithASeparatingHinge() {
        // A book-posture fold: an 1800 px row from x = 200, the hinge at 1000-1040.
        val hinge = Rect(1000f, 0f, 1040f, 2000f)
        assertEquals(800f to 40f, hingeAlignedListPanePx(200f, 1800f, listOf(hinge), minPanePx = 500f))
        // No hinge, a hinge outside the row, or one that leaves a pane too narrow: the usual split.
        assertNull(hingeAlignedListPanePx(200f, 1800f, emptyList(), minPanePx = 500f))
        assertNull(hingeAlignedListPanePx(1100f, 900f, listOf(hinge), minPanePx = 500f))
        assertNull(hingeAlignedListPanePx(700f, 1800f, listOf(hinge), minPanePx = 500f))
    }

    // TABLETAUDIT01_ONLY_A_BLOCKED_PICK_SHOWS_THE_BLOCKED_LIST_V1
    @Test
    fun onlyAProfilePickedFromBlockedCarriesTheBlockedOrigin() {
        val state = SubshellState(
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
        )
        state.navigate(MainDestination.YOU)
        state.openUser("blocked_one", fromBlockedList = true)
        assertEquals(SubshellRoute.User(MainDestination.YOU, "blocked_one", fromBlockedList = true), state.currentNavigationRoute)
        // Another pick in the Blocked list keeps the origin; it survives a process restore.
        state.replaceCurrentUserSelection("blocked_two")
        assertEquals(SubshellRoute.User(MainDestination.YOU, "blocked_two", fromBlockedList = true), state.currentNavigationRoute)
        val restored = SubshellState(
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialProcessSnapshotToken = encodeSubshellProcessSnapshot(state.processStateSnapshot()),
        )
        assertEquals(state.currentNavigationRoute, restored.currentNavigationRoute)
        // A u/ link followed from there is a plain profile.
        state.openUser("someone_else")
        assertEquals(SubshellRoute.User(MainDestination.YOU, "someone_else"), state.currentNavigationRoute)
    }

    // TABLETAUDIT01_AN_ALWAYS_SHOWN_BAR_IS_NEVER_LEFT_HIDDEN_V1
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun switchingToAlwaysShowBringsAHiddenBarBack() {
        var behavior by mutableStateOf(ChromeBehavior.HIDE_ON_SCROLL)
        var offset = Float.NaN
        var hide: (() -> Unit)? = null
        composeRule.setContent {
            val scroll = rememberRouteTopBarScrollBehavior(behavior = behavior)
            scroll.behavior.state.heightOffsetLimit = -200f
            hide = { scroll.behavior.state.heightOffset = -200f }
            offset = scroll.behavior.state.heightOffset
        }
        composeRule.runOnIdle { hide!!() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { behavior = ChromeBehavior.ALWAYS_SHOW }
        composeRule.waitForIdle()
        assertEquals(0f, offset, 0.01f)
    }

    // TABLETAUDIT01_THE_WINDOW_CLASS_FOLLOWS_A_FOLD_AT_ANY_UI_SIZE_V1
    @Test
    fun theWindowClassFollowsAResizeWithASmallerUi() {
        val density = context.resources.displayMetrics.density
        var size by mutableStateOf(IntSize((400 * density).toInt(), (900 * density).toInt()))
        val window = object : WindowInfo {
            override val isWindowFocused: Boolean = true
            override val keyboardModifiers: PointerKeyboardModifiers = PointerKeyboardModifiers(0)
            override val containerSize: IntSize get() = size
        }
        var seen: WindowSizeClass? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window, LocalUiScale provides 0.9f) {
                seen = currentUnscaledWindowSizeClass()
            }
        }
        composeRule.waitForIdle()
        assertFalse(seen!!.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND))
        // Unfolded: the same window is now 1 200 dp wide.
        composeRule.runOnIdle { size = IntSize((1200 * density).toInt(), (900 * density).toInt()) }
        composeRule.waitForIdle()
        assertTrue(seen.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND))
    }

    // TABLETAUDIT01_NO_SELECTION_WITHOUT_ITS_ACTIONS_V1
    @Test
    fun aListBesideAPostStartsNoSelection() {
        ensureWorkManagerInitialized(context)
        val state = SubshellState(
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        val items = listOf(
            InboxItem(id = "t1_a", kind = ActivityKind.REPLY, title = "", sender = "alice", age = "1h", preview = "First answer", unread = true),
        )
        var selection: InboxContextualSelection? = null
        var selectionEnabled by mutableStateOf(false)
        composeRule.setContent {
            InboxScreen(
                state = state,
                redditInboxState = RedditInboxUiState(accountStableId = account.stableId, items = items, loaded = true),
                onContextualSelectionChanged = { selection = it },
                activitySelectionEnabled = selectionEnabled,
            )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("First answer", substring = true).onFirst().performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertNull(selection)

        // Where the bar exists the long press still selects.
        composeRule.runOnIdle { selectionEnabled = true }
        composeRule.onAllNodesWithText("First answer", substring = true).onFirst().performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(1, selection?.selectedCount)
    }
}
