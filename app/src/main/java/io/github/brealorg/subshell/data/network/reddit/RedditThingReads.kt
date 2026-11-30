package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.auth.normalizeRedditPostFullname
import io.github.brealorg.subshell.data.network.JsonGetRequest
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

// ISSUE281_READS_AVOID_API_INFO_V1 (#281, 2026-10-30): Reddit answers
// /api/info (and /by_id) with a 403 "blocked by network security" page for
// this app's bearer, while a thread read still works. A post or comment is
// read from its thread instead: /comments/<post> with one comment gives the
// post as the first listing; /comments/<post>/_/<comment> gives that comment
// as the only root of the second listing. Both listings have the shape
// /api/info had, so each caller keeps its own parsing.

/** The post, as the first listing of its thread. */
internal fun redditPostReadRequest(postId: String): JsonGetRequest = JsonGetRequest(
    pathSegments = listOf("comments", normalizeRedditPostFullname(postId).removePrefix("t3_")),
    queryParameters = listOf(
        "raw_json" to "1",
        "limit" to "1",
        "depth" to "1",
    ),
)

/** The comment, as the only root of its thread's second listing. */
internal fun redditCommentReadRequest(postId: String, commentFullname: String): JsonGetRequest {
    val commentId = commentFullname.trim().removePrefix("t1_")
    require(commentId.length in 1..32 && commentId.all(Char::isLetterOrDigit)) {
        "Reddit comment ID is invalid"
    }
    return JsonGetRequest(
        pathSegments = listOf(
            "comments",
            normalizeRedditPostFullname(postId).removePrefix("t3_"),
            "_",
            commentId.lowercase(),
        ),
        queryParameters = listOf(
            "raw_json" to "1",
            "limit" to "1",
            "depth" to "1",
            "context" to "0",
        ),
    )
}

internal const val REDDIT_THREAD_POST_LISTING = 0
internal const val REDDIT_THREAD_COMMENT_LISTING = 1

/** Decodes one listing of a thread answer (a JSON array of two listings). */
internal fun <T> redditThreadListing(
    listing: DeserializationStrategy<T>,
    index: Int,
): DeserializationStrategy<T> = object : DeserializationStrategy<T> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("RedditThreadListing$index")

    override fun deserialize(decoder: Decoder): T {
        val json = decoder as? JsonDecoder ?: throw SerializationException("A thread answer is JSON")
        val listings = json.decodeJsonElement() as? JsonArray
            ?: throw SerializationException("A thread answer is an array of listings")
        val element = listings.getOrNull(index)
            ?: throw SerializationException("A thread answer has no listing $index")
        return json.json.decodeFromJsonElement(listing, element)
    }
}

/**
 * WRITEAUDIT01_A_NEW_POST_SHOWS_REDDITS_OWN_MARKS_V1 (code review of writes, 2026-11-23): the
 * submit answer has no NSFW, spoiler or flair, and Reddit or its moderators may set them (an NSFW
 * community forces over_18, AutoModerator re-flairs). The new post is read once from its thread.
 */
internal suspend fun io.github.brealorg.subshell.data.network.SubshellHttpClient.readRedditSubmittedPostMarks(
    postFullname: String,
): RedditSubmittedPostMarks? {
    val request = try {
        redditPostReadRequest(postFullname)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val result = getJson(
        request = request,
        deserializer = redditThreadListing(kotlinx.serialization.json.JsonElement.serializer(), REDDIT_THREAD_POST_LISTING),
    )
    if (result !is io.github.brealorg.subshell.data.network.NetworkResult.Success) return null
    val children = ((result.value as? kotlinx.serialization.json.JsonObject)?.get("data") as? kotlinx.serialization.json.JsonObject)
        ?.get("children") as? kotlinx.serialization.json.JsonArray ?: return null
    val target = postFullname.trim().lowercase()
    val data = children
        .mapNotNull { child -> (child as? kotlinx.serialization.json.JsonObject)?.get("data") as? kotlinx.serialization.json.JsonObject }
        .singleOrNull { data -> (data["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()?.lowercase() == target }
        ?: return null
    fun flag(key: String): Boolean? = (data[key] as? kotlinx.serialization.json.JsonPrimitive)?.let { value ->
        if (value is kotlinx.serialization.json.JsonNull) null else value.content.toBooleanStrictOrNull()
    }
    fun text(key: String): String? = (data[key] as? kotlinx.serialization.json.JsonPrimitive)
        ?.takeIf { it !is kotlinx.serialization.json.JsonNull }
        ?.content?.trim()?.takeIf(String::isNotEmpty)
    val nsfw = flag("over_18") ?: return null
    val spoiler = flag("spoiler") ?: return null
    return RedditSubmittedPostMarks(
        nsfw = nsfw,
        spoiler = spoiler,
        flairText = text("link_flair_text"),
        linkUrl = if (flag("is_self") == false) text("url") else null,
    )
}
