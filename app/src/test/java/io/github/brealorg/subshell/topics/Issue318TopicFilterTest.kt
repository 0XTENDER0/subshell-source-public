package io.github.brealorg.subshell.topics

import io.github.brealorg.subshell.backup.SettingsSnapshot
import io.github.brealorg.subshell.backup.SettingsSnapshotCodec
import io.github.brealorg.subshell.backup.SnapshotKind
import io.github.brealorg.subshell.data.RepositoryPageRequest
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import io.github.brealorg.subshell.data.network.reddit.RedditListingNetworkDataSource
import io.github.brealorg.subshell.data.network.reddit.RedditListingSort
import io.github.brealorg.subshell.data.network.reddit.redditListingJsonRequest
import io.github.brealorg.subshell.ui.CONTENT_FILTER_TOPICS_KEY
import io.github.brealorg.subshell.ui.CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.communityTopicMatch
import io.github.brealorg.subshell.ui.isFreeTextPreferenceKey
import io.github.brealorg.subshell.ui.topicFilterMatch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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

/**
 * ISSUE318_A_COMMUNITY_IS_HIDDEN_BY_WHAT_IT_SAYS_IT_IS_V1 (#318): the topic
 * filter matches a community's own words, skips negations, never hides a
 * joined or excepted community, asks Reddit for the text only while it is on,
 * leaves hidden communities out of r/all within Reddit's limits, and is backed
 * up beside the other filters. The texts below are the ones measured on r/all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue318TopicFilterTest {
    @Before
    fun setUp() = CommunityTopics.clear()

    @After
    fun tearDown() = CommunityTopics.clear()

    @Test
    fun aTopicMatchesWholeWordsAndPhrasesInTheCommunitysOwnWords() {
        val topics = setOf("politics", "india", "u.s. politics", "light novel")
        assertEquals("politics", topicFilterMatch("Politics | /r/Politics is for news and discussion about U.S. politics.", setOf("politics")))
        assertEquals("u.s. politics", topicFilterMatch("A subreddit focused on the humor in US and U.S. politics", setOf("u.s. politics")))
        assertEquals("india", topicFilterMatch("India: United We Stand | The Official Subreddit for India", topics))
        assertEquals("light novel", topicFilterMatch("WitchCult | a community about the famous isekai light novel Re:Zero", topics))
        // Whole words: "Indian" is not "India", "geopolitics" is not "politics".
        assertNull(topicFilterMatch("Dank Indian Memes | Spread love, not war.", setOf("india")))
        assertNull(topicFilterMatch("Geopolitics and maps", setOf("politics")))
    }

    @Test
    fun aMentionAfterANegationDoesNotCount() {
        val politics = setOf("politics", "political")
        listOf(
            "MadeMeSmile | Things that made you smile or brightened up your day. No politics, AI, or sad posts",
            "NonPoliticalTwitter | Twitter and Bluesky without the politics. Come vibe with us",
            "CasualUK | UK based subreddit for non-political news, commentary and discussion.",
            "Expectation vs. Reality images  Rules  1. No politics No politics allowed",
            "PawsAndDisorder | you belong here. No politics. No power trips. Just pure pet mayhem.",
        ).forEach { text -> assertNull(text, topicFilterMatch(text, politics)) }
        // A later mention that is not negated still counts.
        assertEquals("politics", topicFilterMatch("No memes. News and politics of Australia.", politics))
    }

    @Test
    fun joinedAndExceptedCommunitiesAreNeverHidden() {
        CommunityTopics.record(listOf("india" to "India | Official", "IndiaSpeaks" to "India speaks", "askindia" to "Ask India"))
        CommunityTopics.configure(topics = setOf("india"), exceptions = setOf("askindia"), joined = setOf("IndiaSpeaks"))

        assertTrue(CommunityTopics.hides("india"))
        assertTrue(CommunityTopics.hides("INDIA"))
        assertFalse("joined", CommunityTopics.hides("indiaspeaks"))
        assertFalse("kept out by the reader", CommunityTopics.hides("askindia"))
        assertFalse("text not known", CommunityTopics.hides("unknown"))

        CommunityTopics.configure(topics = emptySet(), exceptions = emptySet(), joined = emptySet())
        assertFalse("filter off", CommunityTopics.hides("india"))
    }

    @Test
    fun aCommunitysOwnNameCountsToo() {
        // ISSUE318_A_COMMUNITYS_NAME_COUNTS_TOO_V1: measured names that never say it in their text.
        CommunityTopics.record(
            listOf(
                "IndiaMemes" to "Memes | The funniest memes, every day",
                "Animemes" to "Memes | Weekly memes",
                "NonPoliticalTwitter" to "Twitter | Come vibe with us",
                "designporn" to "Design Porn | Beautiful design",
            ),
        )
        CommunityTopics.configure(
            topics = setOf("india", "anime", "political", "desi"),
            exceptions = emptySet(),
            joined = setOf("indiaspeaks"),
        )
        assertEquals("india", CommunityTopics.matchingTopic("IndiaMemes"))
        assertEquals("anime", CommunityTopics.matchingTopic("animemes"))
        assertTrue("a name is enough before its text is known", CommunityTopics.hides("twentiesindia"))
        assertFalse("after non", CommunityTopics.hides("NonPoliticalTwitter"))
        assertFalse("a topic under five letters is not looked for in names", CommunityTopics.hides("designporn"))
        assertFalse("joined", CommunityTopics.hides("IndiaSpeaks"))
        // A negated mention in the text and nothing in the name: not hidden; a name alone: hidden.
        assertNull(communityTopicMatch("cooking", "Cooking | No anime", setOf("anime")))
        assertEquals("anime", communityTopicMatch("animeart", null, setOf("anime")))
    }

    @Test
    fun theTextIsAskedForOnlyWhileTheFilterIsOnAndOnlyInMixedFeeds() = runBlocking {
        val asked = mutableListOf<String>()
        val source = dataSource(asked, LISTING)

        source.posts(community = "all", sort = RedditListingSort.HOT)
        assertFalse(asked.single().contains("sr_detail"))

        CommunityTopics.configure(topics = setOf("anime"), exceptions = emptySet(), joined = emptySet())
        source.posts(community = "popular", sort = RedditListingSort.HOT)
        source.posts(community = "kotlin", sort = RedditListingSort.HOT)
        assertTrue(asked[1].contains("sr_detail=true"))
        assertFalse("a community's own feed", asked[2].contains("sr_detail"))

        // The texts that came back are kept, and the topic now hides that community.
        assertTrue(CommunityTopics.hides("anime_irl"))
        assertFalse(CommunityTopics.hides("kotlin"))
    }

    @Test
    fun rAllLeavesOutHiddenCommunitiesWithinRedditsLimits() = runBlocking {
        CommunityTopics.configure(topics = setOf("anime"), exceptions = setOf("kept_out"), joined = setOf("joined_one"))
        CommunityTopics.record(
            List(500) { "anime_$it" to "All about anime" } +
                listOf("kept_out" to "anime", "joined_one" to "anime", "plain" to "Cooking"),
        )

        val excluded = CommunityTopics.excludedForRequest()
        assertTrue(excluded.size <= CommunityTopics.MAX_EXCLUDED)
        assertTrue(excluded.sumOf { it.length + 1 } <= CommunityTopics.MAX_EXCLUDED_CHARACTERS)
        assertFalse("kept_out" in excluded || "joined_one" in excluded || "plain" in excluded)

        val request = redditListingJsonRequest(
            community = "all",
            sort = RedditListingSort.HOT,
            request = RepositoryPageRequest(),
            communityDetail = true,
            excluding = listOf("anime_1", "anime_2"),
        )
        assertEquals(listOf("r", "all-anime_1-anime_2", "hot"), request.pathSegments)

        val asked = mutableListOf<String>()
        dataSource(asked, LISTING).posts(community = "popular", sort = RedditListingSort.HOT)
        assertTrue("Popular is not narrowed by name", asked.single().contains("/r/popular/hot"))
    }

    @Test
    fun theTopicsAreBackedUpBesideTheOtherFiltersAndAnOlderBackupLeavesThem() {
        val filters = ContentFilters().addingTopic("U.S.  Politics").addingTopic("true").addingTopicException("r/AskIndia")
        assertEquals(setOf("u.s. politics", "true"), filters.topics)
        assertEquals(setOf("askindia"), filters.topicExceptions)
        assertEquals(filters, ContentFilters.fromStorageMap(filters.toStorageMap()))
        // "true" is a topic, not a Boolean.
        assertTrue(isFreeTextPreferenceKey(CONTENT_FILTER_TOPICS_KEY))
        assertTrue(isFreeTextPreferenceKey(CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY))

        val current = SubshellSettings(contentFilters = filters)
        val withTopics = SettingsSnapshotCodec.decode(encode(SubshellSettings(contentFilters = ContentFilters().addingTopic("anime"))))
        assertEquals(setOf("anime"), withTopics.settingsRestoredOver(current).contentFilters.topics)

        val older = SettingsSnapshotCodec.decode(
            encode(SubshellSettings()) { it - CONTENT_FILTER_TOPICS_KEY - CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY },
        )
        assertEquals("an older backup says nothing about topics", filters.topics, older.settingsRestoredOver(current).contentFilters.topics)

        val emptied = SettingsSnapshotCodec.decode(encode(SubshellSettings()))
        assertTrue("a backup with an empty list empties it", emptied.settingsRestoredOver(current).contentFilters.topics.isEmpty())
    }

    private fun encode(
        settings: SubshellSettings,
        edit: (Map<String, kotlinx.serialization.json.JsonElement>) -> Map<String, kotlinx.serialization.json.JsonElement> = { it },
    ): String {
        val encoded = SettingsSnapshotCodec.encode(
            SettingsSnapshot(
                id = "backup-318",
                name = "Backup",
                createdAtEpochMillis = 1L,
                appVersion = "1.0.7",
                kind = SnapshotKind.MANUAL,
                deviceId = "device",
                settings = settings,
            ),
        )
        val root = Json.parseToJsonElement(encoded).jsonObject
        return JsonObject(root + ("settings" to JsonObject(edit(root.getValue("settings").jsonObject)))).toString()
    }

    private fun dataSource(asked: MutableList<String>, body: String): RedditListingNetworkDataSource {
        val callFactory = object : Call.Factory {
            private val client = OkHttpClient.Builder()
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

            override fun newCall(request: Request): Call = client.newCall(request)
        }
        return RedditListingNetworkDataSource(
            httpClient = SubshellHttpClient(
                callFactory = callFactory,
                endpoint = NetworkEndpoint.https("https://oauth.reddit.com"),
                json = SubshellNetworkJson.providerJson,
                userAgent = "subshell-test/1.0",
            ),
        )
    }

    private companion object {
        val LISTING = """{"kind":"Listing","data":{"after":null,"children":[
            {"kind":"t3","data":{"id":"1abcde","name":"t3_1abcde","subreddit":"anime_irl","title":"A post","selftext":"x","is_self":true,
             "sr_detail":{"title":"Anime huh","public_description":"Relatable screenshots from anime and manga."}}},
            {"kind":"t3","data":{"id":"1abcdf","name":"t3_1abcdf","subreddit":"kotlin","title":"Flows","selftext":"x","is_self":true,
             "sr_detail":{"title":"Kotlin","public_description":"Discussion about Kotlin."}}}
        ]}}"""
    }
}
