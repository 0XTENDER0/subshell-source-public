package io.github.brealorg.subshell.auth

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.network.reddit.NewestPost
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityCandidate
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityRead
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1 (#319): what the picker
 * draws, from where, and what it never draws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue319RandomCommunityPickerTest {
    private val now = 2_000_000_000L
    private val day = 24L * 60L * 60L
    private val a = "reddit:a"
    private val b = "reddit:b"

    private fun c(name: String, nsfw: Boolean = false, needsCheck: Boolean = true) =
        RandomCommunityCandidate(name, nsfw, needsCheck)

    private class MemoryHistory : RandomCommunityHistory {
        val picks = HashMap<String, MutableList<String>>()
        override fun recent(account: String): List<String> = picks[account].orEmpty()
        override fun add(account: String, community: String) {
            picks.getOrPut(account) { mutableListOf() } += community
        }
    }

    /** Every source returns [offered] unless listed in [failing]; newest posts from [newest]. */
    private class FakeSource(
        var offered: List<RandomCommunityCandidate>,
        val newest: Map<String, NewestPost> = emptyMap(),
        val failing: Set<RandomCommunitySourceKind> = emptySet(),
        val defaultNewest: NewestPost = NewestPost.At(2_000_000_000L - 60L),
    ) : RandomCommunitySource {
        val reads = mutableListOf<Pair<String, RandomCommunitySourceKind>>()
        val searches = mutableListOf<Pair<String, Boolean>>()
        val checks = mutableListOf<String>()

        private fun read(account: String, kind: RandomCommunitySourceKind): RandomCommunityRead {
            reads += account to kind
            return if (kind in failing) RandomCommunityRead.Failed() else RandomCommunityRead.Read(offered)
        }

        override suspend fun search(account: String, query: String, sort: CommunityDiscoverySort, includeOver18: Boolean) =
            read(account, RandomCommunitySourceKind.SEARCH).also { searches += query to includeOver18 }

        override suspend fun recentPostCommunities(account: String) = read(account, RandomCommunitySourceKind.RECENT_POSTS)

        override suspend fun newCommunities(account: String, includeOver18: Boolean) =
            read(account, RandomCommunitySourceKind.NEW_COMMUNITIES)

        override suspend fun newestPost(account: String, community: String): NewestPost {
            checks += community
            return newest[community] ?: defaultNewest
        }
    }

    private fun picker(source: FakeSource, history: RandomCommunityHistory = MemoryHistory(), seed: Int = 7) =
        RandomCommunityPicker(source, history, Random(seed), nowEpochSeconds = { now })

    private suspend fun RandomCommunityPicker.pick(
        account: String = a,
        kind: RandomCommunityKind = RandomCommunityKind.SFW,
        excluded: Set<String> = emptySet(),
        hiddenLanguage: Set<String> = emptySet(),
    ) = pick(account, kind, { it in excluded }, { it in hiddenLanguage })

    @Test
    fun theSfwButtonNeverDrawsAnNsfwCommunityAndTheNsfwButtonOnlyThose() = runBlocking {
        val source = FakeSource(offered = listOf(c("plain1"), c("adult1", nsfw = true), c("plain2"), c("adult2", nsfw = true)))
        val picker = picker(source)
        val sfw = List(2) { (picker.pick() as RandomCommunityPick.Found).name }
        val nsfw = List(2) { (picker.pick(kind = RandomCommunityKind.NSFW) as RandomCommunityPick.Found).name }

        assertEquals(setOf("plain1", "plain2"), sfw.toSet())
        assertEquals(setOf("adult1", "adult2"), nsfw.toSet())
        // NSFW searches ask Reddit for over-18 results and add nsfw:yes; SFW ones never do.
        assertTrue(source.searches.filter { it.second }.all { it.first.endsWith(" nsfw:yes") })
        assertTrue(source.searches.filterNot { it.second }.none { it.first.contains("nsfw") })
    }

    @Test
    fun theLatestPicksAreNotRepeatedWhileOthersAreLeft() = runBlocking {
        val names = List(10) { "c$it" }
        val picker = picker(FakeSource(offered = names.map { c(it, needsCheck = false) }))

        val picks = List(10) { (picker.pick() as RandomCommunityPick.Found).name }

        assertEquals(names.toSet(), picks.toSet())
    }

    @Test
    fun aDrawIsNotWeightedAndUsesEverySource() = runBlocking {
        val counts = HashMap<String, Int>()
        val sources = HashSet<RandomCommunitySourceKind>()
        repeat(300) { seed ->
            val source = FakeSource(offered = listOf(c("big", needsCheck = false), c("tiny", needsCheck = false)))
            val name = (picker(source, seed = seed).pick() as RandomCommunityPick.Found).name
            counts[name] = (counts[name] ?: 0) + 1
            sources += source.reads.map { it.second }
        }
        // Uniform: both near 150 of 300.
        assertTrue(counts.toString(), counts.values.all { it in 110..190 })
        assertEquals(RandomCommunitySourceKind.entries.toSet(), sources)
    }

    @Test
    fun nothingToSeeIsNeverDrawnButSmallIsAndRAllIsNotChecked() = runBlocking {
        val source = FakeSource(
            offered = listOf(
                c("quiet"), c("empty"), c("closed"), c("smallalive"), c("fromall", needsCheck = false),
            ),
            newest = mapOf(
                "quiet" to NewestPost.At(now - 31 * day),
                "empty" to NewestPost.None,
                "closed" to NewestPost.Unavailable,
                "smallalive" to NewestPost.At(now - 29 * day),
            ),
        )
        val picker = picker(source)
        val drawn = List(2) { (picker.pick() as RandomCommunityPick.Found).name }

        assertEquals(setOf("smallalive", "fromall"), drawn.toSet())
        assertFalse("fromall" in source.checks)
    }

    @Test
    fun aPrefilledPoolMakesTheTapAskRedditNothing() = runBlocking {
        val source = FakeSource(offered = List(5) { c("c$it") })
        val picker = picker(source)
        picker.prefill(a, RandomCommunityKind.SFW, { false }, { false })
        val reads = source.reads.size
        val checks = source.checks.size

        assertTrue(picker.pick() is RandomCommunityPick.Found)
        assertEquals(reads, source.reads.size)
        assertEquals(checks, source.checks.size)
    }

    @Test
    fun aRefillIsBoundedAndARateLimitStopsIt() = runBlocking {
        val many = FakeSource(offered = List(50) { c("c$it") }, defaultNewest = NewestPost.At(now - 90 * day))
        picker(many).prefill(a, RandomCommunityKind.SFW, { false }, { false })
        assertEquals(RANDOM_COMMUNITY_MAX_CHECKS, many.checks.size)

        val limited = FakeSource(offered = List(50) { c("c$it") }, defaultNewest = NewestPost.Failed(rateLimited = true))
        picker(limited).prefill(a, RandomCommunityKind.SFW, { false }, { false })
        assertEquals(1, limited.checks.size)
    }

    @Test
    fun aFailedSourceDoesNotStopTheOthersAndNoneIsNotAFailure() = runBlocking {
        val oneFails = FakeSource(offered = listOf(c("found")), failing = setOf(RandomCommunitySourceKind.SEARCH))
        repeat(10) { seed ->
            assertEquals(RandomCommunityPick.Found("found"), picker(oneFails, seed = seed).pick())
        }

        val allFail = FakeSource(offered = listOf(c("found")), failing = RandomCommunitySourceKind.entries.toSet())
        assertEquals(RandomCommunityPick.Failed, picker(allFail).pick())

        val noneOffered = FakeSource(offered = listOf(c("adult", nsfw = true)))
        assertEquals(RandomCommunityPick.NoneOffered(communitiesRead = 0), picker(noneOffered).pick())
    }

    @Test
    fun hiddenMutedProfilesAndLeftOutLanguagesAreNeverDrawn() = runBlocking {
        val source = FakeSource(offered = listOf(c("hidden"), c("u_someone"), c("norsk"), c("kept")))
        val picker = picker(source)
        assertEquals(RandomCommunityPick.Found("kept"), picker.pick(excluded = setOf("hidden"), hiddenLanguage = setOf("norsk")))
        // "kept" is now a latest pick, and nothing else may be drawn.
        assertTrue(picker.pick(excluded = setOf("hidden"), hiddenLanguage = setOf("norsk")) !is RandomCommunityPick.Found)

        val onlyNorsk = FakeSource(offered = listOf(c("norsk")))
        assertEquals(
            RandomCommunityPick.NoneInShownLanguages,
            picker(onlyNorsk).pick(hiddenLanguage = setOf("norsk")),
        )
    }

    @Test
    fun anAccountNeverUsesAnotherAccountsPoolOrHistory() = runBlocking {
        val source = FakeSource(offered = listOf(c("one", needsCheck = false), c("two", needsCheck = false)))
        val history = MemoryHistory()
        val picker = picker(source, history)
        picker.prefill(a, RandomCommunityKind.SFW, { false }, { false })
        val readsBefore = source.reads.size

        picker.pick(account = b)

        assertTrue("b filled its own pool", source.reads.drop(readsBefore).all { it.first == b })
        assertTrue(history.recent(a).isEmpty())
        assertEquals(1, history.recent(b).size)
    }

    @Test
    fun theHistoryIsKeptOnTheDeviceSealedAndBounded() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val preferences = context.getSharedPreferences("issue319-history", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        val store = RandomCommunityHistoryStore({ preferences }, limit = 3)
        listOf("one", "two", "three", "four").forEach { store.add(a, it) }
        store.add(b, "other")

        val reopened = RandomCommunityHistoryStore({ preferences }, limit = 3)
        assertEquals(listOf("two", "three", "four"), reopened.recent(a))
        assertEquals(listOf("other"), reopened.recent(b))
        assertTrue(
            io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences.isSealedKey(
                io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences.DEVICE_PREFERENCES_NAME,
                randomCommunityPicksKey(a),
            ),
        )
    }
}
