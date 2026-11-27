package io.github.brealorg.subshell.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.NsfwAccountPreferences
import io.github.brealorg.subshell.data.account.NsfwPreferencesResult
import io.github.brealorg.subshell.data.account.QuarantineOptInResult
import io.github.brealorg.subshell.data.account.RedditCommunityAccessService
import io.github.brealorg.subshell.model.CommunityDiscoverySort
import io.github.brealorg.subshell.model.RandomCommunityKind
import io.github.brealorg.subshell.model.RandomCommunityPick
import io.github.brealorg.subshell.data.network.reddit.NewestPost
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityCandidate
import io.github.brealorg.subshell.data.network.reddit.RandomCommunityRead
import android.os.Looper
import io.github.brealorg.subshell.data.diagnostics.DiagnosticEventStore
import io.github.brealorg.subshell.data.diagnostics.DiagnosticOperation
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #216: characterises the #211 NSFW/quarantine block through the ViewModel
 * (account-bound preference read and quarantine opt-in, and since #319 the
 * random community pick's account binding and #263 record).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue216CommunityAccessCharacterisationTest {
    private val accountA = "reddit:a"
    private val accountB = "reddit:b"

    // ISSUE263_NO_NSFW_COMMUNITY_OFFERED_IS_RECORDED_V1 / ISSUE319: "none" of the
    // NSFW kind is recorded with what the picker's reads returned and the
    // account's own NSFW preferences. (The #211 candidate rules this class
    // pinned before #319 are now Issue319RandomCommunityPickerTest's.)
    @Test
    fun noneOfferedIsRecordedWithTheCountRead() = runBlocking {
        val application = ApplicationProvider.getApplicationContext<Application>()
        DiagnosticEventStore(application).clear()
        val viewModel = viewModel(random = OnlySfwSource(), service = FakeAccessService())

        assertEquals(
            RandomCommunityPick.NoneOffered(0),
            viewModel.communities().randomCommunity(accountA, RandomCommunityKind.NSFW) { false },
        )

        val deadline = System.currentTimeMillis() + 5_000L
        var recorded = emptyList<io.github.brealorg.subshell.data.diagnostics.DiagnosticEvent>()
        while (recorded.isEmpty() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            recorded = DiagnosticEventStore(application).snapshot().events
                .filter { it.operation == DiagnosticOperation.NSFW_COMMUNITIES_NONE_OFFERED }
            if (recorded.isEmpty()) Thread.sleep(20)
        }
        val event = recorded.single()
        assertEquals(0, event.popularCommunities)
        assertEquals(0, event.searchedCommunities)
        assertEquals(true, event.accountOver18)
        assertNull(event.accountSearchOver18)
    }

    @Test
    fun withoutASourceNothingIsPickedAndAnotherAccountIsRefused() = runBlocking {
        assertEquals(
            RandomCommunityPick.Failed,
            viewModel(random = null).communities().randomCommunity(accountA, RandomCommunityKind.SFW) { false },
        )
        assertEquals(
            RandomCommunityPick.Failed,
            viewModel(random = OnlySfwSource()).communities().randomCommunity(accountB, RandomCommunityKind.SFW) { false },
        )
    }

    @Test
    fun thePreferenceReadAndTheOptInAreBoundToTheActiveAccount() = runBlocking {
        val service = FakeAccessService()
        val viewModel = viewModel(random = null, service = service)

        assertEquals(service.known, viewModel.communities().readNsfwAccountPreferences(accountA))
        assertEquals(QuarantineOptInResult.Sent, viewModel.communities().optInToQuarantinedCommunity(accountA, "kept"))
        viewModel.communities().readNsfwAccountPreferences(accountB)
        viewModel.communities().optInToQuarantinedCommunity(accountB, "kept")

        assertEquals(listOf(accountA to true, accountB to false), service.reads)
        assertEquals(listOf(Triple(accountA, "kept", true), Triple(accountB, "kept", false)), service.optIns)
    }

    @Test
    fun withoutTheServiceTheReadFailsAndTheOptInIsRefused() = runBlocking {
        val viewModel = viewModel(random = null, service = null)

        assertEquals(NsfwPreferencesResult.Failed, viewModel.communities().readNsfwAccountPreferences(accountA))
        assertEquals(QuarantineOptInResult.Refused(null), viewModel.communities().optInToQuarantinedCommunity(accountA, "kept"))
    }

    private fun viewModel(
        random: RandomCommunitySource?,
        service: RedditCommunityAccessService? = null,
    ) = AuthConnectViewModel(
        ApplicationProvider.getApplicationContext<Application>(),
        unavailableAuthApplicationRuntime().copy(
            redditRandomCommunityLoader = random,
            communityAccessService = service,
            accountSessionDirectory = ActiveDirectory(accountA),
        ),
    )

    /** Offers only SFW communities, so the NSFW kind finds none. */
    private class OnlySfwSource : RandomCommunitySource {
        private val read = RandomCommunityRead.Read(listOf(RandomCommunityCandidate("plain", nsfw = false, needsCheck = false)))
        override suspend fun search(account: String, query: String, sort: CommunityDiscoverySort, includeOver18: Boolean) = read
        override suspend fun recentPostCommunities(account: String) = read
        override suspend fun newCommunities(account: String, includeOver18: Boolean) = read
        override suspend fun newestPost(account: String, community: String): NewestPost = NewestPost.None
    }

    private class FakeAccessService : RedditCommunityAccessService {
        val known = NsfwPreferencesResult.Known(NsfwAccountPreferences(over18 = true, searchIncludeOver18 = null))
        val reads = mutableListOf<Pair<String, Boolean>>()
        val optIns = mutableListOf<Triple<String, String, Boolean>>()

        override suspend fun read(account: String, isCurrent: () -> Boolean): NsfwPreferencesResult {
            reads += account to isCurrent()
            return known
        }

        override suspend fun optIn(account: String, communityName: String, isCurrent: () -> Boolean): QuarantineOptInResult {
            optIns += Triple(account, communityName, isCurrent())
            return QuarantineOptInResult.Sent
        }
    }

    private class ActiveDirectory(private val active: String) : AccountSessionDirectory {
        override fun snapshot() = AccountSessionDirectorySnapshot(
            accounts = listOf("reddit:a", "reddit:b").map { id ->
                AccountSessionSummary(
                    stableId = id,
                    username = id.removePrefix("reddit:"),
                    source = AccountSessionSource.AUTHENTICATED,
                    state = AccountSessionState.CONNECTED,
                    providerLabel = "Reddit",
                )
            },
            activeAccountId = active,
        )

        override fun selectAccount(stableId: String) = snapshot()
    }
}
