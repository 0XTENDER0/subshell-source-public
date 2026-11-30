package io.github.brealorg.subshell.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.data.reading.ReadingStatsStore
import io.github.brealorg.subshell.ui.app.PostVisitPruningStateHolder
import io.github.brealorg.subshell.ui.app.READING_STRETCH_MAX_SECONDS
import io.github.brealorg.subshell.ui.app.ReadingStatsRecorder
import io.github.brealorg.subshell.ui.app.ReadingTarget
import io.github.brealorg.subshell.ui.app.ReadingTargetKind
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** YOUAUDIT01 (code review of the You tab, 2026-11-29). */
class YouAudit01Test {
    private val community = ReadingTarget("kotlin", ReadingTargetKind.COMMUNITY, "community:1:kotlin")

    private class Written {
        var opens = 0
        var seconds = 0L
        val record: (String, String, Int, Int, Long) -> Unit = { _, _, o, _, s ->
            opens += o
            seconds += s
        }
    }

    @Test
    fun aScreenLeftOnCountsAtMostThirtyMinutes() {
        val written = Written()
        val recorder = ReadingStatsRecorder(written.record)
        recorder.update("reddit:a", community, 0L)
        // The app flushes every 60 s while the page stays in front; 3 hours pass.
        for (minute in 1..180) recorder.flush(minute * 60_000L)

        assertEquals(READING_STRETCH_MAX_SECONDS, written.seconds)
    }

    @Test
    fun clearStartsTheOpenPageFromNothing() {
        val written = Written()
        val recorder = ReadingStatsRecorder(written.record)
        recorder.update("reddit:a", community, 0L)
        assertEquals(1, written.opens)
        recorder.reset()
        recorder.update("reddit:a", community, 40_000L)
        recorder.flush(70_000L)

        // The page counts again after the reset, and the 40 s from before it are not written.
        assertEquals(2, written.opens)
        assertEquals(30L, written.seconds)
    }

    @Test
    fun aPageStillOpenIsNotCountedAgainAfterManyOthers() {
        val written = Written()
        val recorder = ReadingStatsRecorder(written.record)
        recorder.update("reddit:a", community, 0L)
        repeat(300) { n ->
            recorder.update("reddit:a", ReadingTarget("kotlin", ReadingTargetKind.POST, "post:$n"), 1L)
            recorder.update("reddit:a", community, 2L)
        }
        assertEquals(1, written.opens)
    }

    @Test
    fun unreadableCountsSuggestNothing() {
        val directory = Files.createTempDirectory("youaudit01").toFile()
        val first = ReadingStatsStore(directory, today = { 20_000L }, sealOf = { CipherCachePayloadSeal(SoftwareAesCipher(1)) })
        first.load()
        first.setEnabled(true)
        first.record("reddit:a", "kotlin", opens = 1, seconds = 60)
        val later = ReadingStatsStore(directory, today = { 20_030L }, sealOf = { CipherCachePayloadSeal(SoftwareAesCipher(2)) })
        later.load()

        val summary = later.summary("reddit:a")
        assertTrue(summary.unreadable)
        assertFalse(summary.suggestionsReady)
        assertEquals("reddit:a", summary.accountStableId)
        directory.deleteRecursively()
    }

    @Test
    fun twoVisitsToTheSameCommunityHaveTheirOwnKeys() {
        val state = SubshellState()
        state.openSubreddit("kotlin")
        val first = state.readingTarget?.visitKey
        state.navigateBack()
        state.openSubreddit("kotlin")
        val second = state.readingTarget?.visitKey
        assertNotEquals(first, second)
        assertEquals(second, state.readingTarget?.visitKey)
    }

    @Test
    fun aRestoredVisitStateIsPrunedEvenIfNeverComposedAgain() {
        val removed = mutableListOf<Any>()
        val delegate = object : SaveableStateHolder {
            @Composable
            override fun SaveableStateProvider(key: Any, content: @Composable () -> Unit) = content()
            override fun removeState(key: Any) {
                removed += key
            }
        }
        // Keys saved before a recreation; only the top visit is composed again.
        val holder = PostVisitPruningStateHolder(delegate, mutableSetOf("post-a-1", "post-b-2", "post-c-3"))
        holder.pruneVisitsNotIn(setOf(3))

        assertEquals(setOf("post-a-1", "post-b-2"), removed.toSet())
    }

    @Test
    fun aCrosspostDraftOfAnotherAccountSaysItCannotReopen() {
        val crosspost = PostComposerDraft(
            id = "x1",
            accountStableId = "reddit:someone-else",
            community = "kotlin",
            type = ComposerPostType.CROSSPOST,
            title = "A crosspost",
        )
        val text = PostComposerDraft(id = "t1", community = "kotlin", title = "A text post")
        val state = SubshellState(initialPostComposerDrafts = listOf(crosspost, text))
        assertFalse(state.postComposerDraftCanReopen("x1"))
        assertTrue(state.postComposerDraftCanReopen("t1"))
    }
}
