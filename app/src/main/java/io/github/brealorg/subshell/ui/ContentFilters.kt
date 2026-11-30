package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.components.redditFlairFallbackText
import java.util.Locale

enum class ContentFilterType(
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val singularLabelRes: Int,
    val storageKey: String,
    @androidx.annotation.StringRes val placeholderRes: Int,
    @androidx.annotation.StringRes val descriptionRes: Int,
) {
    WORD(
        labelRes = R.string.content_filter_word_label,
        singularLabelRes = R.string.content_filter_word_singular_label,
        storageKey = "content_filter_words",
        placeholderRes = R.string.content_filter_word_placeholder,
        descriptionRes = R.string.content_filter_word_description,
    ),
    COMMUNITY(
        labelRes = R.string.content_filter_community_label,
        singularLabelRes = R.string.content_filter_community_singular_label,
        storageKey = "content_filter_communities",
        placeholderRes = R.string.content_filter_community_placeholder,
        descriptionRes = R.string.content_filter_community_description,
    ),
    USER(
        labelRes = R.string.content_filter_user_label,
        singularLabelRes = R.string.content_filter_user_singular_label,
        storageKey = "content_filter_users",
        placeholderRes = R.string.content_filter_user_placeholder,
        descriptionRes = R.string.content_filter_user_description,
    ),
    DOMAIN(
        labelRes = R.string.content_filter_domain_label,
        singularLabelRes = R.string.content_filter_domain_singular_label,
        storageKey = "content_filter_domains",
        placeholderRes = R.string.content_filter_domain_placeholder,
        descriptionRes = R.string.content_filter_domain_description,
    ),
    FLAIR(
        labelRes = R.string.content_filter_flair_label,
        singularLabelRes = R.string.content_filter_flair_singular_label,
        storageKey = "content_filter_flairs",
        placeholderRes = R.string.content_filter_flair_placeholder,
        descriptionRes = R.string.content_filter_flair_description,
    ),
    ;

    // CONTENTFILTER03_COMMUNITY_SCOPED_FILTERS_V1: rules that apply only in
    // one community live under their own key, so the global key and older
    // readers of it are untouched.
    val scopedStorageKey: String get() = "${storageKey}_scoped"

    /** A community rule scoped to a community would hide that whole page. */
    val scopable: Boolean get() = this != COMMUNITY
}

/** A filter rule that applies only to posts in [community]. */
data class ScopedContentFilter(
    val type: ContentFilterType,
    val value: String,
    val community: String,
)

data class ContentFilters(
    val words: Set<String> = emptySet(),
    val communities: Set<String> = emptySet(),
    val users: Set<String> = emptySet(),
    val domains: Set<String> = emptySet(),
    val flairs: Set<String> = emptySet(),
    val scoped: Set<ScopedContentFilter> = emptySet(),
    // ISSUE318_A_COMMUNITY_IS_HIDDEN_BY_WHAT_IT_SAYS_IT_IS_V1 (#318): words or
    // phrases matched against a community's own title and short description
    // (CommunityTopics), and communities the reader keeps out of that match.
    val topics: Set<String> = emptySet(),
    val topicExceptions: Set<String> = emptySet(),
) {
    val size: Int
        get() = words.size + communities.size + users.size + domains.size + flairs.size + scoped.size + topics.size

    fun addingTopic(rawValue: String): ContentFilters {
        val value = normalizeTopicFilterValue(rawValue)
        return if (value.isEmpty()) this else copy(topics = topics + value)
    }

    fun removingTopic(rawValue: String): ContentFilters = copy(topics = topics - normalizeTopicFilterValue(rawValue))

    fun addingTopicException(rawCommunity: String): ContentFilters {
        val community = normalizeContentFilterValue(ContentFilterType.COMMUNITY, rawCommunity)
        return if (isValidContentFilterCommunity(community)) copy(topicExceptions = topicExceptions + community) else this
    }

    fun removingTopicException(rawCommunity: String): ContentFilters =
        copy(topicExceptions = topicExceptions - normalizeContentFilterValue(ContentFilterType.COMMUNITY, rawCommunity))

    fun scopedEntries(type: ContentFilterType): List<ScopedContentFilter> =
        scoped.filter { rule -> rule.type == type }.sortedWith(compareBy({ it.community }, { it.value }))

    fun addingScoped(type: ContentFilterType, rawValue: String, rawCommunity: String): ContentFilters {
        if (!type.scopable) return adding(type, rawValue)
        val value = normalizeContentFilterValue(type, rawValue)
        val community = normalizeContentFilterValue(ContentFilterType.COMMUNITY, rawCommunity)
        // CONTENTFILTER06_SCOPED_RULE_NEEDS_VALID_COMMUNITY_V1: a scoped rule
        // with a community that cannot match is refused, never widened to a
        // global rule.
        if (value.isEmpty() || !isValidContentFilterCommunity(community)) return this
        return copy(scoped = scoped + ScopedContentFilter(type, value, community))
    }

    fun removingScoped(type: ContentFilterType, rawValue: String, rawCommunity: String): ContentFilters {
        val rule = ScopedContentFilter(
            type = type,
            value = normalizeContentFilterValue(type, rawValue),
            community = normalizeContentFilterValue(ContentFilterType.COMMUNITY, rawCommunity),
        )
        return copy(scoped = scoped - rule)
    }

    fun entries(type: ContentFilterType): Set<String> = when (type) {
        ContentFilterType.WORD -> words
        ContentFilterType.COMMUNITY -> communities
        ContentFilterType.USER -> users
        ContentFilterType.DOMAIN -> domains
        ContentFilterType.FLAIR -> flairs
    }

    fun adding(type: ContentFilterType, rawValue: String): ContentFilters {
        val value = normalizeContentFilterValue(type, rawValue)
        if (value.isEmpty()) return this
        if (type == ContentFilterType.COMMUNITY && !isValidContentFilterCommunity(value)) return this
        val updated = entries(type) + value
        return withEntries(type, updated)
    }

    fun removing(type: ContentFilterType, rawValue: String): ContentFilters {
        val value = normalizeContentFilterValue(type, rawValue)
        return withEntries(type, entries(type) - value)
    }

    fun hides(post: Post): Boolean {
        val match = ContentFilterMatch(post)
        return hidesCrosspostSource(post) ||
            match.community in communities ||
            users.any { filter -> match.matches(ContentFilterType.USER, filter) } ||
            flairs.any { filter -> match.matches(ContentFilterType.FLAIR, filter) } ||
            domains.any { filter -> match.matches(ContentFilterType.DOMAIN, filter) } ||
            words.any { filter -> match.matches(ContentFilterType.WORD, filter) } ||
            scoped.any { rule -> rule.community == match.community && match.matches(rule.type, rule.value) }
    }

    // LOWUI_FILTERS_SEE_THE_CROSSPOST_SOURCE_V1 (OCB-080): a crosspost shows
    // the source post; a filtered community or user of the source hides it
    // wherever it was crossposted to.
    private fun hidesCrosspostSource(post: Post): Boolean {
        val source = post.crosspost ?: return false
        val sourceCommunity = normalizeContentFilterValue(ContentFilterType.COMMUNITY, source.community)
        val sourceUser = normalizeContentFilterValue(ContentFilterType.USER, source.author)
        return (sourceCommunity.isNotEmpty() && sourceCommunity in communities) ||
            (sourceUser.isNotEmpty() && sourceUser in users)
    }

    // CONTENTFILTER02_EVERY_FEED_SURFACE_V1: a community filter keeps that
    // community out of feeds; on the community's own page it does not apply,
    // or the page would be empty. Every other rule applies there too.
    fun hidesOnCommunityPage(post: Post, communityName: String): Boolean =
        copy(
            communities = communities - normalizeContentFilterValue(ContentFilterType.COMMUNITY, communityName),
        ).hides(post)

    fun toStorageMap(): Map<String, String> = ContentFilterType.entries.flatMap { type ->
        listOf(
            type.storageKey to encodeContentFilterEntries(entries(type)),
            type.scopedStorageKey to encodeScopedContentFilterEntries(scopedEntries(type)),
        )
    }.toMap() + mapOf(
        CONTENT_FILTER_TOPICS_KEY to encodeContentFilterEntries(topics),
        CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY to encodeContentFilterEntries(topicExceptions),
    )

    private fun withEntries(type: ContentFilterType, entries: Set<String>): ContentFilters = when (type) {
        ContentFilterType.WORD -> copy(words = entries)
        ContentFilterType.COMMUNITY -> copy(communities = entries)
        ContentFilterType.USER -> copy(users = entries)
        ContentFilterType.DOMAIN -> copy(domains = entries)
        ContentFilterType.FLAIR -> copy(flairs = entries)
    }

    companion object {
        fun fromStorageMap(values: Map<String, String>): ContentFilters {
            fun entries(type: ContentFilterType): Set<String> = decodeContentFilterEntries(
                type = type,
                encoded = values[type.storageKey].orEmpty(),
            )
            return ContentFilters(
                words = entries(ContentFilterType.WORD),
                communities = entries(ContentFilterType.COMMUNITY),
                users = entries(ContentFilterType.USER),
                domains = entries(ContentFilterType.DOMAIN),
                flairs = entries(ContentFilterType.FLAIR),
                scoped = ContentFilterType.entries
                    .filter(ContentFilterType::scopable)
                    .flatMap { type ->
                        decodeScopedContentFilterEntries(type, values[type.scopedStorageKey].orEmpty())
                    }
                    .toSet(),
                topics = values[CONTENT_FILTER_TOPICS_KEY].orEmpty().lineSequence()
                    .map(::normalizeTopicFilterValue)
                    .filter(String::isNotEmpty)
                    .toCollection(linkedSetOf()),
                topicExceptions = values[CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY].orEmpty().lineSequence()
                    .map { normalizeContentFilterValue(ContentFilterType.COMMUNITY, it) }
                    .filter(::isValidContentFilterCommunity)
                    .toCollection(linkedSetOf()),
            )
        }
    }
}

// ISSUE318: stored and backed up beside the other filter lists, as settings
// keys (BACKUP07: a backup without them leaves the lists as they are; an
// empty one empties them). Sealed at rest by the content_filter_ prefix.
const val CONTENT_FILTER_TOPICS_KEY = "content_filter_topics"
const val CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY = "content_filter_topic_exceptions"

/** Every key that holds a content filter list, for storage, backup and the free-text rule. */
val CONTENT_FILTER_STORAGE_KEYS: List<String>
    get() = ContentFilterType.entries.flatMap { type -> listOf(type.storageKey, type.scopedStorageKey) } +
        listOf(CONTENT_FILTER_TOPICS_KEY, CONTENT_FILTER_TOPIC_EXCEPTIONS_KEY)

internal fun normalizeTopicFilterValue(rawValue: String): String =
    contentFilterInputWithoutControlCharacters(rawValue).trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

/**
 * ISSUE318_A_NEGATION_IS_NOT_A_TOPIC_V1: the first of [topics] that [text]
 * (a community's title and short description) names as a whole word or
 * phrase, or null. A mention after "no", "non", "not", "without", "free of"
 * or "zero" (within a few words) does not count: measured on r/all, "No
 * politics", "non-political" and "without the politics" were all such
 * communities.
 */
internal fun topicFilterMatch(text: String, topics: Collection<String>): String? {
    val lower = text.lowercase(Locale.ROOT)
    return topics.firstOrNull { topic -> mentionsTopic(lower, topic) }
}

private fun mentionsTopic(text: String, topic: String): Boolean {
    if (topic.isEmpty()) return false
    var from = 0
    while (true) {
        val index = text.indexOf(topic, from)
        if (index < 0) return false
        val before = text.getOrNull(index - 1)
        val after = text.getOrNull(index + topic.length)
        // "non-political" is "non" + "political": a hyphen before the topic is
        // a boundary, so the negation check below sees "non".
        val startsAtBoundary = before == null || !before.isLetterOrDigit() || !topic.first().isLetterOrDigit()
        val endsAtBoundary = after == null || !after.isLetterOrDigit() || !topic.last().isLetterOrDigit()
        if (startsAtBoundary && endsAtBoundary && !negated(text.substring(0, index))) return true
        from = index + 1
    }
}

/**
 * ISSUE318_A_COMMUNITYS_NAME_COUNTS_TOO_V1: the first of [topics] that
 * [community] says it is about, in its title and short description ([text],
 * when known) or inside its own name ("IndiaMemes", "Animemes"). Measured on
 * 1 077 r/all and Popular communities: the name raised the share of Indian
 * posts hidden by "india" from 42 % to 70 % with no new wrong hit. A name
 * matches only a topic of [MIN_TOPIC_LETTERS_IN_A_NAME] letters or more
 * ("desi" is inside "designporn") and not right after "no", "non", "not",
 * "without" or "zero" ("NonPoliticalTwitter").
 */
internal fun communityTopicMatch(community: String, text: String?, topics: Collection<String>): String? =
    text?.let { topicFilterMatch(it, topics) } ?: topicInCommunityName(community, topics)

private fun topicInCommunityName(community: String, topics: Collection<String>): String? =
    topics.firstOrNull { topic -> nameMentions(community, topic.filter(Char::isLetterOrDigit)) }

private fun nameMentions(community: String, letters: String): Boolean {
    if (letters.length < MIN_TOPIC_LETTERS_IN_A_NAME) return false
    val name = community.lowercase(Locale.ROOT)
    var index = name.indexOf(letters)
    while (index >= 0) {
        val before = name.substring(0, index)
        val negatedHere = NAME_NEGATIONS.any { negation ->
            before.endsWith(negation) && negationStartsAWord(community, index - negation.length)
        }
        if (!negatedHere) return true
        index = name.indexOf(letters, index + 1)
    }
    return false
}

/**
 * CONTENTFILTERAUDIT01_A_WORD_ENDING_IN_NO_IS_NOT_A_NEGATION_V1: "LatinoPolitics",
 * "CasinoPolitics" and "TechnoAnime" end a word in "no"; a negation starts its own word: at the
 * start, after a non-letter, or with a capital ("NoPolitics", "AskNoPolitics",
 * "NonPoliticalTwitter"). A name in one letter case says nothing about its words and
 * keeps the older reading (a negation).
 */
private fun negationStartsAWord(community: String, at: Int): Boolean {
    if (at <= 0) return true
    val previous = community[at - 1]
    if (!previous.isLetterOrDigit()) return true
    val mixedCase = community.any(Char::isUpperCase) && community.any(Char::isLowerCase)
    return !mixedCase || community[at].isUpperCase()
}

internal const val MIN_TOPIC_LETTERS_IN_A_NAME = 5

private val NAME_NEGATIONS = listOf("no", "non", "not", "without", "zero")

// CONTENTFILTERAUDIT01_A_NEGATION_ENDS_AT_ITS_SENTENCE_V1: the words between a negation and the
// topic stay inside one sentence: "No spam. Politics news" and "No Context | Anime clips"
// mention the topic without negating it.
private val TOPIC_NEGATION = Regex("""\b(no|non|not|without|zero|free of)\b[\s\-]*(?:[^\s.!?|,;:]+\s+){0,2}$""")

private fun negated(textBefore: String): Boolean = TOPIC_NEGATION.containsMatchIn(textBefore.takeLast(40))

fun contentFilterSummary(filters: ContentFilters): UiText = when (filters.size) {
    0 -> UiText.Resource(R.string.scr_no_active_filters)
    else -> UiText.Plural(R.plurals.filters_active_hidden_locally, filters.size, filters.size)
}

private fun encodeContentFilterEntries(entries: Set<String>): String =
    entries.sorted().joinToString("\n")

/** One rule per line: community, a tab, the value. */
private fun encodeScopedContentFilterEntries(entries: List<ScopedContentFilter>): String =
    entries.joinToString("\n") { rule -> "${rule.community}\t${rule.value}" }

private fun decodeScopedContentFilterEntries(
    type: ContentFilterType,
    encoded: String,
): List<ScopedContentFilter> = encoded
    .lineSequence()
    .mapNotNull { line ->
        val community = normalizeContentFilterValue(ContentFilterType.COMMUNITY, line.substringBefore('\t', ""))
        val value = normalizeContentFilterValue(type, line.substringAfter('\t', ""))
        ScopedContentFilter(type, value, community).takeIf { community.isNotEmpty() && value.isNotEmpty() }
    }
    .toList()

/** A post's values in the form filters compare them. */
private class ContentFilterMatch(post: Post) {
    val community = normalizeContentFilterValue(ContentFilterType.COMMUNITY, post.community)
    private val user = normalizeContentFilterValue(ContentFilterType.USER, post.author)
    private val domain = post.domain
        ?.let { normalizeContentFilterValue(ContentFilterType.DOMAIN, it) }
        .orEmpty()
    private val flair = post.flair
        ?.let { normalizeContentFilterValue(ContentFilterType.FLAIR, it) }
        .orEmpty()

    // ISSUE44_POST_FLAIR_RICHTEXT_V1: ":upvote:Outfit Check" is also "Outfit Check".
    private val visibleFlair = post.flair
        ?.let(::redditFlairFallbackText)
        ?.let { normalizeContentFilterValue(ContentFilterType.FLAIR, it) }
        .orEmpty()
    private val searchableText = "${post.title}\n${post.body}".lowercase(Locale.ROOT)

    fun matches(type: ContentFilterType, filter: String): Boolean = when (type) {
        ContentFilterType.WORD -> containsWholePhrase(searchableText, filter)
        ContentFilterType.COMMUNITY -> filter == community
        ContentFilterType.USER -> filter == user
        ContentFilterType.DOMAIN -> domain == filter || domain.endsWith(".$filter")
        ContentFilterType.FLAIR -> filter == flair || (visibleFlair.isNotEmpty() && filter == visibleFlair)
    }
}

/**
 * LOWUI_WORD_FILTERS_MATCH_WHOLE_WORDS_V1 (OCB-081, owner: whole words): the
 * editor says "word or phrase"; "cat" no longer hides "category" or
 * "vacation". The phrase must start and end at a word boundary.
 */
internal fun containsWholePhrase(text: String, phrase: String): Boolean {
    if (phrase.isEmpty()) return false
    var from = 0
    while (true) {
        val index = text.indexOf(phrase, from)
        if (index < 0) return false
        val before = text.getOrNull(index - 1)
        val after = text.getOrNull(index + phrase.length)
        val startsAtBoundary = before == null || !before.isLetterOrDigit() || !phrase.first().isLetterOrDigit()
        val endsAtBoundary = after == null || !after.isLetterOrDigit() || !phrase.last().isLetterOrDigit()
        if (startsAtBoundary && endsAtBoundary) return true
        from = index + 1
    }
}

private fun decodeContentFilterEntries(
    type: ContentFilterType,
    encoded: String,
): Set<String> = encoded
    .lineSequence()
    .map { normalizeContentFilterValue(type, it) }
    .filter(String::isNotEmpty)
    .toCollection(linkedSetOf())

/**
 * Why a draft rule cannot be added, or null when it can. [draftCommunity] is
 * the optional "Only in community" field.
 */
fun contentFilterDraftError(
    type: ContentFilterType,
    draft: String,
    draftCommunity: String,
): ContentFilterDraftError? = when {
    type == ContentFilterType.COMMUNITY && draft.isNotBlank() &&
        !isValidContentFilterCommunity(normalizeContentFilterValue(type, draft)) ->
        ContentFilterDraftError.VALUE
    type == ContentFilterType.USER && draft.isNotBlank() &&
        !CONTENT_FILTER_USER_NAME.matches(normalizeContentFilterValue(type, draft)) ->
        ContentFilterDraftError.VALUE
    // LOWUX1_EMPTY_FILTER_VALUE_IS_REFUSED_V1 (OCB-192): a value that
    // normalises to nothing ("https://" for a domain) was cleared without a
    // rule or a word.
    draft.isNotBlank() && normalizeContentFilterValue(type, draft).isBlank() ->
        ContentFilterDraftError.VALUE
    type.scopable && draftCommunity.isNotBlank() &&
        !isValidContentFilterCommunity(
            normalizeContentFilterValue(ContentFilterType.COMMUNITY, draftCommunity),
        ) ->
        ContentFilterDraftError.COMMUNITY
    else -> null
}

enum class ContentFilterDraftError { VALUE, COMMUNITY }

private val CONTENT_FILTER_COMMUNITY_NAME = Regex("[a-z0-9_]{2,32}")
private val CONTENT_FILTER_USER_NAME = Regex("[a-z0-9_-]{3,20}")

private fun isValidContentFilterCommunity(normalized: String): Boolean =
    CONTENT_FILTER_COMMUNITY_NAME.matches(normalized)

// LOWUI6_FILTER_VALUES_HAVE_NO_CONTROL_CHARACTERS_V1 (OCB-193): a pasted '\r'
// or '\t' split one phrase into two broader filters on the next load (the
// store is line-based); every control character becomes a space.
internal fun contentFilterInputWithoutControlCharacters(value: String): String =
    value.map { char -> if (char.isISOControl()) ' ' else char }.joinToString("")

private fun normalizeContentFilterValue(type: ContentFilterType, rawValue: String): String {
    val normalized = contentFilterInputWithoutControlCharacters(rawValue).trim().lowercase(Locale.ROOT)
    return when (type) {
        ContentFilterType.WORD, ContentFilterType.FLAIR -> normalized
        ContentFilterType.COMMUNITY -> normalized
            .substringAfter("://")
            .let { value -> if ("/r/" in value) value.substringAfter("/r/") else value.removePrefix("r/") }
            .substringBefore('/')
        // LOWUI_USER_FILTER_TAKES_ANY_PROFILE_FORM_V1 (OCB-082): a profile URL,
        // /user/x, user/x, u/x or @x is the user x.
        ContentFilterType.USER -> normalized
            .substringAfter("://")
            .let { value -> if ('/' in value && '.' in value.substringBefore('/')) value.substringAfter('/') else value }
            .removePrefix("/")
            .removePrefix("user/")
            .removePrefix("u/")
            .removePrefix("@")
            .substringBefore('/')
        ContentFilterType.DOMAIN -> normalized
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore(':')
            .removePrefix("www.")
            .trimEnd('.')
    }
}
