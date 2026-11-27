package io.github.brealorg.subshell.data.reading

import io.github.brealorg.subshell.data.cache.CachePayloadSeal
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * SEALAUDIT01 (code review of the sealed storage layer, 2026-11-26): the reading counts when the
 * seal fails and when the days file cannot be opened.
 */
class SealAudit01ReadingStatsTest {
    private val directory: File = Files.createTempDirectory("sealaudit01-reading").toFile()
    private val day = 20_000L
    private val daysFile get() = File(directory, "days-v1.log")

    @After
    fun clean() {
        directory.deleteRecursively()
    }

    private fun store(seal: CachePayloadSeal) = ReadingStatsStore(directory, today = { day }, sealOf = { seal })

    private fun good(keyByte: Int = 1) = CipherCachePayloadSeal(SoftwareAesCipher(keyByte))

    private fun recorded(): ReadingStatsStore = store(good()).apply {
        setEnabled(true)
        record("reddit:a", "pics", opens = 2, seconds = 60)
    }

    // SEALAUDIT01_A_FAILED_SEAL_KEEPS_THE_DAYS_FILE_V1
    @Test
    fun aRecordThatCannotBeSealedKeepsWhatWasRecorded() {
        recorded()

        store(CipherCachePayloadSeal(SoftwareAesCipher(1, failToSeal = true)))
            .record("reddit:a", "news", opens = 1, seconds = 30)

        assertFalse(daysFile.readText().startsWith(CachePayloadSeal.UNAVAILABLE_PREFIX))
        val after = store(good()).summary("reddit:a")
        assertEquals(listOf("pics"), after.communities.map { it.communityName })
        assertEquals(60L, after.communities.single().seconds)
    }

    // SEALAUDIT01_CLEAR_REMOVES_A_DAYS_FILE_THAT_CANNOT_BE_OPENED_V1
    @Test
    fun clearRemovesTheReadingHistoryAlsoWhenItCannotBeOpened() {
        recorded()

        store(good(keyByte = 2)).clear()

        assertFalse(daysFile.exists())
        assertEquals(emptyList<CommunityReading>(), store(good()).summary("reddit:a").communities)
    }
}
