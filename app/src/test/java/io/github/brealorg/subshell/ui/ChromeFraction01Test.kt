package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.ui.app.CustomFeedsEntryPoints
import io.github.brealorg.subshell.ui.app.FeedEntryPoints
import io.github.brealorg.subshell.ui.app.RandomCommunityAction
import io.github.brealorg.subshell.ui.app.SubshellDrawer
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CHROMEFRACTION01 and the drawer prefill of NAVAUDIT01 (owner 2026-11-29, "fix it": the two
 * points left open after the navigation review).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ChromeFraction01Test {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // CHROMEFRACTION01_CHROME_PADDING_IS_READ_IN_LAYOUT_V1
    @Test
    fun aSlidingBarLaysOutAgainWithoutComposingAgain() {
        var hidden by mutableFloatStateOf(0f)
        var compositions = 0
        var layouts = 0
        var lastTopPx = -1
        composeRule.setContent {
            SideEffect { compositions += 1 }
            val padding = ChromeFollowingPadding(
                start = 0.dp,
                end = 0.dp,
                top = { visibleChromePadding(100.dp, hidden, minimumPadding = 20.dp) },
                bottom = { 0.dp },
            )
            Box(
                Modifier
                    .padding(padding)
                    .layout { measurable, constraints ->
                        layouts += 1
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
            )
            Box(
                Modifier.layout { measurable, constraints ->
                    lastTopPx = padding.calculateTopPadding().roundToPx()
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
            )
        }
        composeRule.waitForIdle()
        val firstCompositions = compositions
        val firstLayouts = layouts

        for (step in 1..10) {
            composeRule.runOnIdle { hidden = step / 10f }
            composeRule.waitForIdle()
        }

        assertEquals("a slide composes nothing again", firstCompositions, compositions)
        assertTrue("it lays out again", layouts > firstLayouts)
        assertEquals("fully hidden keeps the status bar", with(composeRule.density) { 20.dp.roundToPx() }, lastTopPx)
    }

    // NAVAUDIT01_THE_RANDOM_POOL_FILLS_WHILE_THE_MENU_SHOWS_V1
    @Test
    fun theRandomPoolIsFilledOnlyOnceTheMenuOpens() {
        ensureWorkManagerInitialized(context)
        val account = AccountSessionSummary(
            stableId = "reddit:me",
            username = "me_user",
            source = AccountSessionSource.AUTHENTICATED,
            state = AccountSessionState.CONNECTED,
            providerLabel = "Reddit",
        )
        val state = SubshellState(
            repository = FakeSubshellRepository(),
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        state.updateRandomCommunityPlacement(RandomCommunityPlacement.MENU)
        val prefills = mutableListOf<RandomCommunityKind>()
        val action = RandomCommunityAction(onStart = {}, onPrefill = { kind -> prefills += kind })
        var open by mutableStateOf(false)
        composeRule.setContent {
            SubshellTheme {
                SubshellDrawer(
                    state = state,
                    redditFeed = FeedEntryPoints(),
                    customFeeds = CustomFeedsEntryPoints(),
                    activeCustomFeedPath = null,
                    onSelectFeedSource = {},
                    onOpenCustomFeed = {},
                    onOpenMutedCommunities = {},
                    onEditCommunityMute = {},
                    randomCommunityAction = action,
                    drawerOpen = open,
                    onAction = { it() },
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("a closed menu asks Reddit for nothing", emptyList<RandomCommunityKind>(), prefills)

        composeRule.runOnIdle { open = true }
        composeRule.waitForIdle()
        assertEquals(listOf(RandomCommunityKind.SFW), prefills)
    }
}
