package io.github.brealorg.subshell.offline

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** ISSUE265_SAVE_FOR_OFFLINE_V1 (owner 2026-10-27): 500 MB for saved images. */
internal const val OFFLINE_IMAGE_STORE_MAX_BYTES = 500L * 1_024L * 1_024L

/** ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1 (owner 2026-11-24): a fixed 512 MB, apart from the video cache. */
internal const val IMAGE_DISK_CACHE_MAX_BYTES = 512L * 1_024L * 1_024L

/**
 * ISSUE265_SAVE_FOR_OFFLINE_V1: images saved for offline reading, one file per
 * image address, in no-backup storage so Android neither backs them up nor
 * clears them as cache. When the total goes over [maxBytes] the images read
 * least recently go first. The image loader reads here before the network.
 */
internal class OfflineImageStore(
    private val directory: File,
    private val maxBytes: Long = OFFLINE_IMAGE_STORE_MAX_BYTES,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) {
    // OFFLINEAUDIT01_ONE_LOCK_PER_FOLDER_V1 (code review 2026-11-26): the lock was per instance, but
    // the activity (again on every recreation), the save worker and the Settings rows each make
    // one for the same folder; a clear during a save, or two writes of one picture, ran at once.
    private val folder: FolderState = folderState(directory)
    private val lock: Any get() = folder

    fun contains(uri: String): Boolean = fileFor(uri).isFile

    /** The saved bytes, or null; a read counts as use for the size limit. */
    fun read(uri: String): ByteArray? = synchronized(lock) {
        val file = fileFor(uri)
        if (!file.isFile) return null
        try {
            file.readBytes().also { file.setLastModified(nowEpochMillis()) }
        } catch (_: IOException) {
            null
        }
    }

    /** Saves [bytes] for [uri] (replacing an older copy), then trims to the limit. */
    fun write(uri: String, bytes: ByteArray): Boolean = synchronized(lock) {
        if (bytes.isEmpty() || bytes.size > maxBytes) return false
        // MEDIAAUDIT01_A_FAILED_WRITE_LEAVES_NO_PART_FILE_V1: a write cut off (disk
        // full) left its .part behind, uncounted, never trimmed and not cleared.
        val temporary = File(directory, fileFor(uri).name + PART_SUFFIX)
        try {
            directory.mkdirs()
            val target = fileFor(uri)
            val total = knownTotalLocked()
            val replaced = if (target.isFile) target.length() else 0L
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(target)) {
                temporary.delete()
                return false
            }
            target.setLastModified(nowEpochMillis())
            folder.totalBytes = total - replaced + bytes.size
            trimLocked()
            true
        } catch (_: IOException) {
            temporary.delete()
            false
        }
    }

    fun sizeBytes(): Long = synchronized(lock) { files().sumOf(File::length).also { folder.totalBytes = it } }

    fun clear() = synchronized(lock) {
        files().forEach(File::delete)
        directory.listFiles()?.filter { it.isFile && it.name.endsWith(PART_SUFFIX) }?.forEach(File::delete)
        folder.totalBytes = null
    }

    /**
     * OFFLINEAUDIT01_A_WRITE_DOES_NOT_LIST_THE_FOLDER_V1 (code review 2026-11-26): every write
     * listed and measured the whole folder (thousands of files in the 512 MB image cache) while
     * holding the lock every read takes. The total is counted once and kept; the folder is listed
     * again only when the total says it is over the limit (Android clearing the cache folder only
     * makes the kept total too high, which leads to a recount).
     */
    private fun knownTotalLocked(): Long =
        folder.totalBytes ?: files().sumOf(File::length).also { folder.totalBytes = it }

    private fun trimLocked() {
        if (knownTotalLocked() <= maxBytes) return
        var total = files().sumOf(File::length)
        if (total > maxBytes) {
            files().sortedBy(File::lastModified).forEach { file ->
                if (total <= maxBytes) return@forEach
                val length = file.length()
                if (file.delete()) total -= length
            }
        }
        folder.totalBytes = total
    }

    private fun files(): List<File> =
        directory.listFiles()?.filter { it.isFile && !it.name.endsWith(PART_SUFFIX) }.orEmpty()

    private fun fileFor(uri: String): File = File(directory, sha256(uri))

    /** The lock and the kept total of one folder, shared by every store on it. */
    private class FolderState {
        var totalBytes: Long? = null
    }

    companion object {
        private const val PART_SUFFIX = ".part"

        private val folders = java.util.concurrent.ConcurrentHashMap<String, FolderState>()

        private fun folderState(directory: File): FolderState =
            folders.getOrPut(directory.absoluteFile.normalize().path) { FolderState() }

        fun forContext(context: Context): OfflineImageStore =
            OfflineImageStore(File(context.applicationContext.noBackupFilesDir, "offline-images"))

        /**
         * ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1: the same least-recently-used
         * file store as display cache in cacheDir, so Android may also clear
         * it when space runs low; Settings › Media cache clears it with video.
         */
        fun forImageCache(context: Context): OfflineImageStore =
            OfflineImageStore(File(context.applicationContext.cacheDir, "image-cache"), IMAGE_DISK_CACHE_MAX_BYTES)

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte) }
    }
}
