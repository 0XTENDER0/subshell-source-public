package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.data.account.RedditModeratorAction
import io.github.brealorg.subshell.data.account.RedditModeratorActionFailureKind
import io.github.brealorg.subshell.data.account.RedditModeratorActionRequest
import io.github.brealorg.subshell.data.account.RedditModeratorInviteRequest
import io.github.brealorg.subshell.data.account.RedditModeratorPermissionUpdateRequest
import io.github.brealorg.subshell.data.account.RedditModeratorRemovalRequest
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditBannedUsersResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorInviteResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorPermissionUpdateResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorRemovalResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.data.auth.authenticatedAccountId
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * MODAUDIT01 (code review of moderation, 2026-11-24), on the real writers: approve, remove and
 * spam go out only for the account still active once authorization is done, and an expired
 * moderator grant asks to authorize in every moderator-team and user-management write.
 */
class ModAudit01WritersTest {
    private val account = authenticatedAccountId(OAuthProvider.REDDIT, OAuthClientMode.REDREADER_COMPATIBILITY, "me")
    private val endpoint = NetworkEndpoint.https("https://oauth.reddit.test/")
    private val session = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", "identity read modposts modothers", Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
    )
    private var active: String? = account
    private val requests = mutableListOf<String>()

    private inner class Capability(private val answer: () -> AuthSessionResult) : AuthCommentWriteCapability {
        override suspend fun beginAuthorization(accountStableId: String) = "https://example.test/authorize"
        override fun hasPendingAuthorization() = false
        override fun hasStoredCallback() = false
        override fun cancelPendingAuthorization() = Unit
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult = error("unused")
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult = answer()
    }

    private val client = OkHttpClient.Builder().addInterceptor(
        Interceptor { chain ->
            requests += chain.request().url.encodedPath
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        },
    ).build()

    /** The token refresh inside authorization takes long enough for the reader to switch. */
    private fun switchingDuringAuthorization() = Capability {
        active = "reddit:other"
        AuthSessionResult.Authenticated(session)
    }

    private fun moderationWriter(capability: AuthCommentWriteCapability) = ConfiguredRedditModerationWriter(
        capability = capability,
        callFactory = client,
        endpoint = endpoint,
        userAgent = "subshell-test",
        ioDispatcher = Dispatchers.Unconfined,
        activeAccountStableId = { active },
    )

    // MODAUDIT01_EVERY_MODERATOR_WRITE_RECHECKS_THE_ACCOUNT_V1
    @Test
    fun approveRemoveAndSpamAfterASwitchDuringAuthorizationSendNothing() = runBlocking {
        for (action in listOf(RedditModeratorAction.APPROVE, RedditModeratorAction.REMOVE, RedditModeratorAction.SPAM)) {
            active = account
            val result = moderationWriter(switchingDuringAuthorization()).mutate(
                RedditModeratorActionRequest(account, "kotlin", "t3_abc", action),
            )
            assertEquals(
                action.name,
                RedditModeratorActionFailureKind.ACCOUNT_CHANGED,
                (result as? AuthenticatedRedditModerationActionResult.Failed)?.kind,
            )
        }
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun withTheSameAccountARemovalGoesOut() = runBlocking {
        val result = moderationWriter(Capability { AuthSessionResult.Authenticated(session) }).mutate(
            RedditModeratorActionRequest(account, "kotlin", "t3_abc", RedditModeratorAction.REMOVE),
        )
        assertEquals(true, result is AuthenticatedRedditModerationActionResult.Updated)
        assertEquals(listOf("/api/remove"), requests)
    }

    // MODAUDIT01_AN_EXPIRED_GRANT_ASKS_TO_AUTHORIZE_V1
    @Test
    fun anExpiredGrantAsksToAuthorizeInTeamAndUserWrites() = runBlocking {
        val expired = Capability { AuthSessionResult.ReauthenticationRequired }
        assertEquals(
            AuthenticatedRedditModeratorInviteResult.AuthorizationRequired,
            RedditModeratorInvitationWriter(expired, client, endpoint, "subshell-test", { active }, Dispatchers.Unconfined)
                .invite(RedditModeratorInviteRequest(account, "kotlin", "someone", allPermissions = true)),
        )
        assertEquals(
            AuthenticatedRedditModeratorPermissionUpdateResult.AuthorizationRequired,
            RedditModeratorPermissionWriter(expired, client, endpoint, "subshell-test", { active }, Dispatchers.Unconfined)
                .update(RedditModeratorPermissionUpdateRequest(account, "kotlin", "someone", allPermissions = true)),
        )
        assertEquals(
            AuthenticatedRedditModeratorRemovalResult.AuthorizationRequired,
            RedditModeratorRemovalWriter(expired, client, endpoint, "subshell-test", { active }, Dispatchers.Unconfined)
                .remove(RedditModeratorRemovalRequest(account, "kotlin", "someone")),
        )
        assertEquals(
            AuthenticatedRedditBannedUsersResult.AuthorizationRequired,
            RedditModeratorBannedUsersReader(expired, client, endpoint, "subshell-test", { active }, Dispatchers.Unconfined)
                .load(account, "kotlin", after = null, username = null),
        )
        assertEquals(emptyList<String>(), requests)
    }
}
