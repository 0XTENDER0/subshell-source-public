package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.VideoPlaybackCoordinator
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick
import io.github.brealorg.subshell.ui.app.CommunityEntryPoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE211_RANDOM_NSFW_COMMUNITY_V1 (#211) / ISSUE319 (#319): "Random
 * community" shows only at the placement the reader chose (owner: a choice in
 * Settings), "Random NSFW community" beside it only while NSFW is shown, and
 * each opens the community it is given.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Issue211RandomNsfwCommunityComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val account = AccountSessionSummary(
        stableId = "reddit:test",
        username = "connected-user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )

    @Test
    fun theMenuOffersItOnlyWithBothSettingsAndOpensThePick() {
        val state = SubshellState(
            // ISSUE271: an install that has chosen its side shows Home, not the setup flow.
            initialInteractionSideConfigured = true,
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
        )
        val picks = mutableListOf<String>()
        val context = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(context)
        composeRule.setContent {
            SubshellApp(
                videoPlaybackCoordinator = testVideoPlaybackCoordinator(context),
                state = state,
                redditCommunity = CommunityEntryPoints(
                    randomCommunity = { accountId, kind, _ ->
                        picks += "$accountId $kind"
                        RandomCommunityPick.Found(if (kind == RandomCommunityKind.NSFW) "nsfwexample" else "plainexample")
                    },
                ),
            )
        }
        state.requestDrawer()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Random NSFW community").fetchSemanticsNodes().isEmpty())

        state.updateRandomCommunityPlacement(RandomCommunityPlacement.MENU)
        composeRule.waitForIdle()
        assertTrue("hidden while NSFW is off", composeRule.onAllNodesWithText("Random NSFW community").fetchSemanticsNodes().isEmpty())
        // ISSUE319: "Random community" is there without NSFW.
        composeRule.onNodeWithText("Random community").performClick()
        composeRule.waitForIdle()
        assertEquals("plainexample", state.selectedSubreddit)

        // The menu opens only outside a community (AppEffectsBridge), so go back first.
        state.navigateBack()
        state.updateShowNsfwPosts(true)
        state.requestDrawer()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Random NSFW community").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("reddit:test SFW", "reddit:test NSFW"), picks)
        assertEquals("nsfwexample", state.selectedSubreddit)
    }

    // ISSUE263_NO_NSFW_COMMUNITY_OFFERED_IS_NOT_A_FAILURE_V1 (#263): when
    // Reddit offers no NSFW community the notice says so and does not ask
    // the reader to try again; a failed read still does.
    @Test
    fun noneOfferedSaysRedditOfferedNoneAndAFailureAsksToTryAgain() {
        val state = SubshellState(
            // ISSUE271: an install that has chosen its side shows Home, not the setup flow.
            initialInteractionSideConfigured = true,
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
        )
        var answer: RandomCommunityPick = RandomCommunityPick.NoneOffered(communitiesRead = 25)
        val context = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(context)
        composeRule.setContent {
            SubshellApp(
                videoPlaybackCoordinator = testVideoPlaybackCoordinator(context),
                state = state,
                redditCommunity = CommunityEntryPoints(randomCommunity = { _, _, _ -> answer }),
            )
        }
        state.updateRandomCommunityPlacement(RandomCommunityPlacement.MENU)
        state.updateShowNsfwPosts(true)
        state.requestDrawer()
        composeRule.waitForIdle()
        val before = state.selectedSubreddit
        composeRule.onNodeWithText("Random NSFW community").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Reddit offered no NSFW communities").assertExists()
        composeRule.onNodeWithText("trying again won't change that", substring = true).assertExists()
        assertTrue(composeRule.onAllNodesWithText("Try again in a moment", substring = true).fetchSemanticsNodes().isEmpty())
        assertEquals(before, state.selectedSubreddit)

        answer = RandomCommunityPick.Failed
        state.requestDrawer()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Random NSFW community").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Couldn't find an NSFW community").assertExists()
        composeRule.onNodeWithText("Couldn't reach Reddit. Try again in a moment.").assertExists()
        assertTrue(composeRule.onAllNodesWithText("Reddit offered no NSFW communities").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun eachPlacementShowsOnlyThere() {
        val state = SubshellState(
            // ISSUE271: an install that has chosen its side shows Home, not the setup flow.
            initialInteractionSideConfigured = true,
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
        )
        state.updateShowNsfwPosts(true)
        assertTrue(RandomCommunityPlacement.entries.none { state.offersRandomNsfwCommunity(it) })
        assertTrue(RandomCommunityPlacement.entries.none { state.offersRandomCommunity(it) })
        state.updateRandomCommunityPlacement(RandomCommunityPlacement.SEARCH)
        assertEquals(
            listOf(RandomCommunityPlacement.SEARCH),
            RandomCommunityPlacement.entries.filter { state.offersRandomNsfwCommunity(it) },
        )
        state.updateRandomCommunityPlacement(RandomCommunityPlacement.COMMUNITIES)
        assertEquals(
            listOf(RandomCommunityPlacement.COMMUNITIES),
            RandomCommunityPlacement.entries.filter { state.offersRandomNsfwCommunity(it) },
        )
        state.updateShowNsfwPosts(false)
        assertTrue(RandomCommunityPlacement.entries.none { state.offersRandomNsfwCommunity(it) })
        // ISSUE319: "Random community" stays where it was placed.
        assertEquals(
            listOf(RandomCommunityPlacement.COMMUNITIES),
            RandomCommunityPlacement.entries.filter { state.offersRandomCommunity(it) },
        )
    }

    // ISSUE319_ANOTHER_ONE_REPLACES_THE_RANDOM_COMMUNITY_V1: "Another one" draws the
    // same kind in place of the community Random opened, and Back goes to where
    // the reader started.
    @Test
    fun anotherOneDrawsTheSameKindAndBackReturnsToTheStart() {
        val state = SubshellState(
            initialInteractionSideConfigured = true,
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
        )
        val names = ArrayDeque(listOf("firstpick", "secondpick", "thirdpick"))
        val kinds = mutableListOf<RandomCommunityKind>()
        val context = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(context)
        composeRule.setContent {
            SubshellApp(
                videoPlaybackCoordinator = testVideoPlaybackCoordinator(context),
                state = state,
                redditCommunity = CommunityEntryPoints(
                    randomCommunity = { _, kind, _ ->
                        kinds += kind
                        RandomCommunityPick.Found(names.removeFirst())
                    },
                ),
            )
        }
        state.updateRandomCommunityPlacement(RandomCommunityPlacement.MENU)
        state.updateShowNsfwPosts(true)
        val start = state.selectedSubreddit
        state.requestDrawer()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Random NSFW community").performClick()
        composeRule.waitForIdle()
        assertEquals("firstpick", state.selectedSubreddit)

        composeRule.onNodeWithText("Another one").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Another one").performClick()
        composeRule.waitForIdle()
        assertEquals("thirdpick", state.selectedSubreddit)
        assertEquals(List(3) { RandomCommunityKind.NSFW }, kinds)

        state.navigateBack()
        composeRule.waitForIdle()
        assertEquals(start, state.selectedSubreddit)
        assertTrue(composeRule.onAllNodesWithText("Another one").fetchSemanticsNodes().isEmpty())
    }
}
