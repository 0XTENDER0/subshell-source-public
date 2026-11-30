package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.network.JsonGetRequest
import io.github.brealorg.subshell.data.network.NetworkResult
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import io.github.brealorg.subshell.language.ContentLanguages
import io.github.brealorg.subshell.language.communityLanguageKey
import io.github.brealorg.subshell.language.communityLanguageText
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ISSUE319_A_RANDOM_COMMUNITY_IS_DRAWN_FROM_SEVERAL_SOURCES_V1 (#319): the
// reads behind "Random community". Each source is one Reddit read; which ones
// reach the long tail was measured first (reports/2026-11-26-random-and-
// topic-probe.md): a community search on random text and the communities
// behind the newest posts in r/all do; deep Popular does not. New
// communities are mostly empty, so they are drawn only after a check.

/** A community a source offered; [needsCheck] unless it is known to be alive. */
internal data class RandomCommunityCandidate(
    val name: String,
    val nsfw: Boolean,
    val needsCheck: Boolean,
)

internal sealed interface RandomCommunityRead {
    data class Read(val candidates: List<RandomCommunityCandidate>) : RandomCommunityRead

    /** Reddit could not be asked, or refused (a rate limit stops the refill). */
    data class Failed(val rateLimited: Boolean = false) : RandomCommunityRead
}

/** The newest post of a community, read to skip one with nothing to see. */
internal sealed interface NewestPost {
    data class At(val epochSeconds: Long) : NewestPost

    /** The community has no post at all. */
    data object None : NewestPost

    /** Private, banned, quarantined or gone: Reddit refused the read. */
    data object Unavailable : NewestPost

    data class Failed(val rateLimited: Boolean = false) : NewestPost
}

internal class RedditRandomCommunityNetworkDataSource(private val httpClient: SubshellHttpClient) {
    suspend fun search(query: String, sort: CommunityDiscoverySort, includeOver18: Boolean): RandomCommunityRead =
        communities(
            JsonGetRequest(
                pathSegments = listOf("subreddits", "search"),
                queryParameters = listOf(
                    "raw_json" to "1",
                    "limit" to RANDOM_COMMUNITY_READ_LIMIT.toString(),
                    "q" to query,
                    "sort" to sort.queryValue,
                    "show_users" to "false",
                    "include_over_18" to if (includeOver18) "on" else "off",
                ),
            ),
        )

    suspend fun newCommunities(includeOver18: Boolean): RandomCommunityRead =
        communities(
            JsonGetRequest(
                pathSegments = listOf("subreddits", "new"),
                queryParameters = listOf(
                    "raw_json" to "1",
                    "limit" to RANDOM_COMMUNITY_READ_LIMIT.toString(),
                    "include_over_18" to if (includeOver18) "on" else "off",
                ),
            ),
        )

    /** The communities behind the newest posts in r/all: alive, so not checked. */
    suspend fun recentPostCommunities(): RandomCommunityRead {
        val result = httpClient.getJson(
            JsonGetRequest(
                pathSegments = listOf("r", "all", "new"),
                queryParameters = listOf(
                    "raw_json" to "1",
                    "limit" to RANDOM_COMMUNITY_READ_LIMIT.toString(),
                    "sr_detail" to "true",
                ),
            ),
            RandomCommunityPostListingDto.serializer(),
        )
        if (result !is NetworkResult.Success) return result.failedRead()
        val posts = result.value.data?.children.orEmpty().mapNotNull { it?.data }
        val entries = posts.mapNotNull { post ->
            val name = post.subreddit?.normalizedRedditCommunityName() ?: return@mapNotNull null
            val detail = post.srDetail ?: return@mapNotNull null
            communityLanguageKey(name) to communityLanguageText(detail.title, detail.publicDescription)
        }
        ContentLanguages.detectAll(entries)
        return RandomCommunityRead.Read(
            posts.mapNotNull { post ->
                val name = post.subreddit?.normalizedRedditCommunityName() ?: return@mapNotNull null
                if (post.subredditType != null && post.subredditType != "public" && post.subredditType != "restricted") {
                    return@mapNotNull null
                }
                RandomCommunityCandidate(
                    name = name,
                    nsfw = post.srDetail?.over18 ?: post.over18 ?: false,
                    needsCheck = false,
                )
            },
        )
    }

    suspend fun newestPost(community: String): NewestPost {
        val result = httpClient.getJson(
            JsonGetRequest(
                pathSegments = listOf("r", community, "new"),
                queryParameters = listOf("raw_json" to "1", "limit" to "1"),
            ),
            RandomCommunityPostListingDto.serializer(),
        )
        return when (result) {
            is NetworkResult.Success -> result.value.data?.children.orEmpty().firstNotNullOfOrNull { it?.data?.createdUtc }
                ?.let { NewestPost.At(it.toLong()) }
                ?: NewestPost.None
            is NetworkResult.HttpFailure -> when (result.statusCode) {
                403, 404, 451 -> NewestPost.Unavailable
                else -> NewestPost.Failed(rateLimited = result.statusCode == 429)
            }
            else -> NewestPost.Failed()
        }
    }

    private suspend fun communities(request: JsonGetRequest): RandomCommunityRead {
        val result = httpClient.getJson(request, RedditCommunityDiscoveryListingDto.serializer())
        if (result !is NetworkResult.Success) return result.failedRead()
        // ISSUE293_LANGUAGE_FILTER_V1: known before a pick, as in discovery.
        ContentLanguages.detectAll(result.value.languageEntries(), result.value.languageHints())
        return RandomCommunityRead.Read(
            result.value.data?.children.orEmpty().mapNotNull { thing ->
                val value = thing?.data ?: return@mapNotNull null
                if (thing.kind != null && thing.kind != "t5") return@mapNotNull null
                val name = value.displayName?.normalizedRedditCommunityName() ?: return@mapNotNull null
                RandomCommunityCandidate(
                    name = name,
                    nsfw = value.over18 ?: value.legacyOver18 ?: false,
                    needsCheck = true,
                )
            },
        )
    }

    private fun NetworkResult<*>.failedRead(): RandomCommunityRead.Failed =
        RandomCommunityRead.Failed(rateLimited = this is NetworkResult.HttpFailure && statusCode == 429)
}

internal const val RANDOM_COMMUNITY_READ_LIMIT = 100

@Serializable
internal data class RandomCommunityPostListingDto(val data: RandomCommunityPostListingDataDto? = null)

@Serializable
internal data class RandomCommunityPostListingDataDto(val children: List<RandomCommunityPostThingDto?> = emptyList())

@Serializable
internal data class RandomCommunityPostThingDto(val data: RandomCommunityPostDto? = null)

@Serializable
internal data class RandomCommunityPostDto(
    val subreddit: String? = null,
    @SerialName("subreddit_type") val subredditType: String? = null,
    @SerialName("over_18") val over18: Boolean? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    @SerialName("sr_detail") val srDetail: RandomCommunityDetailDto? = null,
)

@Serializable
internal data class RandomCommunityDetailDto(
    val title: String? = null,
    @SerialName("public_description") val publicDescription: String? = null,
    @SerialName("over_18") val over18: Boolean? = null,
)
