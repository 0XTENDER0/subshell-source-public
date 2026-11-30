package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.auth.RandomCommunitySource
import io.github.brealorg.subshell.data.auth.AuthAccountSessionCoordinator
import io.github.brealorg.subshell.data.auth.RedditAccessProfile
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.reddit.NewestPost
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityRead
import io.github.brealorg.subshell.data.network.reddit.RedditRandomCommunityNetworkDataSource
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call

// ISSUE319_A_RANDOM_COMMUNITY_IS_DRAWN_FROM_SEVERAL_SOURCES_V1: every read is
// made with the asking account's own token, only while it is the active
// signed-in account (as the pinned-posts and new-posts reads). Read only,
// never cached.
internal class RedditRandomCommunityLoader(
    private val callFactory: Call.Factory,
    private val endpoint: NetworkEndpoint,
    private val userAgent: String,
    private val configuration: RedditAccessProfile,
    private val accountCoordinator: AuthAccountSessionCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RandomCommunitySource {
    private suspend fun source(account: String): RedditRandomCommunityNetworkDataSource? =
        activeAccountRedditClient(
            callFactory = callFactory,
            endpoint = endpoint,
            userAgent = userAgent,
            configuration = configuration,
            accountCoordinator = accountCoordinator,
            accountStableId = account,
        )?.let(::RedditRandomCommunityNetworkDataSource)

    override suspend fun search(
        account: String,
        query: String,
        sort: CommunityDiscoverySort,
        includeOver18: Boolean,
    ): RandomCommunityRead = withContext(ioDispatcher) {
        source(account)?.search(query, sort, includeOver18) ?: RandomCommunityRead.Failed()
    }

    override suspend fun recentPostCommunities(account: String): RandomCommunityRead = withContext(ioDispatcher) {
        source(account)?.recentPostCommunities() ?: RandomCommunityRead.Failed()
    }

    override suspend fun newCommunities(account: String, includeOver18: Boolean): RandomCommunityRead =
        withContext(ioDispatcher) {
            source(account)?.newCommunities(includeOver18) ?: RandomCommunityRead.Failed()
        }

    override suspend fun newestPost(account: String, community: String): NewestPost = withContext(ioDispatcher) {
        source(account)?.newestPost(community) ?: NewestPost.Failed()
    }
}
