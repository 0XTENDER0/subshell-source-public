package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.data.RepositoryPageRequest
import io.github.brealorg.subshell.data.RepositoryQueryKey
import io.github.brealorg.subshell.data.RepositoryResult
import io.github.brealorg.subshell.data.SubshellRepository
import io.github.brealorg.subshell.data.createFakeSubshellRepository
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.state.PostPagingExecutor
import io.github.brealorg.subshell.ui.state.PostPagingState
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEEDAUDIT01 (code review of feeds and their cache, 2026-11-23): feed state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeedAudit01StateTest {
    private class HeldExecutor : PostPagingExecutor {
        val work = ArrayDeque<() -> Unit>()
        val published = ArrayDeque<() -> Unit>()
        override fun execute(work: () -> Unit) { this.work += work }
        override fun publish(update: () -> Unit) { published += update }
        fun runWorker() { while (work.isNotEmpty()) work.removeFirst()() }
        fun runMain() { while (published.isNotEmpty()) published.removeFirst()() }
        fun runAll() { while (work.isNotEmpty() || published.isNotEmpty()) { runWorker(); runMain() } }
    }

    private val now = 1_800_000_000_000L
    private val home = mainFeedScrollKey(FeedSource.HOME, FeedSort.BEST)

    // FEEDAUDIT01_POSITIONS_ARE_NOT_SAVED_BEFORE_THEY_ARE_READ_V1
    @Test
    fun goingToTheBackgroundBeforeThePositionFileIsReadKeepsItsPositions() {
        val dir = Files.createTempDirectory("feedaudit01").toFile()
        val file = File(dir, FEED_POSITION_FILE_NAME)
        val first = SubshellState(
            initialCommentActionPlacement = CommentActionPlacement.RIGHT,
            initialResumeFeedPosition = true,
            feedPositionFile = FeedPositionFile { file },
            clock = { now },
        )
        first.updateFeedScrollAnchor(home, itemKey = "t3_home", fallbackIndex = 30, pixelOffset = 5)
        first.saveFeedPositions()

        // A cold start: the file read is queued behind other reads; the reader leaves at once.
        val executor = HeldExecutor()
        val second = SubshellState(
            initialCommentActionPlacement = CommentActionPlacement.RIGHT,
            initialResumeFeedPosition = true,
            feedPositionFile = FeedPositionFile { file },
            postPagingExecutor = executor,
            clock = { now },
        )
        second.saveFeedPositions()
        executor.runAll()

        val third = SubshellState(
            initialCommentActionPlacement = CommentActionPlacement.RIGHT,
            initialResumeFeedPosition = true,
            initialResumeFeedPositionStart = FeedPositionStart.LOAD_NEW,
            feedPositionFile = FeedPositionFile { file },
            clock = { now },
        )
        assertEquals("the position survives", "t3_home", third.feedPositionAwaitingFind(home))
        dir.deleteRecursively()
    }

    private val base = createFakeSubshellRepository()
    private val reads = mutableListOf<RepositoryQueryKey>()
    private val counting = object : SubshellRepository by base {
        override fun posts(request: RepositoryPageRequest): RepositoryResult<List<Post>> {
            reads += request.queryKey
            return RepositoryResult.Content(emptyList(), nextCursor = null)
        }
    }

    // FEEDAUDIT01_A_BURST_OF_WRITES_READS_EACH_FEED_ONCE_V1
    @Test
    fun aBurstOfStoreChangesReadsEachLoadedFeedOnce() {
        val executor = HeldExecutor()
        val paging = PostPagingState(counting, FeedScrollAnchorStore(), isPostDeleted = { false }, executor = executor)
        val a = RepositoryQueryKey("community|a|hot")
        val b = RepositoryQueryKey("community|b|hot")
        paging.ensurePostPaging(a)
        paging.ensurePostPaging(b)
        executor.runAll()
        reads.clear()

        // Five writes land (votes, a page, the seal sweep) before the paging thread gets to them.
        repeat(5) { paging.synchronizeLoadedPostPaging() }
        executor.runAll()

        assertEquals("each feed read once", 2, reads.size)
    }

    // FEEDAUDIT01_A_CACHE_FAILURE_IS_A_LOAD_ERROR_NOT_A_CRASH_V1
    @Test
    fun aStoreThatCannotBeReadIsALoadErrorNotACrash() {
        val broken = object : SubshellRepository by base {
            override fun posts(request: RepositoryPageRequest): RepositoryResult<List<Post>> =
                throw android.database.sqlite.SQLiteDiskIOException("disk I/O error")
        }
        val paging = PostPagingState(broken, FeedScrollAnchorStore(), isPostDeleted = { false })
        val key = RepositoryQueryKey("community|a|hot")

        paging.ensurePostPaging(key)

        assertTrue("the feed says it failed", paging.postPagingSnapshot(key).hasFailure)
    }
}
