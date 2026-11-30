package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.model.Post

// ISSUE239_NEW_POSTS_IN_A_WATCHED_COMMUNITY_V1 (owner 2026-10-21): the newest
// posts of a community the reader watches, newest first, for the background
// check; null means the read failed or the account may not read it now.
internal interface AuthenticatedRedditCommunityNewPostsLoader {
    suspend fun load(accountStableId: String, communityName: String): List<Post>?

    /** ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: the community's newest comments, newest first. */
    suspend fun loadComments(accountStableId: String, communityName: String): List<CommunityComment>? = null

    /**
     * ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: the community's icon
     * (an HTTPS URL), or null when it has none, is NSFW, or the read failed.
     */
    suspend fun loadIconUrl(accountStableId: String, communityName: String): String? = null
}

/** A comment from a community's comment stream, with what a notification needs. */
internal data class CommunityComment(
    /** The comment's id, with or without the t1_ prefix. */
    val id: String,
    val author: String,
    val body: String,
    val postTitle: String,
    /** The comment's own permalink (/r/x/comments/post/title/comment/). */
    val permalink: String?,
    /** The post it belongs to is NSFW. */
    val nsfw: Boolean,
)

/** One small New page per check: enough to notice what arrived in 15 minutes. */
internal const val COMMUNITY_NEW_POSTS_PAGE_LIMIT = 10

/** Comments come faster than posts; one page of the community's comment stream. */
internal const val COMMUNITY_NEW_COMMENTS_PAGE_LIMIT = 25

/**
 * NOTIFAUDIT01_A_FAILED_COMMUNITY_READ_IS_A_FAILURE_V1 (code review 2026-11-24): a read that
 * reached Reddit and failed (HTTP, transport, protocol). The loaders returned null for it, so the
 * background check neither recorded it nor tried again; null now means only "this account cannot
 * read now" (not active, another grant).
 */
internal class CommunityReadFailure(val details: io.github.brealorg.subshell.data.error.FailureDetails) :
    Exception("community read failed")
