package io.github.brealorg.subshell.ui

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import io.github.brealorg.subshell.media.FeedScrollDirection
import io.github.brealorg.subshell.media.FeedViewportItemSample
import io.github.brealorg.subshell.media.FeedViewportMotion
import io.github.brealorg.subshell.media.FeedViewportMotionSample
import io.github.brealorg.subshell.media.FeedViewportState
import io.github.brealorg.subshell.media.FeedViewportMotionTracker
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Binds one LazyListState to the application-scoped video owner.
 *
 * LazyListState exposes drag interactions separately from isScrollInProgress, so direct
 * finger movement can move the playback anchor while an inertial fling remains start-gated.
 */
@Composable
fun ObserveFeedVideoViewport(
    listState: LazyListState,
    state: SubshellState,
) {
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    val motionTracker = remember(
        listState,
        state.videoFeedGeneration,
        state.foregroundResumeRequest,
    ) {
        FeedViewportMotionTracker()
    }

    LaunchedEffect(
        listState,
        isDragged,
        state.videoFeedGeneration,
        state.foregroundResumeRequest,
    ) {
        snapshotFlow {
            FeedViewportState(
                motion = when {
                    isDragged -> FeedViewportMotion.DRAGGING
                    listState.isScrollInProgress -> FeedViewportMotion.FLINGING
                    else -> FeedViewportMotion.IDLE
                },
                direction = when {
                    listState.lastScrolledForward -> FeedScrollDirection.DOWN
                    listState.lastScrolledBackward -> FeedScrollDirection.UP
                    else -> FeedScrollDirection.NONE
                },
                atStart = !listState.canScrollBackward,
                atEnd = !listState.canScrollForward,
            )
        }
            .distinctUntilChanged()
            .collect(state::updateFeedViewportState)
    }

    // RAMPED needs only the distance travelled since the latest direction change.
    // This geometry path has no shadow profiles, ring buffer or capture telemetry.
    // VIDEOAUDIT01_THE_MOTION_EFFECT_FEEDS_THE_CURRENT_TRACKER_V1 (code review 2026-11-24): the
    // effect is keyed on the tracker, so a foreground resume (new tracker) restarts it; it kept
    // feeding the tracker from before the background.
    LaunchedEffect(listState, isDragged, motionTracker) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            FeedViewportMotionSample(
                reportedDirection = when {
                    listState.lastScrolledForward -> FeedScrollDirection.DOWN
                    listState.lastScrolledBackward -> FeedScrollDirection.UP
                    else -> FeedScrollDirection.NONE
                },
                viewportStartOffsetPx = layoutInfo.viewportStartOffset,
                viewportEndOffsetPx = layoutInfo.viewportEndOffset,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffsetPx = listState.firstVisibleItemScrollOffset,
                visibleItems = layoutInfo.visibleItemsInfo.map { item ->
                    FeedViewportItemSample(
                        index = item.index,
                        offsetPx = item.offset,
                        sizePx = item.size,
                        key = item.key,
                    )
                },
            )
        }.collect { sample ->
            state.updateFeedViewportMotionMetrics(motionTracker.update(sample))
        }
    }
}
