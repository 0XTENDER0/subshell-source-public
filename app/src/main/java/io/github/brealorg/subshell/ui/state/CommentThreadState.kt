package io.github.brealorg.subshell.ui.state

import androidx.compose.runtime.mutableStateListOf
import io.github.brealorg.subshell.ui.CommentVisitBaseline
import io.github.brealorg.subshell.ui.CommentVisitHistory
import io.github.brealorg.subshell.ui.SubshellSettings

/**
 * Comment thread state: the collapsed-comment list the post screen mutates
 * directly, and the per-account comment visit history behind the
 * new-comment markers. Extracted verbatim from SubshellState, which holds
 * one instance and delegates to it. Behaviour is unchanged.
 */
internal class CommentThreadState(
    initialCommentVisitHistoryToken: String,
    private val persistPreference: (String, String) -> Unit,
    // VISITWRITE01_THE_VISIT_HISTORY_IS_WRITTEN_OFF_THE_MAIN_THREAD_V1 (2026-11-21): encoding
    // and sealing the ~190 000-character history took 6-10 ms of the main thread on every
    // thread opened with new comments (benchmark build, Pixel 11), a dropped frame at 120 Hz.
    // With an executor the latest history is encoded and written there; older ones still
    // waiting are skipped. null writes inline (tests).
    private val visitHistoryExecutor: java.util.concurrent.Executor? = null,
) {
    private var commentVisitHistory = CommentVisitHistory.decode(initialCommentVisitHistoryToken)
    private val pendingVisitHistory = java.util.concurrent.atomic.AtomicReference<CommentVisitHistory?>(null)
    val collapsedCommentIds = mutableStateListOf<String>()

    fun toggleComment(id: String) {
        if (!collapsedCommentIds.remove(id)) collapsedCommentIds.add(id)
        trimCollapsedCommentIds()
    }

    // LOWUI5_COLLAPSED_COMMENTS_CAPPED_V1 (OCB-287): the process keeps the most
    // recent collapses only (comment ids are globally unique, so the list need
    // not be per post); the oldest go first.
    private fun trimCollapsedCommentIds() {
        val excess = collapsedCommentIds.size - MAX_COLLAPSED_COMMENT_IDS
        if (excess > 0) collapsedCommentIds.removeRange(0, excess)
    }

    fun revealNewCommentPaths(
        ancestorIds: Set<String>,
        siblingBranchIds: Set<String>,
        manuallyCollapsedIds: Set<String>,
    ) {
        collapsedCommentIds.removeAll(ancestorIds - manuallyCollapsedIds)
        siblingBranchIds.forEach { id ->
            if (id !in collapsedCommentIds) collapsedCommentIds.add(id)
        }
        trimCollapsedCommentIds()
    }

    fun commentVisitBaseline(accountStableId: String, postId: String): Set<String>? =
        commentVisitHistory.baseline(accountStableId, postId)

    // COMMENTAUDIT01_THE_VISIT_BASELINE_IS_NOT_SAVED_STATE_V1: the baseline a visit compares
    // against is taken once per visit and kept here (it used to be saved instance state);
    // the visit's own recording must not move it. The last few visits only.
    private val visitBaselines = object : LinkedHashMap<String, CommentVisitBaseline>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CommentVisitBaseline>?): Boolean =
            size > MAX_REMEMBERED_VISIT_BASELINES
    }

    fun commentVisitBaselineForVisit(accountStableId: String, postId: String, visitId: Int): CommentVisitBaseline =
        visitBaselines.getOrPut("$accountStableId\u0000$postId\u0000$visitId") {
            commentVisitHistory.baseline(accountStableId, postId)
                ?.let { ids -> CommentVisitBaseline(exists = true, commentIds = ids) }
                ?: CommentVisitBaseline(exists = false, commentIds = emptySet())
        }

    fun recordCommentVisit(
        accountStableId: String,
        postId: String,
        commentIds: Set<String>,
    ) {
        if (!commentVisitHistory.recordingChanges(accountStableId, postId, commentIds)) return
        val updated = commentVisitHistory.recording(accountStableId, postId, commentIds)
        commentVisitHistory = updated
        val executor = visitHistoryExecutor
        if (executor == null) {
            persistPreference(SubshellSettings.COMMENT_VISIT_HISTORY, updated.encode())
            return
        }
        // The history is immutable, so the writer may encode it on its own thread.
        if (pendingVisitHistory.getAndSet(updated) == null) {
            executor.execute {
                val latest = pendingVisitHistory.getAndSet(null) ?: return@execute
                persistPreference(SubshellSettings.COMMENT_VISIT_HISTORY, latest.encode())
            }
        }
    }
}

internal const val MAX_COLLAPSED_COMMENT_IDS = 2_000
private const val MAX_REMEMBERED_VISIT_BASELINES = 8
