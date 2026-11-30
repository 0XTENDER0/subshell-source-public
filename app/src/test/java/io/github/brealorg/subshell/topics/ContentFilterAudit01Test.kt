package io.github.brealorg.subshell.topics

import android.content.SharedPreferences
import io.github.brealorg.subshell.data.RepositoryPageRequest
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import io.github.brealorg.subshell.data.network.reddit.RedditListingNetworkDataSource
import io.github.brealorg.subshell.data.network.reddit.RedditListingSort
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.FeedSource
import io.github.brealorg.subshell.ui.communityTopicMatch
import io.github.brealorg.subshell.ui.homeFiltersHide
import io.github.brealorg.subshell.ui.screens.topicMatches
import io.github.brealorg.subshell.ui.topicFilterMatch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Content filter and topic filter audit 2026-11-28 (CONTENTFILTERAUDIT01_*). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContentFilterAudit01Test {
    @Before
    fun setUp() = CommunityTopics.clear()

    @After
    fun tearDown() {
        CommunityTopics.store = null
        CommunityTopics.clear()
    }

    /** R_ALL_PAGES_WITH_ONE_EXCLUSION_LIST (finding 1). */
    @Test
    fun aNextPageOfRAllKeepsTheFirstPagesExclusions() = runBlocking {
        CommunityTopics.configure(topics = setOf("anime"), exceptions = emptySet(), joined = emptySet())
        val asked = mutableListOf<String>()
        val source = dataSource(asked)

        source.posts(community = "all", sort = RedditListingSort.HOT)
        // The first page taught it that anime_irl is about anime.
        source.posts(community = "all", sort = RedditListingSort.HOT, request = RepositoryPageRequest(cursor = "t3_1abcde"))
        assertFalse("the next page narrowed r/all around its own anchor: ${asked[1]}", asked[1].contains("anime_irl"))

        // A refresh starts a new paging session with what is known now.
        source.posts(community = "all", sort = RedditListingSort.HOT)
        assertTrue(asked[2].contains("all-anime_irl"))
    }

    /** A_NEGATION_ENDS_AT_ITS_SENTENCE (finding 2). */
    @Test
    fun aNegationDoesNotReachIntoTheNextSentence() {
        assertEquals("politics", topicFilterMatch("Cats | No spam. Politics discussion and news", setOf("politics")))
        assertEquals("anime", topicFilterMatch("No Context | Anime clips", setOf("anime")))
        assertEquals("anime", topicFilterMatch("Not affiliated, anime fan art", setOf("anime")))
        // Within one sentence a negation still counts.
        assertNull(topicFilterMatch("Pets | No politics or drama", setOf("politics")))
        assertNull(topicFilterMatch("Twitter without the politics.", setOf("politics")))
    }

    /** A_WORD_ENDING_IN_NO_IS_NOT_A_NEGATION (finding 3). */
    @Test
    fun aNameWordEndingInNoIsNotANegation() {
        val politics = setOf("politics")
        assertEquals("politics", communityTopicMatch("LatinoPolitics", null, politics))
        assertEquals("anime", communityTopicMatch("TechnoAnime", null, setOf("anime")))
        assertNull(communityTopicMatch("NoPolitics", null, politics))
        assertNull(communityTopicMatch("AskNoPolitics", null, politics))
        // One letter case says nothing about the words: the older reading stays.
        assertNull(communityTopicMatch("latinopolitics", null, politics))
    }

    /** THE_FIRST_FRAME_FILTERS_WITH_THE_READERS_TOPICS (finding 4). */
    @Test
    fun theHomeFilterUsesTheReadersTopicsBeforeTheyAreConfigured() {
        // Nothing configured yet, as in the first composition after a cold start.
        val hides = homeFiltersHide(ContentFilters(topics = setOf("anime")), FeedSource.POPULAR)
        assertTrue("a community the reader's topic names showed", hides(post("AnimeMemes")))
        assertFalse(hides(post("kotlin")))
        val kept = homeFiltersHide(
            ContentFilters(topics = setOf("anime"), topicExceptions = setOf("animememes")),
            FeedSource.POPULAR,
        )
        assertFalse("an exception from the reader's filters", kept(post("AnimeMemes")))
    }

    /** THE_TOPIC_PREVIEW_RESPECTS_THE_NSFW_SETTING (finding 5). */
    @Test
    fun theTopicPreviewNamesNsfwCommunitiesOnlyWhileNsfwIsShown() = runBlocking {
        CommunityTopics.configure(topics = setOf("anime"), exceptions = emptySet(), joined = emptySet())
        dataSource(mutableListOf(), NSFW_LISTING).posts(community = "popular", sort = RedditListingSort.HOT)

        assertEquals(listOf("anime_irl"), topicMatches(setOf("anime"), showNsfw = false).map { it.first })
        assertEquals(listOf("anime_irl", "animensfw"), topicMatches(setOf("anime"), showNsfw = true).map { it.first })
    }

    /** A_FEED_READS_THE_TEXTS_WITHOUT_WAITING (finding 6). */
    @Test
    fun aFeedDoesNotWaitForTextsBeingSaved() {
        val saving = CountDownLatch(1)
        val release = CountDownLatch(1)
        CommunityTopics.configure(topics = setOf("anime"), exceptions = emptySet(), joined = emptySet())
        CommunityTopics.record(listOf("anime_irl" to "Anime huh"))
        CommunityTopics.store = { BlockingPreferences(saving, release) }
        CommunityTopics.nowMs = { Long.MAX_VALUE / 2 }
        val writer = Thread { CommunityTopics.record(listOf("animemes" to "Anime memes")) }.apply { start() }
        try {
            assertTrue(saving.await(5, TimeUnit.SECONDS))
            val answered = CountDownLatch(1)
            Thread { CommunityTopics.hides("anime_irl"); answered.countDown() }.start()
            assertTrue("hides() waited for the save", answered.await(2, TimeUnit.SECONDS))
        } finally {
            release.countDown()
            writer.join(5_000)
            CommunityTopics.nowMs = System::currentTimeMillis
        }
    }

    /** ONLY_A_CHANGED_TEXT_REFILTERS_THE_FEED (finding 7). */
    @Test
    fun theSameTextsAgainDoNotBumpTheRevision() {
        CommunityTopics.record(listOf("anime_irl" to "Anime huh", "kotlin" to "Kotlin"))
        val before = CommunityTopics.revision
        CommunityTopics.record(listOf("anime_irl" to "Anime huh", "kotlin" to "Kotlin"))
        assertEquals("an unchanged page refiltered the feed", before, CommunityTopics.revision)
        CommunityTopics.record(listOf("kotlin" to "Kotlin, now with anime"))
        assertEquals(before + 1, CommunityTopics.revision)
    }

    private fun post(community: String) = Post(
        id = "t3_$community",
        community = community,
        author = "someone",
        age = "1h",
        title = "A post",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
    )

    /** Its editor waits in putString until [release]; [saving] says it got there. */
    private class BlockingPreferences(
        private val saving: CountDownLatch,
        private val release: CountDownLatch,
    ) : SharedPreferences {
        override fun getString(key: String?, defValue: String?): String? = defValue
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                saving.countDown()
                release.await(10, TimeUnit.SECONDS)
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = this
            override fun putLong(key: String?, value: Long) = this
            override fun putFloat(key: String?, value: Float) = this
            override fun putBoolean(key: String?, value: Boolean) = this
            override fun remove(key: String?) = this
            override fun clear() = this
            override fun commit() = true
            override fun apply() = Unit
        }
        override fun getAll(): MutableMap<String, *> = mutableMapOf<String, Any>()
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = defValue
        override fun getLong(key: String?, defValue: Long) = defValue
        override fun getFloat(key: String?, defValue: Float) = defValue
        override fun getBoolean(key: String?, defValue: Boolean) = defValue
        override fun contains(key: String?) = false
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private fun dataSource(asked: MutableList<String>, body: String = LISTING): RedditListingNetworkDataSource {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                asked += chain.request().url.toString()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("ok")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        return RedditListingNetworkDataSource(
            httpClient = SubshellHttpClient(
                callFactory = object : Call.Factory {
                    override fun newCall(request: Request): Call = client.newCall(request)
                },
                endpoint = NetworkEndpoint.https("https://oauth.reddit.com"),
                json = SubshellNetworkJson.providerJson,
                userAgent = "subshell-test/1.0",
            ),
        )
    }

    private companion object {
        val LISTING = """{"kind":"Listing","data":{"after":"t3_1abcde","children":[
            {"kind":"t3","data":{"id":"1abcde","name":"t3_1abcde","subreddit":"anime_irl","title":"A post","selftext":"x","is_self":true,
             "sr_detail":{"title":"Anime huh","public_description":"Relatable screenshots from anime and manga."}}}
        ]}}"""
        val NSFW_LISTING = """{"kind":"Listing","data":{"after":null,"children":[
            {"kind":"t3","data":{"id":"1abcde","name":"t3_1abcde","subreddit":"anime_irl","title":"A post","selftext":"x","is_self":true,
             "sr_detail":{"title":"Anime huh","public_description":"Anime and manga.","over18":false}}},
            {"kind":"t3","data":{"id":"1abcdf","name":"t3_1abcdf","subreddit":"animensfw","title":"A post","selftext":"x","is_self":true,"over_18":true,
             "sr_detail":{"title":"Anime NSFW","public_description":"Anime for adults.","over18":true}}}
        ]}}"""
    }
}
