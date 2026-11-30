package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.harness.SUBSHELL_PACKAGE_DIR
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Media audit 2026-11-28, findings 2 and 7. Both are about which scope or thread
 * code runs on; Robolectric sees neither a row leaving mid-download with a real
 * MediaStore nor disk access on the main thread, so the source is read.
 */
class MediaAudit01SourcePolicyTest {
    private fun source(relative: String) = File("src/main/java/$SUBSHELL_PACKAGE_DIR/$relative").readText()

    /** MEDIAAUDIT01_THE_FEED_MEDIA_SHEET_OUTLIVES_ITS_ROW_V1 (finding 2, LOWUI6). */
    @Test
    fun theFeedMediaSheetRunsInTheScopeThatOutlivesTheRow() {
        val postMedia = source("ui/components/MediaComponents.kt")
            .substringAfter("fun PostMedia(")
            .substringBefore("\n}\n")
        assertTrue(postMedia.contains("val mediaScope = mediaActionScope"))
        assertFalse(postMedia.contains("rememberCoroutineScope()"))
    }

    /** MEDIAAUDIT01_STAGING_FILES_ARE_TOUCHED_OFF_THE_MAIN_THREAD_V1 (finding 7). */
    @Test
    fun sharedMediaIsListedOnlyOnTheIoDispatcher() {
        val actions = source("ui/MediaPostActions.kt")
        val callers = Regex("""sharedMediaDirectory\(context\)""").findAll(actions).map { match ->
            actions.substring(0, match.range.first).substringAfterLast("private suspend fun ").substringBefore("(")
        }.toList()
        assertEquals(listOf("stagingDirectoryOffTheMainThread", "stageBytes"), callers)
        assertTrue(actions.contains("private suspend fun stagingDirectoryOffTheMainThread(context: Context): File? = withContext(Dispatchers.IO) {"))
    }
}
