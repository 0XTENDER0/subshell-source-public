package io.github.brealorg.subshell.backup

import android.content.ContentResolver
import android.net.Uri
import android.util.JsonWriter
import java.io.StringWriter

/**
 * Syncs the local backup history with a user-chosen folder, possibly shared
 * by several devices.
 *
 * BACKUP08_SAFE_VAULT_SYNC_V1:
 * - BACKUP10_A_FILE_IS_REPLACED_IN_PLACE_V1: an existing file is written in place. Deleting it
 *   first and renaming a temporary file over it left a moment with no file of that name, in
 *   which another device created one and the rename got a provider's '(1)' name nobody reads.
 *   A write cut short leaves a damaged file that the next push writes again; temporary files
 *   left by older builds are removed after an hour;
 * - a file this build cannot read no longer stops the sync: it is counted, and when it comes
 *   from a newer build or is too large to read (BACKUP10_A_NEWER_BACKUP_IS_NEVER_OVERWRITTEN_V1)
 *   it is never written over with this device's older copy;
 * - only files this device read and then removed locally are deleted, never
 *   a file another device added after the read, nor an unreadable one.
 */
class SettingsBackupVault internal constructor(
    private val folder: BackupVaultFolder,
    private val now: () -> Long = System::currentTimeMillis,
) {
    constructor(resolver: ContentResolver, treeUri: Uri) : this(SafBackupVaultFolder(resolver, treeUri))

    fun readSnapshots(): VaultSnapshotRead {
        val snapshots = mutableListOf<SettingsSnapshot>()
        var unreadableFiles = 0
        val protectedNames = hashSetOf<String>()
        folder.list()
            .filter { document -> document.name.endsWith(SNAPSHOT_FILE_SUFFIX) }
            .forEach { document ->
                if (document.size > MAX_SNAPSHOT_BYTES) {
                    unreadableFiles += 1
                    protectedNames += document.name
                    return@forEach
                }
                val text = runCatching { folder.read(document, MAX_SNAPSHOT_BYTES.toInt()) }.getOrNull()
                val snapshot = text?.let { runCatching { SettingsSnapshotCodec.decode(it) }.getOrNull() }
                if (snapshot == null) {
                    unreadableFiles += 1
                    if (text == null || writtenByANewerBuild(text)) protectedNames += document.name
                } else {
                    snapshots += snapshot
                }
            }
        val tombstoneDocument = folder.list().firstOrNull { it.name == TOMBSTONE_FILE_NAME }
        val tombstones = tombstoneDocument?.let { document ->
            runCatching { decodeBackupTombstonesOrNull(folder.read(document, MAX_SNAPSHOT_BYTES.toInt())) }
                .getOrNull()
        }
        return VaultSnapshotRead(
            snapshots = snapshots,
            protectedNames = protectedNames,
            unreadableFiles = unreadableFiles + if (tombstoneDocument != null && tombstones == null) 1 else 0,
            tombstones = tombstones.orEmpty(),
            tombstonesUnreadable = tombstoneDocument != null && tombstones == null,
        )
    }

    /**
     * LOW_BACKUP_UNCHANGED_FOLDER_IS_NOT_REREAD_V1 (OCB-454): names, sizes and
     * times of the folder's files; equal to the last read means nothing to
     * merge, so every file need not be read and decoded again.
     */
    fun listingSignature(): String = vaultSignatureOf(listing())

    /** Each file's size and time by name, for [signatureOf] and to see who else wrote. */
    fun listing(): Map<String, String> = folder.list()
        .associate { document -> document.name to "${document.size}|${document.lastModifiedEpochMillis}" }

    fun sync(
        snapshots: List<SettingsSnapshot>,
        existingSnapshots: Map<String, SettingsSnapshot>,
        generatedAtEpochMillis: Long,
        tombstones: Map<String, Long> = emptyMap(),
        // OCB-456: the folder's deletion list could not be read; it is left
        // as it is and no deletion is applied from this device's copy alone.
        vaultTombstonesUnreadable: Boolean = false,
        // BACKUP10_A_NEWER_BACKUP_IS_NEVER_OVERWRITTEN_V1: files of a newer build, never written over.
        protectedNames: Set<String> = emptySet(),
    ): Set<String> {
        val touched = hashSetOf<String>()
        val documents = folder.list()
        removeStaleTemporaryFiles(documents)
        val documentsByName = documents.associateBy(VaultDocument::name)
        snapshots.forEach { snapshot ->
            val name = snapshotFileName(snapshot.id)
            if (name in protectedNames) return@forEach
            if (documentsByName[name] == null || existingSnapshots[snapshot.id] != snapshot) {
                touched += name
                writeReplacing(
                    existing = documentsByName[name],
                    name = name,
                    content = SettingsSnapshotCodec.encode(snapshot),
                )
            }
        }

        val localIds = snapshots.mapTo(hashSetOf(), SettingsSnapshot::id)
        documents
            .filter { document -> document.name.endsWith(SNAPSHOT_FILE_SUFFIX) }
            .filter { document ->
                val id = document.name.removeSuffix(SNAPSHOT_FILE_SUFFIX)
                // BACKUP09: a tombstoned id is a known deletion, whoever made it.
                (id in existingSnapshots || id in tombstones) && id !in localIds
            }
            .filterNot { vaultTombstonesUnreadable }
            .forEach { document ->
                touched += document.name
                folder.delete(document)
            }

        if (tombstones.isNotEmpty() && !vaultTombstonesUnreadable) {
            touched += TOMBSTONE_FILE_NAME
            writeReplacing(
                existing = folder.list().firstOrNull { it.name == TOMBSTONE_FILE_NAME },
                name = TOMBSTONE_FILE_NAME,
                content = encodeBackupTombstones(tombstones),
            )
        }

        touched += MANIFEST_FILE_NAME
        writeReplacing(
            existing = folder.list().firstOrNull { it.name == MANIFEST_FILE_NAME },
            name = MANIFEST_FILE_NAME,
            content = encodeManifest(snapshots, generatedAtEpochMillis),
        )
        return touched
    }

    private fun writeReplacing(existing: VaultDocument?, name: String, content: String) {
        // BACKUP10_A_FILE_IS_REPLACED_IN_PLACE_V1
        folder.write(existing ?: folder.create(name, SNAPSHOT_MIME_TYPE), content)
    }

    private fun removeStaleTemporaryFiles(documents: List<VaultDocument>) {
        val cutoff = now() - STALE_TEMPORARY_FILE_MILLIS
        documents
            .filter { document -> TEMPORARY_MARKER in document.name }
            .filter { document -> document.lastModifiedEpochMillis in 1 until cutoff }
            .forEach { document -> runCatching { folder.delete(document) } }
    }

    private fun encodeManifest(snapshots: List<SettingsSnapshot>, generatedAtEpochMillis: Long): String {
        val output = StringWriter()
        JsonWriter(output).use { writer ->
            writer.setIndent("  ")
            writer.beginObject()
            writer.name("schemaVersion").value(SETTINGS_BACKUP_SCHEMA_VERSION.toLong())
            writer.name("generatedAtEpochMillis").value(generatedAtEpochMillis)
            writer.name("snapshots").beginArray()
            snapshots.sortedByDescending(SettingsSnapshot::createdAtEpochMillis).forEach { snapshot ->
                writer.beginObject()
                writer.name("id").value(snapshot.id)
                writer.name("name").value(snapshot.name)
                writer.name("createdAtEpochMillis").value(snapshot.createdAtEpochMillis)
                writer.name("appVersion").value(snapshot.appVersion)
                writer.name("kind").value(snapshot.kind.name)
                writer.name("deviceId").value(snapshot.deviceId)
                writer.name("file").value(snapshotFileName(snapshot.id))
                writer.endObject()
            }
            writer.endArray()
            writer.endObject()
        }
        return output.toString()
    }

    internal companion object {
        const val SNAPSHOT_MIME_TYPE = "application/json"
        const val SNAPSHOT_FILE_SUFFIX = ".subshell-settings.json"
        const val MANIFEST_FILE_NAME = "manifest.json"
        const val TOMBSTONE_FILE_NAME = "deleted-backups.json"
        // MED5_READ_LIMIT_FITS_WHAT_BACKUPS_HOLD_V1 (OCB-455)
        const val MAX_SNAPSHOT_BYTES = 8_000_000L
        const val TEMPORARY_MARKER = ".tmp-"
        const val STALE_TEMPORARY_FILE_MILLIS = 60L * 60L * 1000L

        fun snapshotFileName(id: String) = "$id$SNAPSHOT_FILE_SUFFIX"

        /** A backup that names a schema later than this build's. */
        fun writtenByANewerBuild(text: String): Boolean = runCatching {
            val version = kotlinx.serialization.json.Json.parseToJsonElement(text)
                .let { it as kotlinx.serialization.json.JsonObject }["schemaVersion"]
                ?.let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() }
            version != null && version > SETTINGS_BACKUP_SCHEMA_VERSION
        }.getOrDefault(false)
    }
}

data class VaultSnapshotRead(
    val snapshots: List<SettingsSnapshot>,
    val protectedNames: Set<String> = emptySet(),
    val unreadableFiles: Int,
    val tombstones: Map<String, Long> = emptyMap(),
    val tombstonesUnreadable: Boolean = false,
)

/** OCB-454: the folder's state as one string; equal to the last read means nothing to read. */
internal fun vaultSignatureOf(listing: Map<String, String>): String =
    listing.entries.sortedBy { it.key }.joinToString("\n") { (name, entry) -> "$name|$entry" }

/**
 * BACKUP10_A_FILE_WRITTEN_MEANWHILE_IS_READ_V1: the folder after a push counts as read only when
 * every file that changed during it is one this push wrote or deleted; a file another device
 * wrote meanwhile (a deletion, a new backup) is read by the next refresh instead of skipped.
 */
internal fun signatureAfterPush(before: Map<String, String>, after: Map<String, String>, touched: Set<String>): String? {
    val changed = (before.keys + after.keys).filter { before[it] != after[it] }
    return if (changed.all { name -> name in touched || SettingsBackupVault.TEMPORARY_MARKER in name }) vaultSignatureOf(after) else null
}
