package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.account.normalizePostVoteDirection
import io.github.brealorg.subshell.data.account.normalizePostVoteFullname
import io.github.brealorg.subshell.data.network.FormPostRequest
import io.github.brealorg.subshell.data.network.NetworkProtocolFailureKind
import io.github.brealorg.subshell.data.network.NetworkResponseMetadata
import io.github.brealorg.subshell.data.network.NetworkResult
import io.github.brealorg.subshell.data.network.NetworkTransportFailureKind
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

internal sealed interface RedditPostVoteNetworkResult {
    data class Updated(
        val metadata: NetworkResponseMetadata,
    ) : RedditPostVoteNetworkResult

    data class HttpFailure(
        val statusCode: Int,
        val retryable: Boolean,
        val metadata: NetworkResponseMetadata,
        val providerReason: String? = null,
    ) : RedditPostVoteNetworkResult

    data class TransportFailure(
        val kind: NetworkTransportFailureKind,
        val retryable: Boolean,
    ) : RedditPostVoteNetworkResult

    data class ProtocolFailure(
        val kind: NetworkProtocolFailureKind,
        val jsonPath: String? = null,
    ) : RedditPostVoteNetworkResult
}

internal class RedditPostVoteNetworkDataSource(
    private val httpClient: SubshellHttpClient,
) {
    suspend fun vote(
        postFullname: String,
        direction: Int,
    ): RedditPostVoteNetworkResult = when (
        val result = httpClient.postFormStatus(
            redditPostVoteFormRequest(
                postFullname = postFullname,
                direction = direction,
            ),
        )
    ) {
        is NetworkResult.Success ->
            RedditPostVoteNetworkResult.Updated(result.metadata)

        is NetworkResult.HttpFailure ->
            RedditPostVoteNetworkResult.HttpFailure(
                statusCode = result.statusCode,
                retryable = result.retryable,
                metadata = result.metadata,
                providerReason = result.providerReason,
            )

        is NetworkResult.TransportFailure ->
            RedditPostVoteNetworkResult.TransportFailure(
                kind = result.kind,
                retryable = result.retryable,
            )

        is NetworkResult.ProtocolFailure ->
            RedditPostVoteNetworkResult.ProtocolFailure(result.kind, result.jsonPath)
    }
}

/**
 * VOTEAUDIT01_A_LOST_ANSWER_IS_READ_BACK_V1 (review 2026-11-23): the vote Reddit holds for
 * [targetFullname] (1, 0 or -1), read from its thread ([threadPostFullname]); null when it
 * cannot be read.
 */
internal suspend fun SubshellHttpClient.readRedditVote(
    targetFullname: String,
    threadPostFullname: String,
): Int? {
    val target = targetFullname.trim().lowercase()
    val isPost = target.startsWith("t3_")
    val request = try {
        if (isPost) redditPostReadRequest(threadPostFullname) else redditCommentReadRequest(threadPostFullname, target)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val result = getJson(
        request = request,
        deserializer = redditThreadListing(
            JsonElement.serializer(),
            if (isPost) REDDIT_THREAD_POST_LISTING else REDDIT_THREAD_COMMENT_LISTING,
        ),
    )
    if (result !is NetworkResult.Success) return null
    val children = (((result.value as? JsonObject)?.get("data") as? JsonObject)?.get("children") as? JsonArray)
        ?: return null
    val thing = children
        .mapNotNull { child -> (child as? JsonObject)?.get("data") as? JsonObject }
        .singleOrNull { data ->
            val name = (data["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            name == target
        }
        ?: return null
    return when (val likes = thing["likes"]) {
        null, JsonNull -> 0
        is JsonPrimitive -> when (likes.booleanOrNull) {
            true -> 1
            false -> -1
            null -> null
        }
        else -> null
    }
}

internal fun redditPostVoteFormRequest(
    postFullname: String,
    direction: Int,
): FormPostRequest = FormPostRequest(
    pathSegments = listOf("api", "vote"),
    fields = listOf(
        "id" to normalizePostVoteFullname(postFullname),
        "dir" to normalizePostVoteDirection(direction).toString(),
    ),
)
