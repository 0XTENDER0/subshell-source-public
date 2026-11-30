package io.github.brealorg.subshell.ui.state

import io.github.brealorg.subshell.ui.CommentVisitHistory
import io.github.brealorg.subshell.ui.SubshellSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VISITWRITE01_THE_VISIT_HISTORY_IS_WRITTEN_OFF_THE_MAIN_THREAD_V1: recording a visit only
 * hands the history to the writer; the writer encodes and writes the latest one, and a
 * history still waiting is replaced, not written twice.
 */
class VisitWrite01Test {
    private val tasks = ArrayDeque<Runnable>()
    private val writes = mutableListOf<Pair<String, String>>()

    private fun state(executor: java.util.concurrent.Executor? = java.util.concurrent.Executor { tasks.add(it) }) =
        CommentThreadState(
            initialCommentVisitHistoryToken = "",
            persistPreference = { key, value -> writes += key to value },
            visitHistoryExecutor = executor,
        )

    @Test
    fun recordingWritesNothingOnTheCallersThread() {
        val state = state()
        state.recordCommentVisit("reddit:a", "p1", setOf("c1"))
        assertTrue(writes.isEmpty())
        assertEquals(1, tasks.size)
    }

    @Test
    fun theLatestHistoryIsWrittenOnce() {
        val state = state()
        state.recordCommentVisit("reddit:a", "p1", setOf("c1"))
        state.recordCommentVisit("reddit:a", "p2", setOf("c2"))
        state.recordCommentVisit("reddit:a", "p3", setOf("c3"))
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()
        assertEquals(1, writes.size)
        val written = CommentVisitHistory.decode(writes.single().second)
        assertEquals(SubshellSettings.COMMENT_VISIT_HISTORY, writes.single().first)
        assertEquals(setOf("c1"), written.baseline("reddit:a", "p1"))
        assertEquals(setOf("c3"), written.baseline("reddit:a", "p3"))
    }

    @Test
    fun aVisitAfterTheWriteStartsANewWrite() {
        val state = state()
        state.recordCommentVisit("reddit:a", "p1", setOf("c1"))
        tasks.removeFirst().run()
        state.recordCommentVisit("reddit:a", "p2", setOf("c2"))
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()
        assertEquals(2, writes.size)
        assertEquals(setOf("c2"), CommentVisitHistory.decode(writes.last().second).baseline("reddit:a", "p2"))
    }

    @Test
    fun withoutAnExecutorItWritesAsBefore() {
        val state = state(executor = null)
        state.recordCommentVisit("reddit:a", "p1", setOf("c1"))
        assertEquals(1, writes.size)
    }
}
