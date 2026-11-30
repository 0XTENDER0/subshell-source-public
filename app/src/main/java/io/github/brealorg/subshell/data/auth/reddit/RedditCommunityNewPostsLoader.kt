package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.data.auth.CommunityReadFailure
import io.github.brealorg.subshell.data.error.failureDetailsOrNull
import io.github.brealorg.subshell.data.auth.AuthAccountSessionCoordinator
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityNewPostsLoader
import io.github.brealorg.subshell.data.auth.COMMUNITY_NEW_COMMENTS_PAGE_LIMIT
import io.github.brealorg.subshell.data.auth.COMMUNITY_NEW_POSTS_PAGE_LIMIT
import io.github.brealorg.subshell.data.auth.CommunityComment
import io.github.brealorg.subshell.data.auth.RedditAccessProfile
import io.github.brealorg.subshell.data.network.JsonGetRequest
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.NetworkResult
import io.github.brealorg.subshell.data.network.reddit.RedditListingSort
import io.github.brealorg.subshell.model.Post
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// ISSUE239_NEW_POSTS_IN_A_WATCHED_COMMUNITY_V1: the first New page of a
// community, read with the active account's own token. Read only, never cached.
internal class RedditCommunityNewPostsLoader(
    private val callFactory: Call.Factory,
    private val endpoint: NetworkEndpoint,
    private val userAgent: String,
    private val configuration: RedditAccessProfile,
    private val accountCoordinator: AuthAccountSessionCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AuthenticatedRedditCommunityNewPostsLoader {
    override suspend fun load(accountStableId: String, communityName: String): List<Post>? =
        readCommunityListingWithAccount(
            callFactory = callFactory,
            endpoint = endpoint,
            userAgent = userAgent,
            configuration = configuration,
            accountCoordinator = accountCoordinator,
            ioDispatcher = ioDispatcher,
            accountStableId = accountStableId,
            communityName = communityName,
            sort = RedditListingSort.NEW,
            limit = COMMUNITY_NEW_POSTS_PAGE_LIMIT,
            throwOnFailure = true,
        )

    // ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: /r/<name>/comments, the
    // community's newest comments, with the same token and guards as the posts.
    override suspend fun loadComments(accountStableId: String, communityName: String): List<CommunityComment>? =
        withContext(ioDispatcher) {
            val client = activeAccountRedditClient(
                callFactory = callFactory,
                endpoint = endpoint,
                userAgent = userAgent,
                configuration = configuration,
                accountCoordinator = accountCoordinator,
                accountStableId = accountStableId,
            ) ?: return@withContext null
            when (
                val result = client.getJson(
                    request = redditCommunityCommentsJsonRequest(communityName),
                    deserializer = RedditCommunityCommentsListingDto.serializer(),
                )
            ) {
                is NetworkResult.Success -> result.value.toCommunityComments()
                // NOTIFAUDIT01_A_FAILED_COMMUNITY_READ_IS_A_FAILURE_V1
                else -> throw CommunityReadFailure(requireNotNull(result.failureDetailsOrNull()))
            }
        }

    // ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: /r/<name>/about, read
    // only when a notification is about to be shown.
    override suspend fun loadIconUrl(accountStableId: String, communityName: String): String? =
        withContext(ioDispatcher) {
            val client = activeAccountRedditClient(
                callFactory = callFactory,
                endpoint = endpoint,
                userAgent = userAgent,
                configuration = configuration,
                accountCoordinator = accountCoordinator,
                accountStableId = accountStableId,
            ) ?: return@withContext null
            when (
                val result = client.getJson(
                    request = redditCommunityIconJsonRequest(communityName),
                    deserializer = RedditCommunityIconAboutDto.serializer(),
                )
            ) {
                is NetworkResult.Success -> result.value.iconUrl()
                else -> null
            }
        }
}

internal fun redditCommunityIconJsonRequest(communityName: String): JsonGetRequest =
    JsonGetRequest(
        pathSegments = listOf("r", communityName.removePrefix("r/"), "about"),
        queryParameters = listOf("raw_json" to "1"),
    )

@Serializable
internal data class RedditCommunityIconAboutDto(
    val data: RedditCommunityIconAboutDataDto = RedditCommunityIconAboutDataDto(),
)

@Serializable
internal data class RedditCommunityIconAboutDataDto(
    @SerialName("community_icon") val communityIcon: String? = null,
    @SerialName("icon_img") val iconImage: String? = null,
    @SerialName("over18") val over18: Boolean = false,
)

/** The community icon, else the old-style icon; none for an NSFW community. */
internal fun RedditCommunityIconAboutDto.iconUrl(): String? {
    if (data.over18) return null
    return sequenceOf(data.communityIcon, data.iconImage)
        .mapNotNull { candidate ->
            candidate?.trim()?.replace("&amp;", "&")?.takeIf { value ->
                val url = value.toHttpUrlOrNull()
                url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty()
            }
        }
        .firstOrNull()
}

internal fun redditCommunityCommentsJsonRequest(communityName: String): JsonGetRequest =
    JsonGetRequest(
        pathSegments = listOf("r", communityName.removePrefix("r/"), "comments"),
        queryParameters = listOf(
            "raw_json" to "1",
            "limit" to COMMUNITY_NEW_COMMENTS_PAGE_LIMIT.toString(),
        ),
    )

@Serializable
internal data class RedditCommunityCommentsListingDto(
    val data: RedditCommunityCommentsDataDto = RedditCommunityCommentsDataDto(),
)

@Serializable
internal data class RedditCommunityCommentsDataDto(
    val children: List<RedditCommunityCommentThingDto> = emptyList(),
)

@Serializable
internal data class RedditCommunityCommentThingDto(
    val kind: String? = null,
    val data: RedditCommunityCommentDataDto = RedditCommunityCommentDataDto(),
)

@Serializable
internal data class RedditCommunityCommentDataDto(
    val id: String = "",
    val author: String? = null,
    val body: String = "",
    @SerialName("link_title")
    val linkTitle: String? = null,
    val permalink: String? = null,
    @SerialName("over_18")
    val over18: Boolean = false,
)

/** Comments only; one without an id or author (deleted) is left out. */
internal fun RedditCommunityCommentsListingDto.toCommunityComments(): List<CommunityComment> =
    data.children
        .filter { it.kind == null || it.kind == "t1" }
        .mapNotNull { thing ->
            val comment = thing.data
            val author = comment.author?.trim()?.takeIf { it.isNotEmpty() && it != "[deleted]" }
            if (comment.id.isBlank() || author == null) return@mapNotNull null
            CommunityComment(
                id = comment.id,
                author = author,
                body = comment.body,
                postTitle = comment.linkTitle.orEmpty(),
                permalink = comment.permalink,
                nsfw = comment.over18,
            )
        }
