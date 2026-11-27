package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.R
import androidx.compose.ui.res.stringResource
import io.github.brealorg.subshell.data.REDDIT_SEARCH_QUERY_MAX_LENGTH
import io.github.brealorg.subshell.data.RedditSearchOrder
import java.util.Locale

// ISSUE206_SAVED_SEARCHES_V1 (#206): searches a reader chose to keep, per
// signed-in account (keyed on the account's stable id), newest first: the
// query plus what it searched: scope, area and, for a community search, the
// community. Portable: settings backup module "savedSearches" (schema v10).
// SEARCHAUDIT01_A_SAVED_SEARCH_KEEPS_ITS_ORDER_V1 (owner's OK, 2026-11-26): the
// order of the results (#289) too, as optional fields; none means the default
// order (Relevance, all time), which is what an older backup or device means.

internal const val SAVED_SEARCHES_PER_ACCOUNT = 50

private const val SAVED_SEARCHES_KEY_PREFIX = "saved_searches:"
private val SAVED_SEARCH_COMMUNITY_PATTERN = Regex("^[A-Za-z0-9_]{2,21}$")

internal fun savedSearchesPreferenceKey(accountStableId: String): String =
    SAVED_SEARCHES_KEY_PREFIX + accountStableId

data class SavedSearch(
    val query: String,
    val scope: SearchScope,
    val area: SearchArea,
    /** The community searched, only for [SearchArea.CURRENT_COMMUNITY]. */
    val community: String? = null,
    /** The order of the results; null is the default order. */
    val order: RedditSearchOrder? = null,
)

/** Two saved searches are the same search when they would ask Reddit the same. */
internal fun SavedSearch.identityKey(): String = listOfNotNull(
    query.lowercase(Locale.ROOT),
    scope.name,
    area.name,
    community?.lowercase(Locale.ROOT).orEmpty(),
    // Only an order other than the default adds to the key, so the key of a search saved before
    // the order was kept (also the device sync key) is unchanged.
    order?.storedOrNull()?.let { "${it.sort.name}/${it.effectiveTimePeriod.name}" },
).joinToString("\u0000")

/** [this] as a saved search keeps it: null for the default order. */
internal fun RedditSearchOrder.storedOrNull(): RedditSearchOrder? =
    copy(timePeriod = effectiveTimePeriod).takeUnless { it.isDefault }

/** A search that can run as stored, or null (blank query, community search without a community). */
internal fun normalizedSavedSearchOrNull(search: SavedSearch): SavedSearch? {
    val query = normalizeSearchQuery(search.query).take(REDDIT_SEARCH_QUERY_MAX_LENGTH).trim()
    if (query.isEmpty()) return null
    return when (search.area) {
        SearchArea.CURRENT_COMMUNITY -> {
            val community = search.community
                ?.trim()
                ?.removePrefix("/")
                ?.removePrefix("r/")
                ?.takeIf(SAVED_SEARCH_COMMUNITY_PATTERN::matches)
                ?: return null
            SavedSearch(query, SearchScope.POSTS, SearchArea.CURRENT_COMMUNITY, community, search.order?.storedOrNull())
        }
        SearchArea.ALL_SUBSHELL,
        SearchArea.MY_COMMUNITIES,
        -> SavedSearch(query, search.scope, search.area, community = null, order = search.order?.storedOrNull())
    }
}

/** Valid, distinct, newest first, at most [SAVED_SEARCHES_PER_ACCOUNT]. */
internal fun normalizeSavedSearches(searches: List<SavedSearch>): List<SavedSearch> =
    searches
        .mapNotNull(::normalizedSavedSearchOrNull)
        .distinctBy(SavedSearch::identityKey)
        .take(SAVED_SEARCHES_PER_ACCOUNT)

/** "Posts · r/norge", "All · All Reddit": what a saved search searches. */
internal fun SavedSearch.scopeSummary(): UiText {
    val where = when (area) {
        SearchArea.CURRENT_COMMUNITY -> UiText.Plain("r/$community")
        SearchArea.MY_COMMUNITIES -> UiText.Resource(R.string.saved_search_area_my_communities)
        SearchArea.ALL_SUBSHELL -> UiText.Resource(R.string.saved_search_area_all_reddit)
    }
    val summary = UiText.Resource(R.string.saved_search_scope_summary, UiText.Resource(scope.labelRes), where)
    // SEARCHAUDIT01_A_SAVED_SEARCH_KEEPS_ITS_ORDER_V1: "Posts · r/norge · Top · Past week".
    val kept = order?.storedOrNull() ?: return summary
    val sorted = UiText.Resource(R.string.saved_search_scope_summary, summary, UiText.Resource(kept.sort.labelRes))
    return if (kept.sort.supportsTimePeriod) {
        UiText.Resource(R.string.saved_search_scope_summary, sorted, UiText.Resource(kept.effectiveTimePeriod.labelRes))
    } else {
        sorted
    }
}
