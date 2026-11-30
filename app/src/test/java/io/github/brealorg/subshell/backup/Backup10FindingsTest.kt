package io.github.brealorg.subshell.backup

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.sync.MemoryFolder
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** BACKUP10 (code review of backup and restore, 2026-11-22): each finding. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Backup10FindingsTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var now = 1_000_000L

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(application)
        application.getSharedPreferences("subshell_backup_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(application.filesDir, "settings_snapshots").deleteRecursively()
    }

    private fun repository() = SettingsBackupRepository(application, "test", { now })

    @Test
    fun restoringTheOldestSafetyBackupAtTheLimitDoesNotDeleteIt() {
        val repository = repository()
        repository.setSafetySnapshotRetention(BackupRetention.FIVE)
        val first = repository.saveSyncSafetySnapshot("Safety 1", portableState())
        repeat(4) { index ->
            now += 1_000
            repository.saveSyncSafetySnapshot("Safety ${index + 2}", portableState())
        }
        now += 1_000
        repository.prepareRestore(id = first.id, currentSettings = SubshellSettings())

        assertTrue("the restored backup is still there", repository.listSnapshots().any { it.id == first.id })
    }

    @Test
    fun aBackupFromANewerBuildIsNeverWrittenOverButADamagedOneIs() {
        val folder = MemoryFolder()
        val newer = """{"schemaVersion": 99, "id": "x", "somethingNew": true}"""
        folder.files["x.subshell-settings.json"] = newer
        folder.files["y.subshell-settings.json"] = "{ damaged"
        val vault = SettingsBackupVault(folder)
        val read = vault.readSnapshots()
        assertEquals(setOf("x.subshell-settings.json"), read.protectedNames)

        vault.sync(
            snapshots = listOf(snapshot("x"), snapshot("y")),
            existingSnapshots = emptyMap(),
            generatedAtEpochMillis = 1L,
            protectedNames = read.protectedNames,
        )
        assertEquals("the newer build's file is untouched", newer, folder.files["x.subshell-settings.json"])
        assertEquals("y", SettingsSnapshotCodec.decode(folder.files.getValue("y.subshell-settings.json")).id)
    }

    @Test
    fun aFileAnotherDeviceWroteDuringAPushIsReadAfterwards() {
        val before = mapOf("a.subshell-settings.json" to "1|1", "manifest.json" to "1|1")
        val mine = before + ("manifest.json" to "2|2") + ("b.subshell-settings.json" to "3|3")
        assertNotNull(signatureAfterPush(before, mine, touched = setOf("manifest.json", "b.subshell-settings.json")))
        // Another device deleted a backup and rewrote the deletion list meanwhile.
        val theirs = mine - "a.subshell-settings.json" + ("deleted-backups.json" to "4|4")
        assertNull(signatureAfterPush(before, theirs, touched = setOf("manifest.json", "b.subshell-settings.json")))
    }

    @Test
    fun anExistingFileIsWrittenInPlaceWithoutAMomentWithoutIt() {
        val created = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val folder = object : MemoryFolder() {
            override fun create(name: String, mimeType: String): io.github.brealorg.subshell.backup.VaultDocument {
                created += name
                return super.create(name, mimeType)
            }
            override fun delete(document: io.github.brealorg.subshell.backup.VaultDocument) {
                deleted += document.name
                super.delete(document)
            }
        }
        folder.files["manifest.json"] = "{}"
        folder.files["a.subshell-settings.json"] = SettingsSnapshotCodec.encode(snapshot("a", name = "Old name"))
        SettingsBackupVault(folder).sync(listOf(snapshot("a", name = "New name")), existingSnapshots = emptyMap(), generatedAtEpochMillis = 1L)

        assertEquals(emptyList<String>(), created)
        assertEquals(emptyList<String>(), deleted)
        assertEquals("New name", SettingsSnapshotCodec.decode(folder.files.getValue("a.subshell-settings.json")).name)
    }

    @Test
    fun anImportLeavesOutWhatThisDeviceKeepsOffBackups() {
        val repository = repository()
        repository.setUserTagsBackupEnabled(true)
        repository.setHiddenCommunitiesBackupEnabled(true)
        val made = repository.saveCurrent(
            name = "From the other phone",
            settings = SubshellSettings(),
            hiddenCommunityNamesByAccount = mapOf("me" to setOf("secret")),
            userTagsByAccount = mapOf("me" to mapOf("spez" to PortableUserTag("x", "RED", "private"))),
        )
        val json = SettingsSnapshotCodec.encode(made)
        repository.setUserTagsBackupEnabled(false)
        repository.setHiddenCommunitiesBackupEnabled(false)

        val imported = repository.importSnapshot(json)
        assertNull(imported.userTagsByAccount)
        assertNull(imported.hiddenCommunityNamesByAccount)
    }

    @Test
    fun aBackupKeepsEveryItemAndATooLargeOneIsRefusedWithItsReason() {
        val repository = repository()
        val many = (1..1_200).map { "community$it" }.toSet()
        val saved = repository.saveCurrent(
            name = "Big",
            settings = SubshellSettings(),
            favoriteCommunityNamesByAccount = mapOf("me" to many),
        )
        assertEquals(1_200, saved.favoriteCommunityNamesByAccount!!.getValue("me").size)

        val huge = (1..20_000).map { "c$it".padEnd(450, 'x') }.toSet()
        try {
            repository.saveCurrent(name = "Huge", settings = SubshellSettings(), favoriteCommunityNamesByAccount = mapOf("me" to huge))
            fail("a backup larger than a reader takes is refused")
        } catch (refused: BackupFailureException) {
            assertEquals("BACKUP_TOO_LARGE", refused.failureDetails.providerCode?.value)
        }
    }

    @Test
    fun aStoredBackupWithAMuteThatExpiredReadsTheSameAsBefore() {
        val repository = repository()
        repository.setCommunityMutesBackupEnabled(true)
        val saved = repository.saveCurrent(
            name = "Muted",
            settings = SubshellSettings(),
            communityMutesByAccount = mapOf("me" to listOf(PortableCommunityMute("news", now + 60_000))),
        )
        val before = repository.listSnapshots().first { it.id == saved.id }
        now += 10 * 60_000
        val after = repository.listSnapshots().first { it.id == saved.id }
        assertEquals(before, after)
    }

    private fun snapshot(id: String, name: String = id) = SettingsSnapshot(
        id = id,
        name = name,
        createdAtEpochMillis = 1L,
        appVersion = "test",
        kind = SnapshotKind.MANUAL,
        deviceId = "phone",
        settings = SubshellSettings(),
    )

    private fun portableState() = io.github.brealorg.subshell.ui.PortableBackupState(
        settings = SubshellSettings(),
        joinedCommunityIdsByAccount = emptyMap(),
        favoriteCommunityNamesByAccount = emptyMap(),
        favoriteCustomFeedPathsByAccount = emptyMap(),
        hiddenCommunityNamesByAccount = emptyMap(),
        communityMutesByAccount = emptyMap(),
        postComposerDraftsByAccount = emptyMap(),
        moderatorSavedResponses = emptyList(),
        userTagsByAccount = emptyMap(),
    )
}
