package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.network.reddit.NewestPost
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityRead
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

// ISSUE319_A_RANDOM_COMMUNITY_IS_REALLY_RANDOM_V1 (#319, owner): one picker
// and one kind of pool for "Random community" and "Random NSFW community".
// - Sources: a community search on random text, the communities behind the
//   newest posts in r/all, and new communities; each refill draws a source
//   at random, not the one used last, so the pool is a mix.
// - Fair: a pick is drawn uniformly from the pool; no weighting by size.
// - No repeats: the latest picks of the account (RANDOM_COMMUNITY_HISTORY_SIZE)
//   are skipped.
// - Nothing to see is skipped, small is not: a community whose newest post is
//   older than RANDOM_COMMUNITY_MAX_QUIET_DAYS, or that has none, or that
//   Reddit refuses, is never drawn. There is no minimum number of members.
// - Fast: the pool is filled ahead of the tap ([prefill]); a refill is bounded
//   (one listing read plus at most RANDOM_COMMUNITY_MAX_CHECKS checks) and stops
//   on a rate limit.

internal const val RANDOM_COMMUNITY_HISTORY_SIZE = 200
internal const val RANDOM_COMMUNITY_MAX_QUIET_DAYS = 30L
internal const val RANDOM_COMMUNITY_MAX_CHECKS = 8
internal const val RANDOM_COMMUNITY_ADDED_PER_REFILL = 5
internal const val RANDOM_COMMUNITY_LOW_POOL = 2
internal const val RANDOM_COMMUNITY_MAX_REFILLS_PER_TAP = 3

/** Reddit's reads behind the picker; the real one is RedditRandomCommunityLoader. */
internal interface RandomCommunitySource {
    suspend fun search(
        account: String,
        query: String,
        sort: CommunityDiscoverySort,
        includeOver18: Boolean,
    ): RandomCommunityRead

    suspend fun recentPostCommunities(account: String): RandomCommunityRead

    suspend fun newCommunities(account: String, includeOver18: Boolean): RandomCommunityRead

    suspend fun newestPost(account: String, community: String): NewestPost
}

/** The latest picks per account, kept on the device. */
internal interface RandomCommunityHistory {
    fun recent(account: String): List<String>

    fun add(account: String, community: String)
}

internal enum class RandomCommunitySourceKind { SEARCH, RECENT_POSTS, NEW_COMMUNITIES }

/** A short text of one or two random syllables, so a search lands somewhere new each time. */
internal fun randomCommunitySearchText(random: Random): String {
    val consonants = "bcdfghjklmnprstvwyz"
    val vowels = "aeiou"
    val endings = listOf("", "n", "r", "l", "s", "t")
    fun syllable() = "${consonants[random.nextInt(consonants.length)]}${vowels[random.nextInt(vowels.length)]}" +
        endings[random.nextInt(endings.size)]
    return if (random.nextBoolean()) syllable() else syllable() + syllable()
}

internal class RandomCommunityPicker(
    private val source: RandomCommunitySource,
    private val history: RandomCommunityHistory,
    private val random: Random = Random.Default,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private data class PoolKey(val account: String, val kind: RandomCommunityKind)

    private val lock = Mutex()
    private val pools = HashMap<PoolKey, MutableList<String>>()
    private val lastSource = HashMap<PoolKey, RandomCommunitySourceKind>()

    /** What one refill found; the counts say why a pick came back empty. */
    private data class Refill(val answered: Boolean, val read: Int, val hiddenByLanguage: Int)

    /** Fills the pool of [kind] for [account] ahead of a tap, when it runs low. */
    suspend fun prefill(account: String, kind: RandomCommunityKind, isExcluded: (String) -> Boolean, hidesLanguage: (String) -> Boolean) {
        lock.withLock {
            val key = PoolKey(account, kind)
            if (pools[key].orEmpty().size < RANDOM_COMMUNITY_LOW_POOL) refill(key, isExcluded, hidesLanguage)
        }
    }

    /**
     * A random community of [kind] for [account]: [isExcluded] are the reader's
     * hidden and muted communities, [hidesLanguage] those in a left-out language.
     */
    suspend fun pick(
        account: String,
        kind: RandomCommunityKind,
        isExcluded: (String) -> Boolean,
        hidesLanguage: (String) -> Boolean,
    ): RandomCommunityPick = lock.withLock {
        val key = PoolKey(account, kind)
        var answered = 0
        var failed = 0
        var read = 0
        var hiddenByLanguage = 0
        var refills = 0
        while (usable(key, isExcluded, hidesLanguage).isEmpty() && refills < RANDOM_COMMUNITY_MAX_REFILLS_PER_TAP) {
            refills += 1
            val refill = refill(key, isExcluded, hidesLanguage)
            if (refill.answered) answered += 1 else failed += 1
            read += refill.read
            hiddenByLanguage += refill.hiddenByLanguage
        }
        val choices = usable(key, isExcluded, hidesLanguage)
        if (choices.isEmpty()) {
            return@withLock when {
                answered == 0 -> RandomCommunityPick.Failed
                hiddenByLanguage > 0 && read == hiddenByLanguage -> RandomCommunityPick.NoneInShownLanguages
                failed > 0 -> RandomCommunityPick.Failed
                else -> RandomCommunityPick.NoneOffered(communitiesRead = read)
            }
        }
        val picked = choices[random.nextInt(choices.size)]
        pools[key]?.removeAll { it.equals(picked, ignoreCase = true) }
        history.add(account, picked)
        RandomCommunityPick.Found(picked)
    }

    /** Drops another account's pools, so a switch never uses them. */
    suspend fun keepOnly(account: String?) {
        lock.withLock {
            pools.keys.removeAll { it.account != account }
            lastSource.keys.removeAll { it.account != account }
        }
    }

    private fun usable(key: PoolKey, isExcluded: (String) -> Boolean, hidesLanguage: (String) -> Boolean): List<String> {
        val recent = history.recent(key.account).map(String::lowercase).toSet()
        val pool = pools.getOrPut(key) { mutableListOf() }
        pool.removeAll { name -> name.lowercase() in recent || isExcluded(name) || hidesLanguage(name) }
        return pool.toList()
    }

    private suspend fun refill(key: PoolKey, isExcluded: (String) -> Boolean, hidesLanguage: (String) -> Boolean): Refill {
        val sourceKind = RandomCommunitySourceKind.entries.filter { it != lastSource[key] }.let { it[random.nextInt(it.size)] }
        lastSource[key] = sourceKind
        val nsfw = key.kind == RandomCommunityKind.NSFW
        val read = when (sourceKind) {
            RandomCommunitySourceKind.SEARCH -> source.search(
                account = key.account,
                // Measured: "nsfw:yes" turns a random search from about a fifth NSFW into most.
                query = randomCommunitySearchText(random) + if (nsfw) " nsfw:yes" else "",
                sort = CommunityDiscoverySort.entries[random.nextInt(CommunityDiscoverySort.entries.size)],
                includeOver18 = nsfw,
            )
            RandomCommunitySourceKind.RECENT_POSTS -> source.recentPostCommunities(key.account)
            RandomCommunitySourceKind.NEW_COMMUNITIES -> source.newCommunities(key.account, includeOver18 = nsfw)
        }
        val candidates = (read as? RandomCommunityRead.Read)?.candidates ?: return Refill(false, 0, 0)
        val recent = history.recent(key.account).map(String::lowercase).toSet()
        val pool = pools.getOrPut(key) { mutableListOf() }
        val inPool = pool.map(String::lowercase).toSet()
        val ofKind = candidates
            .filter { it.nsfw == nsfw }
            // A user profile is not a community.
            .filterNot { it.name.startsWith("u_", ignoreCase = true) }
            .distinctBy { it.name.lowercase() }
            .filterNot { it.name.lowercase() in recent || it.name.lowercase() in inPool || isExcluded(it.name) }
        val hiddenByLanguage = ofKind.count { hidesLanguage(it.name) }
        val wanted = ofKind.filterNot { hidesLanguage(it.name) }.shuffled(random)
        var checks = 0
        var added = 0
        for (candidate in wanted) {
            if (added >= RANDOM_COMMUNITY_ADDED_PER_REFILL) break
            if (candidate.needsCheck) {
                if (checks >= RANDOM_COMMUNITY_MAX_CHECKS) break
                checks += 1
                when (val newest = source.newestPost(key.account, candidate.name)) {
                    is NewestPost.At -> if (!isRecent(newest)) continue
                    NewestPost.None, NewestPost.Unavailable -> continue
                    is NewestPost.Failed -> if (newest.rateLimited) break else continue
                }
            }
            pool += candidate.name
            added += 1
        }
        return Refill(true, ofKind.size, hiddenByLanguage)
    }

    private fun isRecent(newest: NewestPost.At): Boolean =
        nowEpochSeconds() - newest.epochSeconds <= RANDOM_COMMUNITY_MAX_QUIET_DAYS * 24L * 60L * 60L
}
