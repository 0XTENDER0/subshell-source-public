package io.github.brealorg.subshell.backup.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.BackupVaultFolder
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.backup.SnapshotKind
import io.github.brealorg.subshell.backup.VaultDocument
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.app.applyDeviceSync
import io.github.brealorg.subshell.ui.app.syncDevicesOnce
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A backup folder in memory, shared by "devices" as a synced folder would be. */
internal open class MemoryFolder : BackupVaultFolder {
    val files = linkedMapOf<String, String>()
    override fun list() = files.keys.map { VaultDocument(it, files.getValue(it).length.toLong(), 0L, it) }
    override fun read(document: VaultDocument, maxChars: Int) = files.getValue(document.handle as String)
    override fun create(name: String, mimeType: String): VaultDocument { files[name] = ""; return VaultDocument(name, 0, 0, name) }
    override fun write(document: VaultDocument, content: String) { files[document.handle as String] = content }
    override fun delete(document: VaultDocument) { files.remove(document.handle as String) }
    override fun rename(document: VaultDocument, newName: String): VaultDocument? = null
}

/** SYNC01_DEVICES_KEEP_IN_STEP_THROUGH_THE_BACKUP_FOLDER_V1: devices over one folder, end to end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sync01DevicesTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val account = "reddit:me"

    private fun peerFile(folder: MemoryFolder, deviceId: String, vararg records: SyncRecord) {
        folder.files[syncFileName(deviceId)] = encodeSyncFile(SyncFile(deviceId, "Tablet", 1_000, records.toList()))
    }

    private fun favorite(name: String, at: Long, device: String = "tablet", deleted: Boolean = false) =
        SyncRecord(SyncKey(SyncModule.FAVORITE_COMMUNITIES, account, name), if (deleted) null else "{}", at, device)

    private fun setup(folder: MemoryFolder, now: Long): Pair<SubshellState, SettingsBackupRepository> {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val repository = SettingsBackupRepository(application, "test", { now }, folder)
        repository.setDeviceSyncEnabled(true)
        val state = SubshellState(
            initialAccountSessions = listOf(
                io.github.brealorg.subshell.data.account.AccountSessionSummary(
                    stableId = account,
                    username = "me",
                    source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
                    state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
                    providerLabel = "Reddit",
                ),
            ),
            initialActiveAccountId = account,
        )
        state.restoreBackupState(
            settings = state.captureSettings(),
            joinedCommunityIdsByAccount = null,
            favoriteCommunityNamesByAccount = mapOf(account to setOf("cats")),
        )
        return state to repository
    }

    @Test
    fun theFirstSyncAsksAndThenJoinsBothDevices() = runBlocking {
        val folder = MemoryFolder()
        peerFile(folder, "tablet", favorite("dogs", 500))
        val (state, repository) = setup(folder, now = 2_000)

        syncDevicesOnce(state, repository, "Before syncing")
        val plan = state.pendingDeviceSyncPlan
        assertNotNull("the first sync waits for a yes", plan)
        assertEquals(setOf("cats"), state.captureFavoriteCommunityNamesByAccount()[account])
        assertEquals(1, plan!!.counts.getValue(SyncModule.FAVORITE_COMMUNITIES).added)

        state.pendingDeviceSyncPlan = null
        applyDeviceSync(state, repository, plan, "Before syncing")
        assertEquals(setOf("cats", "dogs"), state.captureFavoriteCommunityNamesByAccount()[account])
        assertTrue(repository.listSnapshots().any { it.kind == SnapshotKind.SAFETY && it.name == "Before syncing" })
        val mine = decodeSyncFileOrNull(folder.files.getValue(syncFileName(plan.let { folder.files.keys.first { it != syncFileName("tablet") }.removeSuffix(SYNC_FILE_SUFFIX) })))!!
        assertEquals(setOf("cats", "dogs"), mine.records.filter { !it.deleted }.map { it.key.key }.toSet())
    }

    @Test
    fun afterTheFirstSyncARemovalOnTheOtherDeviceAppliesWithoutAsking() = runBlocking {
        val folder = MemoryFolder()
        peerFile(folder, "tablet", favorite("dogs", 500))
        val (state, repository) = setup(folder, now = 2_000)
        syncDevicesOnce(state, repository, "Before syncing")
        applyDeviceSync(state, repository, state.pendingDeviceSyncPlan!!.also { state.pendingDeviceSyncPlan = null }, "Before syncing")

        peerFile(folder, "tablet", favorite("dogs", 500), favorite("cats", 3_000, deleted = true))
        val later = SettingsBackupRepository(application, "test", { 4_000L }, folder)
        syncDevicesOnce(state, later, "Before syncing")
        assertNull(state.pendingDeviceSyncPlan)
        assertEquals(setOf("dogs"), state.captureFavoriteCommunityNamesByAccount()[account])
    }

    @Test
    fun aChangeMadeWhileTheSyncWorkedSkipsTheRound() = runBlocking {
        val folder = MemoryFolder()
        peerFile(folder, "tablet", favorite("dogs", 500))
        val (state, repository) = setup(folder, now = 2_000)
        syncDevicesOnce(state, repository, "Before syncing")
        val plan = state.pendingDeviceSyncPlan!!
        state.pendingDeviceSyncPlan = null
        state.restoreBackupState(
            settings = state.captureSettings(),
            joinedCommunityIdsByAccount = null,
            favoriteCommunityNamesByAccount = mapOf(account to setOf("cats", "birds")),
        )
        applyDeviceSync(state, repository, plan, "Before syncing")
        assertEquals(setOf("cats", "birds"), state.captureFavoriteCommunityNamesByAccount()[account])
        assertTrue(folder.files.keys.none { it != syncFileName("tablet") })
    }

    @Test
    fun withSyncOffNothingIsReadOrWritten() = runBlocking {
        val folder = MemoryFolder()
        peerFile(folder, "tablet", favorite("dogs", 500))
        val (state, repository) = setup(folder, now = 2_000)
        repository.setDeviceSyncEnabled(false)
        syncDevicesOnce(state, repository, "Before syncing")
        assertNull(state.pendingDeviceSyncPlan)
        assertEquals(1, folder.files.size)
    }

    @Test
    fun theOtherDevicesAreListed() {
        val folder = MemoryFolder()
        peerFile(folder, "tablet", favorite("dogs", 500))
        folder.files["broken" + SYNC_FILE_SUFFIX] = "{ nope"
        val (_, repository) = setup(folder, now = 2_000)
        val (peers, unreadable) = repository.deviceSyncPeers()
        assertEquals(listOf("tablet"), peers.map { it.deviceId })
        assertEquals(1, unreadable)
    }
}
