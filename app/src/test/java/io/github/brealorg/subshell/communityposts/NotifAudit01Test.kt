package io.github.brealorg.subshell.communityposts

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * NOTIFAUDIT01 (code review of new-post notifications, 2026-11-24): an unreadable watch list is not
 * an empty one, what was seen is not kept in plain text, and a check held back for hours still
 * notifies.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotifAudit01Test {

    // NOTIFAUDIT01_WHAT_WAS_SEEN_IS_SEALED_V1: the seen store is sealed; the Android Keystore is not
    // there under Robolectric, so a software key stands in for it.
    private val productionSealBefore = io.github.brealorg.subshell.data.cache.CachePayloadSeal.production

    @org.junit.Before
    fun useSoftwareSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = {
            io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal(
                io.github.brealorg.subshell.data.cache.SoftwareAesCipher(keyByte = 1),
            )
        }
    }

    @org.junit.After
    fun restoreSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = productionSealBefore
    }
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = "reddit:redreader_compatibility:t2_watcher"

    @Before
    fun clear() {
        context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // NOTIFAUDIT01_AN_UNREADABLE_WATCH_LIST_IS_NOT_AN_EMPTY_ONE_V1: a sealed value that will not
    // open (the Keystore key is gone, the value is damaged).
    @Test
    fun aWatchListThatCannotBeOpenedIsNotNothingWatched() {
        context.getSharedPreferences(SealedKeysPreferences.SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(communityPostWatchPreferenceKey(account), "e1:not-a-value-this-phone-can-open")
            .commit()

        assertNull(readWatchedCommunityNames(context, account))
    }

    @Test
    fun aMissingWatchListIsNothingWatched() {
        assertEquals(emptyList<String>(), readWatchedCommunityNames(context, "reddit:redreader_compatibility:t2_nobody"))
    }

    // NOTIFAUDIT01_WHAT_WAS_SEEN_IS_SEALED_V1
    @Test
    fun whatWasSeenNamesNeitherTheCommunityNorTheAccountInPlainText() {
        CommunityPostSeenStore(context).save(account, "secretnsfwcommunity", watermark = 42L, nowEpochMillis = 1_000L)
        CommunityPostSeenStore(context).save(
            account, "secretnsfwcommunity", watermark = 7L, nowEpochMillis = 1_000L, stream = CommunityStream.COMMENTS,
        )

        val file = context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).all
        val everything = file.keys.joinToString() + " " + file.values.joinToString()
        assertFalse(everything, everything.contains("secretnsfwcommunity", ignoreCase = true))
        assertFalse(everything, everything.contains("t2_watcher"))
        assertFalse(everything, everything.contains(android.util.Base64.encodeToString(account.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)))
        assertEquals(42L, CommunityPostSeenStore(context).watermark(account, "secretnsfwcommunity", nowEpochMillis = 2_000L))
        assertEquals(
            7L,
            CommunityPostSeenStore(context).watermark(account, "SecretNsfwCommunity", 2_000L, CommunityStream.COMMENTS),
        )
    }

    // NOTIFAUDIT01_A_CHECK_HELD_BACK_BY_ANDROID_STILL_NOTIFIES_V1: Doze or a standby bucket held the
    // 15-minute check overnight.
    @Test
    fun aCheckHeldBackOvernightKeepsWhatWasSeen() {
        val store = CommunityPostSeenStore(context)
        store.save(account, "kotlin", watermark = 42L, nowEpochMillis = 1_000L)

        assertEquals(42L, store.watermark(account, "kotlin", nowEpochMillis = 1_000L + 9L * 60L * 60L * 1_000L))
    }
}
