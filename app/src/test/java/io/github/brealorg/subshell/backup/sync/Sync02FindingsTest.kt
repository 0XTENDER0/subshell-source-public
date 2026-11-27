package io.github.brealorg.subshell.backup.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.PortablePostComposerDraft
import io.github.brealorg.subshell.backup.PortableUserTag
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.backup.VaultDocument
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.PortableBackupState
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.app.applyDeviceSync
import io.github.brealorg.subshell.ui.app.syncDevicesOnce
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SYNC02 (code review of two-way sync, 2026-11-22): each finding as devices over one folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sync02FindingsTest {
    private val all = SyncModule.entries.toSet()
    private val day = 24L * 60L * 60L * 1_000L

    private fun lists(
        favorites: Map<String, Set<String>> = emptyMap(),
        hidden: Map<String, Set<String>> = emptyMap(),
        tags: Map<String, Map<String, PortableUserTag>> = emptyMap(),
    ) = PortableBackupState(
        settings = SubshellSettings(),
        joinedCommunityIdsByAccount = emptyMap(),
        favoriteCommunityNamesByAccount = favorites,
        favoriteCustomFeedPathsByAccount = emptyMap(),
        hiddenCommunityNamesByAccount = hidden,
        communityMutesByAccount = emptyMap(),
        postComposerDraftsByAccount = emptyMap(),
        moderatorSavedResponses = emptyList(),
        userTagsByAccount = tags,
    )

    /** One device; its lists change as a restore would change them (a present account replaces, a missing one stays). */
    private class Device(val id: String, var lists: PortableBackupState)

    private fun round(device: Device, folder: MemoryFolder, now: Long, modules: Set<SyncModule> = all, ownOverride: SyncFile? = null): SyncFile {
        val plan = planDeviceSync(folder, device.id, device.lists, modules, now, ownOverride)
        val synced = plan.lists
        device.lists = device.lists.copy(
            favoriteCommunityNamesByAccount = device.lists.favoriteCommunityNamesByAccount + synced.favoriteCommunityNamesByAccount.orEmpty(),
            hiddenCommunityNamesByAccount = device.lists.hiddenCommunityNamesByAccount + synced.hiddenCommunityNamesByAccount.orEmpty(),
            userTagsByAccount = device.lists.userTagsByAccount + synced.userTagsByAccount.orEmpty(),
        )
        return ownSyncFile(device.id, device.id, plan, now)
    }

    private fun roundAndWrite(device: Device, folder: MemoryFolder, now: Long, modules: Set<SyncModule> = all) {
        writeOwnSyncFile(folder, round(device, folder, now, modules))
    }

    @Test
    fun anAccountSignedInOnOnlyOneDeviceKeepsItsListsEverywhere() {
        val folder = MemoryFolder()
        val phone = Device("phone", lists(favorites = mapOf("x" to setOf("cats"), "y" to setOf("dogs"))))
        val tablet = Device("tablet", lists(favorites = mapOf("y" to emptySet())))
        roundAndWrite(phone, folder, 1_000)
        roundAndWrite(tablet, folder, 2_000)
        roundAndWrite(tablet, folder, 3_000)
        roundAndWrite(phone, folder, 4_000)

        assertEquals(setOf("cats"), phone.lists.favoriteCommunityNamesByAccount["x"])
        assertEquals(setOf("dogs"), tablet.lists.favoriteCommunityNamesByAccount["y"])
        assertFalse("the tablet holds nothing for x", "x" in tablet.lists.favoriteCommunityNamesByAccount)
    }

    @Test
    fun aListSwitchedOffAndOnAgainDeletesNothingElsewhere() {
        val folder = MemoryFolder()
        val a = Device("a", lists(hidden = mapOf("me" to emptySet())))
        val b = Device("b", lists(hidden = mapOf("me" to setOf("foo"))))
        roundAndWrite(b, folder, 1_000)
        roundAndWrite(a, folder, 2_000, modules = all - SyncModule.HIDDEN_COMMUNITIES)
        roundAndWrite(a, folder, 3_000) // switched back on
        roundAndWrite(b, folder, 4_000)

        assertEquals(setOf("foo"), b.lists.hiddenCommunityNamesByAccount["me"])
        assertEquals(setOf("foo"), a.lists.hiddenCommunityNamesByAccount["me"])
    }

    @Test
    fun aFileLeftByADeviceThatStoppedSyncingNeverBringsADeletionBack() {
        val folder = MemoryFolder()
        val phone = Device("phone", lists(favorites = mapOf("me" to setOf("foo"))))
        val tablet = Device("tablet", lists(favorites = mapOf("me" to setOf("foo"))))
        roundAndWrite(phone, folder, 1_000)
        roundAndWrite(tablet, folder, 2_000) // the tablet's last round
        phone.lists = phone.lists.copy(favoriteCommunityNamesByAccount = mapOf("me" to emptySet()))
        roundAndWrite(phone, folder, 1 * day)
        roundAndWrite(phone, folder, 120 * day)
        roundAndWrite(phone, folder, 121 * day)

        assertEquals(emptySet<String>(), phone.lists.favoriteCommunityNamesByAccount["me"])
    }

    @Test
    fun aNewDeviceWithOldDataTakesTheNewerStateInsteadOfOverwritingIt() {
        val folder = MemoryFolder()
        val tag = { note: String -> mapOf("me" to mapOf("spez" to PortableUserTag("x", "red", note))) }
        val a = Device("a", lists(favorites = mapOf("me" to setOf("foo")), tags = tag("old")))
        roundAndWrite(a, folder, 1_000)
        a.lists = a.lists.copy(favoriteCommunityNamesByAccount = mapOf("me" to emptySet()), userTagsByAccount = tag("new"))
        roundAndWrite(a, folder, 2_000)
        // Restored from a month-old backup, then sync switched on.
        val c = Device("c", lists(favorites = mapOf("me" to setOf("foo", "bar")), tags = tag("old")))
        roundAndWrite(c, folder, 3_000)
        roundAndWrite(a, folder, 4_000)

        assertEquals(setOf("bar"), c.lists.favoriteCommunityNamesByAccount["me"])
        assertEquals("new", c.lists.userTagsByAccount.getValue("me").getValue("spez").note)
        assertEquals("only what was new on c reaches a", setOf("bar"), a.lists.favoriteCommunityNamesByAccount["me"])
        assertEquals("new", a.lists.userTagsByAccount.getValue("me").getValue("spez").note)
    }

    @Test
    fun aChangeFromAClockAheadCountsAsNowAndADeletionFromTheFutureStillExpires() {
        val folder = MemoryFolder()
        val a = Device("a", lists(favorites = mapOf("me" to setOf("foo"))))
        val fast = Device("fast", lists(favorites = mapOf("me" to setOf("foo"))))
        roundAndWrite(a, folder, 1_000)
        roundAndWrite(fast, folder, 1_000 + 365 * day) // a year ahead
        a.lists = a.lists.copy(favoriteCommunityNamesByAccount = mapOf("me" to emptySet()))
        roundAndWrite(a, folder, 5_000)
        roundAndWrite(a, folder, 6_000)
        assertEquals("a's removal is not undone by a year-ahead clock", emptySet<String>(), a.lists.favoriteCommunityNamesByAccount["me"])

        val key = SyncKey(SyncModule.FAVORITE_COMMUNITIES, "me", "foo")
        val clamped = planDeviceSync(MemoryFolder().apply {
            files[syncFileName("fast")] = encodeSyncFile(SyncFile("fast", "Fast", 400 * day, listOf(SyncRecord(key, null, 400 * day, "fast"))))
        }, "a", lists(favorites = mapOf("me" to emptySet())), all, now = 10 * day)
        assertEquals(10 * day, clamped.merged.getValue(key).updatedAt)
        assertTrue(SyncPeer("fast", "Fast", 10 * day + 6 * 60_000L).aheadMillis(10 * day) > SYNC_CLOCK_AHEAD_WARNING_MS)
    }

    @Test
    fun anUnwrittenRoundIsNotReadAsDeletionsMadeHere() {
        val folder = MemoryFolder()
        val tablet = Device("tablet", lists(favorites = mapOf("me" to setOf("foo"))))
        val phone = Device("phone", lists(favorites = mapOf("me" to setOf("foo"))))
        roundAndWrite(tablet, folder, 1_000)
        roundAndWrite(phone, folder, 2_000)
        phone.lists = phone.lists.copy(favoriteCommunityNamesByAccount = mapOf("me" to emptySet()))
        roundAndWrite(phone, folder, 3_000)
        // The tablet takes the removal, but its file cannot be written.
        val unwritten = round(tablet, folder, 4_000)
        assertEquals(emptySet<String>(), tablet.lists.favoriteCommunityNamesByAccount["me"])
        phone.lists = phone.lists.copy(favoriteCommunityNamesByAccount = mapOf("me" to setOf("foo")))
        roundAndWrite(phone, folder, 5_000) // added back
        writeOwnSyncFile(folder, round(tablet, folder, 6_000, ownOverride = unwritten))
        roundAndWrite(phone, folder, 7_000)

        assertEquals(setOf("foo"), phone.lists.favoriteCommunityNamesByAccount["me"])
        assertEquals(setOf("foo"), tablet.lists.favoriteCommunityNamesByAccount["me"])
    }

    private val application = ApplicationProvider.getApplicationContext<Application>()

    private fun freshRepository(folder: MemoryFolder, now: () -> Long = { 2_000L }): SettingsBackupRepository {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        return SettingsBackupRepository(application, "test", now, folder).also { it.setDeviceSyncEnabled(true) }
    }

    @Test
    fun theSafetyBackupLeavesOutWhatTheReaderKeepsOffBackups() {
        val repository = freshRepository(MemoryFolder())
        repository.setPostComposerDraftsBackupEnabled(false)
        repository.setUserTagsBackupEnabled(false)
        val current = lists(tags = mapOf("me" to mapOf("spez" to PortableUserTag("x", "red", "private")))).copy(
            postComposerDraftsByAccount = mapOf("me" to listOf(PortablePostComposerDraft(
                id = "d1", community = "test", type = "TEXT", title = "secret", body = "", linkUrl = "", inputMode = "MARKDOWN",
                nsfw = false, spoiler = false, sendReplies = true, createdAtEpochMs = 1, updatedAtEpochMs = 1,
            ))),
        )
        val snapshot = repository.saveSyncSafetySnapshot("Before syncing", current)
        assertNull(snapshot.postComposerDraftsByAccount)
        assertNull(snapshot.userTagsByAccount)
    }

    private fun signedInState() = SubshellState(
        initialAccountSessions = listOf(
            io.github.brealorg.subshell.data.account.AccountSessionSummary(
                stableId = "reddit:me",
                username = "me",
                source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
                state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
                providerLabel = "Reddit",
            ),
        ),
        initialActiveAccountId = "reddit:me",
    )

    @Test
    fun aSyncLeavesTheReadersRevealedMediaAndOtherLiveStateAlone() = runBlocking {
        val folder = MemoryFolder()
        val repository = freshRepository(folder)
        val state = signedInState()
        syncDevicesOnce(state, repository, "Before syncing")
        state.pendingDeviceSyncPlan?.let { plan -> state.pendingDeviceSyncPlan = null; applyDeviceSync(state, repository, plan, "Before syncing") }
        state.revealMedia("t3_abc")
        val account = state.captureFavoriteCommunityNamesByAccount().keys.first()
        folder.files[syncFileName("tablet")] = encodeSyncFile(
            SyncFile("tablet", "Tablet", 1_500, listOf(SyncRecord(SyncKey(SyncModule.FAVORITE_COMMUNITIES, account, "news"), "{}", 1_500, "tablet"))),
        )
        syncDevicesOnce(state, repository, "Before syncing")

        assertTrue("the favourite arrived", "news" in state.captureFavoriteCommunityNamesByAccount().getValue(account))
        assertTrue("revealed media stays revealed", "t3_abc" in state.revealedMediaIds)
    }

    @Test
    fun aFailedWriteThroughTheRepositoryIsRememberedForTheNextRound() = runBlocking {
        var failing = false
        val folder = object : MemoryFolder() {
            override fun write(document: VaultDocument, content: String) {
                if (failing) error("the folder is gone for a moment")
                super.write(document, content)
            }
        }
        var now = 2_000L
        val repository = freshRepository(folder) { now }
        val state = signedInState()
        syncDevicesOnce(state, repository, "Before syncing")
        state.pendingDeviceSyncPlan?.let { plan -> state.pendingDeviceSyncPlan = null; applyDeviceSync(state, repository, plan, "Before syncing") }
        val account = state.captureFavoriteCommunityNamesByAccount().keys.first()
        val key = SyncKey(SyncModule.FAVORITE_COMMUNITIES, account, "news")
        fun tablet(vararg records: SyncRecord, at: Long) {
            folder.files[syncFileName("tablet")] = encodeSyncFile(SyncFile("tablet", "Tablet", at, records.toList()))
        }
        tablet(SyncRecord(key, "{}", 2_100, "tablet"), at = 2_100)
        now = 2_500L
        syncDevicesOnce(state, repository, "Before syncing")
        assertTrue("news" in state.captureFavoriteCommunityNamesByAccount().getValue(account))
        // The tablet removes it; this phone takes the removal but cannot write its file.
        tablet(SyncRecord(key, null, 3_000, "tablet"), at = 3_000)
        failing = true
        now = 3_200L
        syncDevicesOnce(state, repository, "Before syncing")
        assertFalse("news" in state.captureFavoriteCommunityNamesByAccount().getValue(account))
        // The tablet adds it back; the folder is reachable again.
        tablet(SyncRecord(key, "{}", 3_500, "tablet"), at = 3_500)
        failing = false
        now = 4_000L
        syncDevicesOnce(state, repository, "Before syncing")

        assertTrue("the re-add is not undone", "news" in state.captureFavoriteCommunityNamesByAccount().getValue(account))
        val mine = decodeSyncFileOrNull(folder.files.entries.first { it.key != syncFileName("tablet") }.value)!!
        assertFalse("news is not written as removed here", mine.records.first { it.key == key }.deleted)
    }
}
