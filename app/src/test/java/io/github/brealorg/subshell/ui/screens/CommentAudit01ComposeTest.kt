package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditCommentUiFailureKind
import io.github.brealorg.subshell.data.account.RedditCommentsUiState
import io.github.brealorg.subshell.data.diagnostics.RedditReadDiagnostics
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.LocalVideoPlaybackCoordinator
import io.github.brealorg.subshell.model.Comment
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.SubshellState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** COMMENTAUDIT01 (code review of comment threads and visit history, 2026-11-23): the post screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CommentAudit01ComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = AccountSessionSummary(
        stableId = "reddit:me",
        username = "me_user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )

    @Before
    fun quietDiagnostics() {
        RedditReadDiagnostics.installForTest { _, _ -> }
    }

    @After
    fun reset() {
        RedditReadDiagnostics.installForTest(null)
    }

    private fun comment(id: String, body: String, isOp: Boolean = false) = Comment(
        id = id,
        author = if (isOp) "poster" else "someone",
        age = "1h",
        body = body,
        score = 1,
        depth = 0,
        accent = 0xFF336699,
        isOp = isOp,
    )

    private fun more(id: String) = Comment(
        id = id,
        author = "",
        age = "",
        body = "",
        score = 0,
        depth = 0,
        accent = 0L,
        moreChildIds = listOf("x1", "x2"),
        moreCount = 2,
    )

    private fun state() = SubshellState(
        initialAccountSessions = listOf(account),
        initialActiveAccountId = account.stableId,
        initialInteractionSideConfigured = true,
        initialOpenKeyboardOnSearch = false,
    )

    private fun show(
        state: SubshellState,
        post: Post,
        comments: () -> RedditCommentsUiState,
        onLoadMore: (String) -> Boolean = { true },
        registry: SaveableStateRegistry? = null,
    ) {
        ensureWorkManagerInitialized(context)
        val coordinator = testVideoPlaybackCoordinator(context)
        composeRule.setContent {
            val screen = @androidx.compose.runtime.Composable {
                CompositionLocalProvider(LocalVideoPlaybackCoordinator provides coordinator) {
                    PostScreen(
                        post = post,
                        state = state,
                        onBack = {},
                        redditCommentsState = comments(),
                        onLoadMoreRedditComments = { _, _, _, nodeId -> onLoadMore(nodeId) },
                    )
                }
            }
            if (registry != null) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { screen() }
            } else {
                screen()
            }
        }
        composeRule.waitForIdle()
    }

    // COMMENTAUDIT01_A_VISIT_THAT_SHOWED_NO_THREAD_IS_NOT_RECORDED_V1
    @Test
    fun aThreadThatFailedToLoadIsNotRecordedAsSeen() {
        val state = state()
        val post = SampleData.posts.first().copy(id = "t3_pfail", comments = 12)
        show(state, post, {
            RedditCommentsUiState(
                accountStableId = account.stableId,
                postId = post.id,
                failureKind = RedditCommentUiFailureKind.HTTP,
                failureRetryable = true,
            )
        })
        assertNull(
            "a visit that showed no comments is not a visit that saw none",
            state.commentVisitBaseline(account.stableId, post.id),
        )
    }

    // COMMENTAUDIT01_THE_VISIT_BASELINE_IS_NOT_SAVED_STATE_V1
    @Test
    fun theVisitBaselineOfABigThreadIsNotPutInSavedState() {
        val state = state()
        val post = SampleData.posts.first().copy(id = "t3_pbig", comments = 40_000)
        // A megathread seen before: forty thousand comment ids.
        state.recordCommentVisit(account.stableId, post.id, (1..40_000).mapTo(HashSet()) { "t1_c$it" })
        val registry = SaveableStateRegistry(restoredValues = null) { true }
        show(state, post, {
            RedditCommentsUiState(
                accountStableId = account.stableId,
                postId = post.id,
                comments = listOf(comment("t1_c1", "first")),
                fullDiscussionLoaded = true,
                contentRevision = 1L,
            )
        }, registry = registry)
        val saved = registry.performSave().values.sumOf { values -> values.sumOf(::savedChars) }
        assertTrue("saved state holds $saved characters", saved < 64_000)
    }

    private fun savedChars(value: Any?): Int = when (value) {
        null -> 0
        is CharSequence -> value.length
        is MutableState<*> -> savedChars(value.value)
        is Iterable<*> -> value.sumOf(::savedChars)
        is Map<*, *> -> value.values.sumOf(::savedChars)
        is Array<*> -> value.sumOf(::savedChars)
        is android.os.Bundle -> value.keySet().sumOf { key -> @Suppress("DEPRECATION") savedChars(value.get(key)) }
        else -> 0
    }

    // COMMENTAUDIT01_A_REFUSED_LOAD_DOES_NOT_COUNT_AGAINST_THE_FIND_V1
    @Test
    fun loadsTheScreenRefusedDoNotUseUpTheFindsLoads() {
        val state = state()
        val post = SampleData.posts.first().copy(id = "t3_prefused", comments = 12)
        val loaded = (1..10).map { index -> comment("t1_c$index", "comment number $index") }
        var comments by mutableStateOf(
            RedditCommentsUiState(
                accountStableId = account.stableId,
                postId = post.id,
                comments = loaded + more("more_end"),
                fullDiscussionLoaded = true,
                contentRevision = 1L,
            ),
        )
        var asked = 0
        var accepted = 0
        show(state, post, { comments }, onLoadMore = { nodeId ->
            asked += 1
            // The screen refuses a while (as when the thread is briefly not whole).
            if (asked <= THREAD_FIND_MAX_LOADS + 5) {
                false
            } else {
                accepted += 1
                comments = comments.copy(loadingMoreNodeId = nodeId)
                true
            }
        })
        composeRule.onNodeWithContentDescription(THREAD_FIND_OPEN_LABEL).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("needle")
        repeat(THREAD_FIND_MAX_LOADS + 15) {
            composeRule.mainClock.advanceTimeBy(THREAD_FIND_REFUSED_LOAD_RETRY_MS)
            composeRule.waitForIdle()
        }
        assertEquals("the find goes on once the screen takes the load (asked $asked)", 1, accepted)
    }

    // COMMENTAUDIT01_OP_ONLY_FIND_HIGHLIGHTS_ONLY_WHAT_IT_STEPS_TO_V1
    @Test
    fun withTheOpChipOnOnlyOpsCommentsAreHighlighted() {
        val state = state()
        val post = SampleData.posts.first().copy(id = "t3_pop2", comments = 2)
        show(state, post, {
            RedditCommentsUiState(
                accountStableId = account.stableId,
                postId = post.id,
                comments = listOf(comment("t1_op", "OP says thanks", isOp = true), comment("t1_other", "someone says thanks")),
                fullDiscussionLoaded = true,
                contentRevision = 1L,
            )
        })
        composeRule.onNodeWithContentDescription(THREAD_FIND_OPEN_LABEL).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(THREAD_FIND_OP_ONLY_DESCRIPTION).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("thanks")
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("1/1").fetchSemanticsNodes().isNotEmpty() }

        val texts = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text] }
        fun highlighted(start: String) = texts.single { it.text.startsWith(start) }.spanStyles
            .any { span -> span.item.background != Color.Unspecified }
        assertTrue("OP's comment is the match", highlighted("OP says thanks"))
        assertTrue("another's comment is not stepped to, so not highlighted", !highlighted("someone says thanks"))
    }
}
