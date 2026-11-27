package io.github.brealorg.subshell.offline

import java.io.File
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * OFFLINEAUDIT01 (code review of Save for offline and the widgets, 2026-11-26): stores on one folder
 * share one lock, and a write does not list the folder.
 */
class OfflineAudit01StoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    // OFFLINEAUDIT01_ONE_LOCK_PER_FOLDER_V1: the activity's store and the Settings row's store.
    @Test
    fun aClearOnAnotherStoreWaitsForAWriteToTheSameFolder() {
        val folder = temporary.newFolder("images")
        val cleaner = OfflineImageStore(folder)
        var clearFinishedDuringTheWrite: Boolean? = null
        lateinit var writer: OfflineImageStore
        writer = OfflineImageStore(folder, nowEpochMillis = {
            if (clearFinishedDuringTheWrite == null) {
                val clearing = thread { cleaner.clear() }
                clearing.join(300)
                clearFinishedDuringTheWrite = !clearing.isAlive
            }
            1_000L
        })

        assertTrue(writer.write("https://i.redd.it/a.jpg", ByteArray(10) { 1 }))

        assertFalse("the clear ran inside the write", clearFinishedDuringTheWrite!!)
    }

    /** A folder that counts how often it is listed. */
    private class CountingFolder(path: String) : File(path) {
        var listings = 0

        override fun listFiles(): Array<File>? {
            listings += 1
            return super.listFiles()
        }
    }

    // OFFLINEAUDIT01_A_WRITE_DOES_NOT_LIST_THE_FOLDER_V1
    @Test
    fun writesUnderTheLimitListTheFolderOnce() {
        val folder = CountingFolder(temporary.newFolder("cache").path)
        val store = OfflineImageStore(folder, maxBytes = 1_000_000L)

        repeat(20) { index -> assertTrue(store.write("https://i.redd.it/$index.jpg", ByteArray(100) { 1 })) }

        assertEquals(1, folder.listings)
    }

    @Test
    fun theLimitStillHolds() {
        val folder = temporary.newFolder("small")
        val store = OfflineImageStore(folder, maxBytes = 1_000L, nowEpochMillis = { System.nanoTime() / 1_000 })

        repeat(30) { index -> store.write("https://i.redd.it/$index.jpg", ByteArray(100) { 1 }) }

        assertTrue(store.sizeBytes() <= 1_000L)
        assertTrue(store.contains("https://i.redd.it/29.jpg"))
    }
}
