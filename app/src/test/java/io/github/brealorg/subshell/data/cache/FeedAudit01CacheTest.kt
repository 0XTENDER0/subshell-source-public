package io.github.brealorg.subshell.data.cache

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.RepositoryPageRequest
import io.github.brealorg.subshell.data.RepositoryQueryKey
import io.github.brealorg.subshell.data.network.NetworkPage
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FEEDAUDIT01_A_FEED_IN_USE_IS_NEVER_EVICTED_V1 (code review of feeds and their cache,
 * 2026-11-23): the cache keeps a small number of lists for everything (feeds, searches, posts
 * opened from links). A feed read in this process, the one on screen, was evicted by later
 * writes; the screen then re-read nothing and went blank.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeedAudit01CacheTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val database = Room.inMemoryDatabaseBuilder(context, SubshellCacheDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val clock = MutableCacheClock(1_000L)
    private val cache = RoomSubshellCacheStore(database, clock = clock, maxQueryCount = 2)

    @After
    fun close() {
        cache.close()
    }

    private fun key(name: String) = RepositoryQueryKey("account|authenticated|reddit:me|live02|$name|best")

    private fun post(id: String) = Post(
        id = id, community = "r/test", author = "someone", age = "1h", title = "Post $id",
        score = 1, comments = 0, kind = PostKind.TEXT,
    )

    private fun write(key: RepositoryQueryKey, vararg ids: String) {
        clock.epochMs += 1_000L
        cache.writeNetworkPostPage(
            RepositoryPageRequest(cursor = null, limit = 25, queryKey = key, operation = RepositoryLoadOperation.REFRESH),
            NetworkPage(ids.map(::post), "next"),
            receivedAtEpochMs = clock.epochMs,
        )
    }

    @Test
    fun aFeedOnScreenSurvivesTheWritesOfOtherFeeds() {
        val home = key("home")
        write(home, "t3_h1", "t3_h2")
        // Home is shown: its list is read.
        clock.epochMs += 1_000L
        assertNotNull(cache.readPostFeedSnapshot(home))

        // The reader opens two communities; each is written after Home was last read.
        write(key("r/one"), "t3_a")
        write(key("r/two"), "t3_b")

        val stillThere = cache.readPostFeedSnapshot(home)
        assertNotNull("Home, on screen, is still stored", stillThere)
        assertEquals(listOf("t3_h1", "t3_h2"), stillThere!!.posts.map(Post::id))
    }
}
