package io.github.brealorg.subshell.data.auth.reddit

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RedditAccountHistoryKind
import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.auth.AuthProfileHistoryCapability
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditAccountHistoryFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditAccountHistoryUpdateResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditProfileCommentsFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditProfileCommentsResult
import io.github.brealorg.subshell.data.auth.OAuthEndpointResult
import io.github.brealorg.subshell.data.cache.RoomSubshellCacheStore
import io.github.brealorg.subshell.data.cache.SubshellCacheDatabase
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PROFILEAUDIT01_ONE_SESSION_MAPPING_FOR_HISTORY_READS_V1 (code review of profile pages,
 * 2026-11-27): Reddit refuses the token refresh for a history read; Upvoted/Downvoted/Hidden
 * carry Reddit's status like the Comments tab does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileAudit01HistorySessionTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val database = Room.inMemoryDatabaseBuilder(context, SubshellCacheDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val cache = RoomSubshellCacheStore(database)
    private val account = "reddit:redreader_compatibility:me"
    private val refused = object : AuthProfileHistoryCapability {
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.EndpointFailure(OAuthEndpointResult.HttpFailure(statusCode = 503, retryable = true))
    }
    private val client = OkHttpClient.Builder().addInterceptor { error("nothing is sent without a sign-in") }.build()

    @After
    fun close() = database.close()

    @Test
    fun aRefusedRefreshForUpvotedCarriesRedditsStatus() = runBlocking {
        val result = RedditAccountHistoryUpdater(
            callFactory = client,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            cacheStore = cache,
            capability = refused,
            ioDispatcher = Dispatchers.Unconfined,
        ).synchronize(account, "testuser", RedditAccountHistoryKind.UPVOTED, RepositoryLoadOperation.REFRESH)

        val failed = result as AuthenticatedRedditAccountHistoryUpdateResult.Failed
        assertEquals(AuthenticatedRedditAccountHistoryFailureKind.SESSION, failed.kind)
        assertTrue(failed.retryable)
        assertEquals(503, failed.details?.httpStatusCode)
    }

    // The Comments tab already did; the shared mapping keeps it.
    @Test
    fun aRefusedRefreshForCommentsCarriesRedditsStatus() = runBlocking {
        val result = RedditProfileCommentsLoader(
            callFactory = client,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            cacheStore = cache,
            capability = refused,
            ioDispatcher = Dispatchers.Unconfined,
        ).synchronize(account, "testuser", RedditAccountHistoryKind.COMMENTS)

        val failed = result as AuthenticatedRedditProfileCommentsResult.Failed
        assertEquals(AuthenticatedRedditProfileCommentsFailureKind.SESSION, failed.kind)
        assertTrue(failed.retryable)
        assertEquals(503, failed.details?.httpStatusCode)
    }
}
