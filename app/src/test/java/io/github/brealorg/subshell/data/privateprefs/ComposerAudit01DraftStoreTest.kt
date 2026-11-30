package io.github.brealorg.subshell.data.privateprefs

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.data.drafts.ComposerDraftStore
import io.github.brealorg.subshell.ui.PostComposerDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * COMPOSERAUDIT01_A_DRAFT_THAT_WAS_NOT_SAVED_SAYS_SO_V1: with the Keystore unable to seal, the
 * drafts are not written, and the store says so (it used to answer nothing, and the composer read
 * "Saved in Drafts").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComposerAudit01DraftStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val raw: SharedPreferences = context.getSharedPreferences("composeraudit01", Context.MODE_PRIVATE)
    private val draft = PostComposerDraft(id = "d1", community = "subshell", title = "A title", body = "A body")

    @Before
    fun clean() {
        raw.edit().clear().commit()
    }

    @Test
    fun aDraftThatCouldNotBeSealedIsReportedNotSaved() {
        val failing = SealedKeysPreferences(raw, { CipherCachePayloadSeal(SoftwareAesCipher(1, failToSeal = true)) })
        assertFalse(ComposerDraftStore(failing).save(listOf(draft)))
    }

    @Test
    fun aSealedDraftIsSavedAndReadBack() {
        val prefs = SealedKeysPreferences(raw, { CipherCachePayloadSeal(SoftwareAesCipher(1)) })
        assertTrue(ComposerDraftStore(prefs).save(listOf(draft)))
        assertEquals(listOf("d1"), ComposerDraftStore(prefs).load().map { it.id })
    }
}
