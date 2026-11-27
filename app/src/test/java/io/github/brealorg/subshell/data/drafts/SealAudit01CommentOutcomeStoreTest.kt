package io.github.brealorg.subshell.data.drafts

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.account.CommentWriteRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEALAUDIT01_ONE_BAD_COMMENT_ENTRY_KEEPS_THE_OTHERS_V1 (code review of the sealed storage layer,
 * 2026-11-26): the comments whose outcome is unknown are read one by one, as DATALOSS01 does for
 * posts; an entry that no longer reads is written back as it was.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SealAudit01CommentOutcomeStoreTest {
    private val preferences = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences("sealaudit01-comments", Context.MODE_PRIVATE)

    @Before
    fun clean() {
        preferences.edit().clear().commit()
    }

    private val good = """{"accountStableId":"reddit:alice","postId":"abc","targetStableKey":"post:abc",""" +
        """"parentFullname":"t3_abc","text":"hello","sort":"BEST","attemptStartedEpochSeconds":10}"""

    // An entry a later build can no longer read: a field it needs is missing, or a sort was renamed.
    private val missingField = """{"accountStableId":"reddit:bob","postId":"def","targetStableKey":"post:def",""" +
        """"parentFullname":"t3_def","sort":"BEST","attemptStartedEpochSeconds":11}"""
    private val renamedSort = """{"accountStableId":"reddit:carol","postId":"ghi","targetStableKey":"post:ghi",""" +
        """"parentFullname":"t3_ghi","text":"hi","sort":"GONE","attemptStartedEpochSeconds":12}"""

    @Test
    fun oneEntryThatNoLongerReadsKeepsTheOthers() {
        preferences.edit().putString(CommentSubmitUnknownOutcomeStore.KEY, "[$good,$missingField,$renamedSort]").commit()
        val store = CommentSubmitUnknownOutcomeStore(preferences)

        val loaded = store.load()

        assertEquals(listOf("reddit:alice"), loaded.map { it.request.accountStableId })
    }

    @Test
    fun anEntryThatNoLongerReadsIsWrittenBackAsItWas() {
        preferences.edit().putString(CommentSubmitUnknownOutcomeStore.KEY, "[$good,$missingField,$renamedSort]").commit()
        val store = CommentSubmitUnknownOutcomeStore(preferences)
        val another = UnknownCommentSubmit(
            CommentWriteRequest(
                accountStableId = "reddit:alice",
                postId = "xyz",
                targetStableKey = "post:xyz",
                parentFullname = "t3_xyz",
                text = "again",
                sort = RedditCommentSort.NEW,
            ),
            attemptStartedEpochSeconds = 20,
        )

        store.save(store.load() + another)
        store.save(emptyList())

        val stored = preferences.getString(CommentSubmitUnknownOutcomeStore.KEY, null).orEmpty()
        assertTrue(stored, stored.contains("reddit:bob") && stored.contains("reddit:carol"))
        assertEquals(emptyList<UnknownCommentSubmit>(), store.load())
    }
}
