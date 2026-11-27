package io.github.brealorg.subshell.communityposts

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.inbox.InboxBackgroundSyncScheduler
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * NOTIFAUDIT01 (code review of new-post notifications, 2026-11-24): a stale run leaves the next
 * account's schedule, a logout forgets the account's notifications, a sync keeps this device's
 * watches, and one run reads the icon and the account directory once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotifAudit01ScheduleTest {

    // NOTIFAUDIT01_WHAT_WAS_SEEN_IS_SEALED_V1: the seen store is sealed; the Android Keystore is not
    // there under Robolectric, so a software key stands in for it.
    private val productionSealBefore = io.github.brealorg.subshell.data.cache.CachePayloadSeal.production

    @org.junit.Before
    fun useSoftwareSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = {
            io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal(
                io.github.brealorg.subshell.data.cache.SoftwareAesCipher(keyByte = 1),
            )
        }
    }

    @org.junit.After
    fun restoreSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = productionSealBefore
    }
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val alice = "reddit:redreader_compatibility:t2_alice"
    private val bob = "reddit:redreader_compatibility:t2_bob"

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun scheduled(name: String) =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()
            .filter { it.state != WorkInfo.State.CANCELLED }

    // NOTIFAUDIT01_A_STALE_CHECK_LEAVES_THE_NEW_ACCOUNTS_SCHEDULE_V1: alice's run finds alice gone
    // after bob became active and his check was scheduled under the same unique name.
    @Test
    fun aStaleCommunityCheckLeavesTheNextAccountsSchedule() {
        CommunityPostCheckScheduler.schedule(context, alice)
        CommunityPostCheckScheduler.schedule(context, bob)

        CommunityPostCheckScheduler.cancelIfStillFor(context, alice)
        assertEquals(1, scheduled(COMMUNITY_POST_CHECK_UNIQUE_WORK).size)

        CommunityPostCheckScheduler.cancelIfStillFor(context, bob)
        assertEquals(0, scheduled(COMMUNITY_POST_CHECK_UNIQUE_WORK).size)
    }

    @Test
    fun aStaleInboxCheckLeavesTheNextAccountsSchedule() {
        InboxBackgroundSyncScheduler.schedule(context, alice)
        InboxBackgroundSyncScheduler.schedule(context, bob)

        InboxBackgroundSyncScheduler.cancelIfStillFor(context, alice)
        assertEquals(1, scheduled(io.github.brealorg.subshell.inbox.INBOX_BACKGROUND_SYNC_UNIQUE_WORK).size)
    }

    private fun post(id: String) = Post(
        id = "t3_$id",
        community = "kotlin",
        author = "someone",
        age = "1m",
        title = "Post $id",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
        permalink = "/r/kotlin/comments/$id/slug/",
    )

    // NOTIFAUDIT01_LOGOUT_FORGETS_COMMUNITY_NOTIFICATIONS_V1
    @Test
    fun aLogoutForgetsTheAccountsNotificationsAndWhatItSaw() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        CommunityPostNotificationCenter.postNewPosts(context, alice, "kotlin", listOf(post("a")))
        CommunityPostNotificationCenter.postNewPosts(context, bob, "kotlin", listOf(post("b")))
        CommunityPostSeenStore(context).save(alice, "kotlin", watermark = 42L, nowEpochMillis = 1_000L)
        CommunityPostSeenStore(context).save(bob, "kotlin", watermark = 7L, nowEpochMillis = 1_000L)

        forgetCommunityPostNotificationsForAccount(context, alice)

        val left = context.getSystemService(NotificationManager::class.java).activeNotifications
        assertTrue("only bob's are left: ${left.map { it.tag }}", left.isNotEmpty())
        assertTrue(left.none { it.notification.extras.getCharSequence("android.text").toString() == "Post a" })
        assertNull(CommunityPostSeenStore(context).watermark(alice, "kotlin", nowEpochMillis = 2_000L))
        assertEquals(7L, CommunityPostSeenStore(context).watermark(bob, "kotlin", nowEpochMillis = 2_000L))
    }

    // NOTIFAUDIT01_A_SYNC_KEEPS_THIS_DEVICES_WATCHES_FIRST_V1: two devices with ten each.
    @Test
    fun aSyncThatBringsMoreThanTenKeepsThisDevicesOwn() {
        val here = (1..10).map { "k%02d".format(it) }.toSet()
        val there = (1..10).map { "a%02d".format(it) }.toSet()

        val limited = limitWatchedCommunityNamesKeepingCurrent(
            merged = mapOf(alice to here + there),
            current = mapOf(alice to here),
        )

        assertEquals(here, limited.getValue(alice))
    }

    // NOTIFAUDIT01_A_COMMUNITY_ICON_IS_READ_ONCE_PER_RUN_V1: a community without an icon.
    @Test
    fun aMissingIconIsReadOncePerRun() = runBlocking {
        val icons = mutableMapOf<String, android.graphics.Bitmap?>()
        var reads = 0
        repeat(2) { icons.getOrLoad("kotlin") { reads += 1; null } }
        assertEquals(1, reads)
    }

    // NOTIFAUDIT01_THE_ACCOUNT_DIRECTORY_IS_READ_ONCE_PER_RUN_V1
    @Test
    fun oneRunReadsTheAccountDirectoryOnce() = runBlocking {
        var hydrations = 0
        val directory = object : AccountSessionDirectory {
            private val snapshot = AccountSessionDirectorySnapshot(
                accounts = listOf(
                    AccountSessionSummary(alice, "alice", AccountSessionSource.AUTHENTICATED, AccountSessionState.CONNECTED, "Reddit"),
                ),
                activeAccountId = alice,
            )
            override fun snapshot() = snapshot
            override fun selectAccount(stableId: String) = snapshot
            override suspend fun hydratedSnapshot(): AccountSessionDirectorySnapshot {
                hydrations += 1
                return snapshot
            }
        }

        val account = communityWorkerAccount(directory, alice)

        assertEquals(CommunityWorkerAccount(signedIn = true, username = "alice"), account)
        assertEquals(1, hydrations)
        assertEquals(false, communityWorkerAccount(directory, bob).signedIn)
    }
}
