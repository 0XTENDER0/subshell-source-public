package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.account.localFixtureAccountSummaries
import io.github.brealorg.subshell.data.createFixtureFreeLocalSubshellRepository
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.LocalVideoPlaybackCoordinator
import io.github.brealorg.subshell.ui.screens.CreatePostScreen
import io.github.brealorg.subshell.ui.screens.PostScreen
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * COMPOSERAUDIT01 (code review of the composer, 2026-11-28): an emptied draft is forgotten on the
 * device too, a draft that could not be saved says so, and signed out a reply asks to sign in
 * where the app cannot keep a comment of its own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ComposerAudit01ComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val stored = PostComposerDraft(
        id = "draft-1",
        accountStableId = "local:root",
        community = "subshell",
        title = "A stored post",
        body = "Its body",
    )

    private fun count(text: String) = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun composer(persist: (List<PostComposerDraft>) -> Boolean): SubshellState {
        ensureWorkManagerInitialized(context)
        val state = SubshellState(
            initialCommentActionPlacement = CommentActionPlacement.RIGHT,
            initialInteractionSideConfigured = true,
            initialPostComposerDrafts = listOf(stored),
            persistPostComposerDrafts = persist,
        )
        assertTrue(state.openPostComposerDraft(stored.id))
        composeRule.setContent { SubshellTheme { CreatePostScreen(state = state) } }
        composeRule.waitForIdle()
        return state
    }

    // A frame first, so the edit recomposes and restarts the save delay, as typing does.
    private fun settle() {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.autoAdvance = true
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
    }

    @Test
    fun anEmptiedDraftIsForgottenOnTheDevice() {
        val persisted = mutableListOf<List<PostComposerDraft>>()
        val state = composer { persisted += it; true }
        settle()
        persisted.clear()

        state.updatePostComposerDraft(state.postComposerDraft.copy(title = "", body = ""))
        settle()

        assertTrue("the emptied draft was never written", persisted.isNotEmpty())
        assertTrue(persisted.last().none { it.id == stored.id })
    }

    @Test
    fun aDraftThatCouldNotBeSavedSaysSo() {
        val state = composer { false }

        state.updatePostComposerDraft(state.postComposerDraft.copy(title = "A changed title"))
        settle()

        assertEquals(1, count("Not saved on this device"))
        assertEquals(0, count("Saved in Drafts"))
    }

    private fun showPost(state: SubshellState, onConnect: () -> Unit) {
        ensureWorkManagerInitialized(context)
        val coordinator = testVideoPlaybackCoordinator(context)
        val post = SampleData.posts.first().copy(id = "t3_abc123", permalink = "/r/kotlin/comments/abc123/a_title/")
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalVideoPlaybackCoordinator provides coordinator) {
                    PostScreen(post = post, state = state, onBack = {}, onConnectAccount = onConnect)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Add a comment").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun signedOutWithoutLocalCommentsAReplyAsksToSignIn() {
        val local = localFixtureAccountSummaries(listOf("root"))
        val state = SubshellState(
            repository = createFixtureFreeLocalSubshellRepository(),
            initialAccountSessions = local,
            initialActiveAccountId = local.first().stableId,
            initialInteractionSideConfigured = true,
        )
        var connects = 0
        showPost(state) { connects += 1 }

        assertFalse(state.commentComposerVisible)
        assertEquals(1, count("Sign in to comment"))
        composeRule.onNode(hasText("Sign in") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, connects)
        assertEquals(0, count("Sign in to comment"))
    }

    @Test
    fun whereLocalCommentsAreKeptTheComposerStillOpens() {
        val local = localFixtureAccountSummaries(listOf("root"))
        val state = SubshellState(
            repository = FakeSubshellRepository(),
            initialAccountSessions = local,
            initialActiveAccountId = local.first().stableId,
            initialInteractionSideConfigured = true,
        )
        showPost(state) {}

        assertTrue(state.commentComposerVisible)
        assertEquals(0, count("Sign in to comment"))
    }
}
