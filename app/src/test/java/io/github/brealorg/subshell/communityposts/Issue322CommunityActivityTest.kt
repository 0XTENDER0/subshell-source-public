package io.github.brealorg.subshell.communityposts

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityNewPostsLoader
import io.github.brealorg.subshell.data.auth.CommunityComment
import io.github.brealorg.subshell.data.cache.CachePayloadSeal
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.inbox.CommunityActivityRules
import io.github.brealorg.subshell.inbox.communityActivityGroups
import io.github.brealorg.subshell.inbox.communityActivityUnreadCount
import io.github.brealorg.subshell.inbox.toInboxItem
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE322_WHAT_A_WATCHED_COMMUNITY_BROUGHT_IS_KEPT_V1 /
 * ISSUE322_ACTIVITY_LISTS_WHAT_WATCHED_COMMUNITIES_BROUGHT_V1 (#322): what the community
 * check found is kept per account, bounded, whether or not a notification was posted, and
 * becomes one Activity row per community and check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue322CommunityActivityTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = "reddit:first"
    private val sealBefore = CachePayloadSeal.production

    @Before
    fun setUp() {
        CachePayloadSeal.production = { CipherCachePayloadSeal(SoftwareAesCipher(keyByte = 1)) }
        context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        CachePayloadSeal.production = sealBefore
    }

    private fun post(id: String, nsfw: Boolean = false) = Post(
        id = "t3_$id",
        community = "kotlin",
        author = "someone",
        age = "1m",
        title = "Post $id",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
        nsfw = nsfw,
        permalink = "/r/kotlin/comments/$id/slug/",
    )

    private fun entry(id: String, community: String = "kotlin", foundAt: Long = 1_000L, nsfw: Boolean = false) =
        post(id, nsfw).communityActivityEntry(community, foundAt)

    @Test
    fun theCheckKeepsWhatItFoundEvenWhenNoNotificationIsPosted() = runBlocking {
        val seen = CommunityPostSeenStore(context)
        val store = CommunityActivityStore(context)
        val loader = object : AuthenticatedRedditCommunityNewPostsLoader {
            var page = listOf(post("a"))
            override suspend fun load(accountStableId: String, communityName: String) = page
            override suspend fun loadComments(accountStableId: String, communityName: String) = listOf(
                CommunityComment(
                    id = "c1",
                    author = "bob",
                    body = "Nice\nline",
                    postTitle = "Post b",
                    permalink = "/r/kotlin/comments/b/slug/c1/",
                    nsfw = false,
                ),
            )
        }
        suspend fun run(now: Long) = runCommunityPostCheck(
            accountStableId = account,
            watched = listOf("kotlin"),
            mutedNames = emptySet(),
            loader = loader,
            seen = seen,
            nowEpochMillis = now,
            recordFailure = {},
            // Notifications are off: nothing is posted.
            notify = { _, _ -> 0 },
            includeComments = true,
            notifyComments = { _, _ -> 0 },
            record = { found -> store.record(account, found, now) },
        )
        run(1_000L) // silent baseline
        assertEquals(emptyList<CommunityActivityEntry>(), store.entries(account, 1_000L))

        loader.page = listOf(post("b"), post("a"))
        // The comment stream's own baseline is taken on this run; its comment counts the next time.
        run(2_000L)
        val kept = store.entries(account, 2_000L)
        assertEquals(listOf("b"), kept.filter { it.stream == CommunityStream.POSTS }.map { it.thingId })
        assertEquals("b", kept.first().postId)
    }

    @Test
    fun aCommentKeepsItsPostAndOneLineOfText() {
        val comment = CommunityComment(
            id = "t1_c1", author = "bob", body = "Nice\nline", postTitle = "Post b",
            permalink = "/r/kotlin/comments/b9x/slug/c1/", nsfw = false,
        ).communityActivityEntry("kotlin", 5L)
        assertEquals("t1_c1", comment.thingId)
        assertEquals("b9x", comment.postId)
        assertEquals("Nice line", comment.excerpt)
    }

    @Test
    fun theStoreKeepsEachThingOnceBoundedAndPerAccount() {
        val store = CommunityActivityStore(context)
        store.record(account, listOf(entry("a", foundAt = 1_000L)), nowEpochMillis = 1_000L)
        store.record(account, listOf(entry("a", foundAt = 2_000L), entry("b", foundAt = 2_000L)), nowEpochMillis = 2_000L)
        assertEquals(listOf("b", "a"), store.entries(account, 2_000L).map { it.thingId })
        assertEquals(emptyList<CommunityActivityEntry>(), store.entries("reddit:second", 2_000L))

        store.markRead(account, listOf("a"), 2_000L)
        assertTrue(store.entries(account, 2_000L).single { it.thingId == "a" }.read)
        store.markAllRead(account, 2_000L)
        assertTrue(store.entries(account, 2_000L).all { it.read })

        // Older than 30 days is gone; at most 200 are kept, newest first.
        assertEquals(emptyList<CommunityActivityEntry>(), store.entries(account, 2_000L + CommunityActivityStore.MAX_AGE_MILLIS + 1))
        store.record(account, (1..250).map { entry("p$it", foundAt = 3_000L + it) }, nowEpochMillis = 4_000L)
        val bounded = store.entries(account, 4_000L)
        assertEquals(CommunityActivityStore.MAX_ENTRIES, bounded.size)
        assertEquals("p250", bounded.first().thingId)

        store.forgetAccount(account)
        assertEquals(emptyList<CommunityActivityEntry>(), store.entries(account, 4_000L))
    }

    @Test
    fun theStoreIsSealed() {
        CommunityActivityStore(context).record(account, listOf(entry("secretpost")), nowEpochMillis = 1_000L)
        val raw = context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse("titles are not stored in plain text", raw.contains("Post secretpost"))
    }

    @Test
    fun oneRowPerCommunityAndCheckWithTheNotificationsRules() {
        val entries = listOf(
            entry("a", foundAt = 2_000L),
            entry("b", foundAt = 2_000L),
            entry("c", foundAt = 1_000L),
            entry("d", community = "muted", foundAt = 2_000L),
            entry("e", community = "hidden", foundAt = 2_000L),
            entry("f", community = "nsfwonly", foundAt = 2_000L, nsfw = true),
        )
        val rules = CommunityActivityRules(
            showNsfw = false,
            isCommunityMuted = { it == "muted" },
            isCommunityHidden = { it == "hidden" },
            readPostIds = setOf("c"),
        )
        val groups = communityActivityGroups(entries, rules)
        assertEquals(listOf(2, 1), groups.map { it.entries.size })
        assertTrue(groups[0].unread)
        assertFalse("read in a feed", groups[1].unread)

        val row = groups[0].toInboxItem()
        assertEquals(ActivityKind.COMMUNITY_POSTS, row.kind)
        assertEquals(2L, row.createdEpochSeconds)
        assertEquals("a group opens its list, not one post", null, row.targetPostId)
        assertEquals("c", groups[1].toInboxItem().targetPostId)

        assertEquals(1, communityActivityUnreadCount(groups, dismissedIds = emptySet(), clearBoundaryEpochSeconds = 0L))
        assertEquals(0, communityActivityUnreadCount(groups, dismissedIds = setOf(groups[0].id), clearBoundaryEpochSeconds = 0L))
        assertEquals("cleared", 0, communityActivityUnreadCount(groups, dismissedIds = emptySet(), clearBoundaryEpochSeconds = 2L))
    }
}
