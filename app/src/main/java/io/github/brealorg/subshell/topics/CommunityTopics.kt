package io.github.brealorg.subshell.topics

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.brealorg.subshell.ui.communityTopicMatch
import java.util.Locale

// ISSUE318_A_COMMUNITY_IS_HIDDEN_BY_WHAT_IT_SAYS_IT_IS_V1 (#318, owner): the
// topic filter hides a community whose own title or short description names
// one of the reader's topics, in feeds that mix communities. Measured before
// building (reports/2026-11-26-random-and-topic-probe.md): Reddit sends that
// text with every post when a listing asks for sr_detail; the sidebar names
// topics in its rules ("no anime") and is not used; Reddit's own category is
// mostly empty.
//
// What a community says about itself is kept here, per name, on this device
// only (never in a backup), so cached feeds are filtered after a restart and
// the settings can show which communities a topic would hide. It is not part
// of the cached post (the cache codec is untouched).
object CommunityTopics {
    const val MAX_COMMUNITIES = 1_000
    const val MAX_TEXT_LENGTH = 200

    /** The texts are written at most this often; a cut-off batch is read again with the next page. */
    const val SAVE_INTERVAL_MS = 30_000L

    /** At most this many names go into one r/all request (ISSUE318_REDDIT_LEAVES_OUT_HIDDEN_COMMUNITIES_V1). */
    const val MAX_EXCLUDED = 400

    /** Measured: 800 names (9 806 characters) got HTTP 414; 400 (4 935) worked. */
    const val MAX_EXCLUDED_CHARACTERS = 4_500

    private val lock = Any()
    private val texts = LinkedHashMap<String, String>(256, 0.75f, true)
    private var loaded = false
    private var lastSaveMs = 0L

    /** The clock for the save interval; tests replace it. */
    @Volatile
    var nowMs: () -> Long = System::currentTimeMillis

    /** Where the texts are kept; set by the application, absent in plain tests. */
    @Volatile
    var store: (() -> SharedPreferences)? = null

    @Volatile
    var topics: Set<String> = emptySet()
        private set

    @Volatile
    var exceptions: Set<String> = emptySet()
        private set

    @Volatile
    var joined: Set<String> = emptySet()
        private set

    /** Bumped when texts arrive or the filter changes, so feeds and settings look again. */
    var revision by mutableIntStateOf(0)
        private set

    /** Whether listings should carry each community's text. */
    val active: Boolean get() = topics.isNotEmpty()

    fun configure(topics: Set<String>, exceptions: Set<String>, joined: Set<String>) {
        val lowerJoined = joined.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        if (topics == this.topics && exceptions == this.exceptions && lowerJoined == this.joined) return
        this.topics = topics
        this.exceptions = exceptions
        this.joined = lowerJoined
        revision += 1
    }

    /** Keeps what [entries] (name to title + short description) say about themselves. */
    fun record(entries: List<Pair<String, String>>) {
        if (entries.isEmpty()) return
        synchronized(lock) {
            loadLocked()
            entries.forEach { (name, text) ->
                texts[name.lowercase(Locale.ROOT)] = text.replace('\n', ' ').replace('\t', ' ').take(MAX_TEXT_LENGTH)
            }
            while (texts.size > MAX_COMMUNITIES) texts.remove(texts.keys.first())
            saveLocked()
        }
        revision += 1
    }

    fun text(community: String): String? = synchronized(lock) {
        loadLocked()
        texts[community.lowercase(Locale.ROOT)]
    }

    /** The topic that names [community], ignoring exceptions and membership; null when none. */
    fun matchingTopic(community: String): String? {
        val current = topics
        if (current.isEmpty()) return null
        return communityTopicMatch(community, text(community), current)
    }

    /**
     * Whether the topic filter hides [community]: a topic names it, it is not
     * one the reader joined, and the reader has not kept it out of the filter.
     */
    fun hides(community: String): Boolean {
        val name = community.lowercase(Locale.ROOT)
        if (topics.isEmpty() || name in joined || name in exceptions) return false
        return matchingTopic(name) != null
    }

    /** Every community whose text is known, for the settings preview. */
    fun knownTexts(): List<Pair<String, String>> = synchronized(lock) {
        loadLocked()
        texts.entries.map { it.key to it.value }
    }

    /** The hidden communities an r/all request leaves out, newest seen first, within Reddit's limits. */
    fun excludedForRequest(): List<String> {
        if (topics.isEmpty()) return emptyList()
        val names = synchronized(lock) {
            loadLocked()
            texts.keys.reversed()
        }
        val out = mutableListOf<String>()
        var length = 0
        for (name in names) {
            if (out.size >= MAX_EXCLUDED) break
            if (!REDDIT_NAME.matches(name) || !hides(name)) continue
            if (length + name.length + 1 > MAX_EXCLUDED_CHARACTERS) break
            out += name
            length += name.length + 1
        }
        return out
    }

    /** For tests: forget everything. */
    fun clear() {
        synchronized(lock) {
            texts.clear()
            loaded = false
            lastSaveMs = 0L
        }
        topics = emptySet()
        exceptions = emptySet()
        joined = emptySet()
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val stored = runCatching { store?.invoke()?.getString(TEXTS_KEY, null) }.getOrNull() ?: return
        stored.lineSequence().forEach { line ->
            val name = line.substringBefore('\t', "")
            if (name.isNotEmpty()) texts[name] = line.substringAfter('\t')
        }
    }

    private fun saveLocked() {
        val now = nowMs()
        if (lastSaveMs != 0L && now - lastSaveMs < SAVE_INTERVAL_MS) return
        lastSaveMs = now
        val preferences = runCatching { store?.invoke() }.getOrNull() ?: return
        preferences.edit().putString(TEXTS_KEY, texts.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    }

    const val TEXTS_KEY = "texts.v1"
    const val PREFERENCES_NAME = "subshell_community_topics"

    private val REDDIT_NAME = Regex("[a-z0-9_]{2,21}")
}
