package io.github.brealorg.subshell.offline

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Media audit 2026-11-28, finding 3: a write cut off left its `.part` behind,
 * uncounted, never trimmed and not removed by Clear.
 * MEDIAAUDIT01_A_FAILED_WRITE_LEAVES_NO_PART_FILE_V1.
 */
class MediaAudit01StoreTest {
    private val directory: File = Files.createTempDirectory("mediaaudit01").toFile()
    private val uri = "https://i.redd.it/mediaaudit01.png"

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun partFor(uri: String) = File(
        directory,
        MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) } + ".part",
    )

    @Test
    fun aWriteThatFailsLeavesNoPartBehind() {
        // The temporary file cannot be written: its name is taken by an empty folder.
        partFor(uri).mkdirs()

        assertFalse(OfflineImageStore(directory).write(uri, ByteArray(64) { 1 }))

        assertFalse("the failed write's .part is left", partFor(uri).exists())
    }

    @Test
    fun clearRemovesALeftOverPart() {
        val store = OfflineImageStore(directory)
        assertTrue(store.write(uri, ByteArray(64) { 1 }))
        val leftOver = partFor("https://i.redd.it/cut-off.png").apply { writeBytes(ByteArray(32)) }

        store.clear()

        assertFalse("Clear left a .part", leftOver.exists())
        assertEquals(0L, store.sizeBytes())
        assertEquals(emptyList<String>(), directory.listFiles()?.map(File::getName).orEmpty())
    }
}
