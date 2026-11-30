package io.github.brealorg.subshell.data.privateprefs

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.TextPostWriteRequest
import io.github.brealorg.subshell.data.cache.CachePayloadSeal
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.data.drafts.TextPostSubmitAttemptStore
import io.github.brealorg.subshell.ui.userTagsPreferenceKey
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEALAUDIT01 (code review of the sealed storage layer, 2026-11-26): what the sealed preferences
 * say about a write, the start-up sweep against a write made meanwhile, and a Keystore that only
 * has a bad moment.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SealAudit01PrefsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val raw: SharedPreferences = context.getSharedPreferences("sealaudit01", Context.MODE_PRIVATE)
    private val notesKey = userTagsPreferenceKey("reddit:me")

    @Before
    fun clean() {
        raw.edit().clear().commit()
    }

    private fun good(keyByte: Int = 1): CachePayloadSeal = CipherCachePayloadSeal(SoftwareAesCipher(keyByte))

    /** The Keystore is not answering: nothing opens and nothing seals, and the failure says nothing about the value. */
    private object NotAnswering : CachePayloadSeal {
        override val encrypts = true
        override val currentPrefix = CachePayloadSeal.SEALED_PREFIX
        override fun seal(plain: String, place: String) = CachePayloadSeal.UNAVAILABLE_PREFIX
        override fun open(stored: String, place: String): String = throw IllegalStateException("The Keystore did not answer")
    }

    // SEALAUDIT01_A_DROPPED_SEALED_VALUE_FAILS_THE_COMMIT_V1
    @Test
    fun aCommitWhoseSealedValueCouldNotBeSealedSaysSoAndWritesNothing() {
        val prefs = SealedKeysPreferences(raw, { CipherCachePayloadSeal(SoftwareAesCipher(1, failToSeal = true)) })

        val committed = prefs.edit().putString(notesKey, "a note").putString("plain_setting", "x").commit()

        assertFalse(committed)
        assertFalse(raw.contains(notesKey))
        assertFalse(raw.contains("plain_setting"))
    }

    // The same rule seen from the post guard: nothing is sent without a staged attempt (LOWCRASH01).
    @Test
    fun aPostAttemptThatCouldNotBeSealedIsNotStaged() {
        val prefs = SealedKeysPreferences(raw, { CipherCachePayloadSeal(SoftwareAesCipher(1, failToSeal = true)) })
        val store = TextPostSubmitAttemptStore(prefs)

        assertThrows(IllegalStateException::class.java) {
            store.stage(TextPostWriteRequest(accountStableId = "reddit:me", community = "subshell", title = "Title", text = "Body"))
        }
    }

    // SEALAUDIT01_THE_SWEEP_NEVER_OVERWRITES_A_NEWER_WRITE_V1: the first start after an update from
    // a build that stored the value in plain text; the reader changes it while the sweep seals.
    @Test
    fun theStartUpSweepLeavesAValueWrittenDuringItAlone() {
        raw.edit().putString(notesKey, "old").commit()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = object : CachePayloadSeal by good() {
            @Volatile var first = true
            override fun seal(plain: String, place: String): String {
                if (first) {
                    first = false
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
                return good().seal(plain, place)
            }
        }
        val prefs = SealedKeysPreferences(raw, { slow })
        val sweep = Thread { prefs.sealLegacyValues() }.apply { start() }
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        assertTrue(prefs.edit().putString(notesKey, "new").commit())
        release.countDown()
        sweep.join(5_000)

        assertEquals("new", prefs.getString(notesKey, null))
        assertEquals("new", SealedKeysPreferences(raw, { good() }).getString(notesKey, null))
    }

    // SEALAUDIT01_ONLY_A_LOST_VALUE_IS_KEPT_ASIDE_V1: a value that cannot be opened only because the
    // Keystore has a bad moment is not copied aside as unreadable.
    @Test
    fun aKeystoreThatDoesNotAnswerLeavesNoUnreadableCopy() {
        SealedKeysPreferences(raw, { good() }).edit().putString(notesKey, "a note").commit()
        val sealed = raw.getString(notesKey, null)

        SealedKeysPreferences(raw, { NotAnswering }).edit().putString(notesKey, "changed").commit()

        assertFalse(raw.contains(SealedKeysPreferences.UNREADABLE_KEY_PREFIX + notesKey))
        assertEquals(sealed, raw.getString(notesKey, null))
        assertEquals("a note", SealedKeysPreferences(raw, { good() }).getString(notesKey, null))
    }

    // The other side: a value under another key is lost for good and is still kept aside on a write.
    @Test
    fun aValueUnderAnotherKeyIsStillKeptAside() {
        SealedKeysPreferences(raw, { good(keyByte = 1) }).edit().putString(notesKey, "a note").commit()
        val sealed = raw.getString(notesKey, null)

        SealedKeysPreferences(raw, { good(keyByte = 2) }).edit().putString(notesKey, "changed").commit()

        assertEquals(sealed, raw.getString(SealedKeysPreferences.UNREADABLE_KEY_PREFIX + notesKey, null))
    }

    // SEALAUDIT01_AN_OPENED_VALUE_IS_REMEMBERED_BY_KEY_V1: an opened value is opened once, a new one
    // again, and the old memory does not answer for the new value.
    @Test
    fun anOpenedValueIsOpenedOnceAndFollowsEveryWrite() {
        var opens = 0
        val counting = object : CachePayloadSeal by good() {
            override fun open(stored: String, place: String): String {
                opens += 1
                return good().open(stored, place)
            }
        }
        SealedKeysPreferences(raw, { good() }).edit().putString(notesKey, "first").commit()
        val prefs = SealedKeysPreferences(raw, { counting })

        repeat(3) { assertEquals("first", prefs.getString(notesKey, null)) }
        assertEquals(1, opens)

        SealedKeysPreferences(raw, { good() }).edit().putString(notesKey, "second").commit()
        assertEquals("second", prefs.getString(notesKey, null))
        assertEquals(2, opens)
        prefs.edit().putString(notesKey, "third").commit()
        assertEquals("third", prefs.getString(notesKey, null))
        assertEquals(2, opens)
        prefs.edit().remove(notesKey).commit()
        assertNull(prefs.getString(notesKey, null))
    }
}
