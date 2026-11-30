package io.github.brealorg.subshell.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomFeedManagementPolicyTest {
    // The feed count ("1 feed", "2 feeds") is a plural resource now
    // (CUSTOMFEEDAUDIT01_CUSTOM_FEED_TEXTS_ARE_RESOURCES_V1); CustomFeedAudit01TextsTest checks it.

    @Test
    fun redditMultiPathIsParsedWithoutResluggingDisplayName() {
        assertEquals(
            listOf("user", "brealorg", "m", "android"),
            customFeedPathSegments("/user/brealorg/m/android"),
        )
        assertEquals(
            listOf("api", "multi", "user", "brealorg", "m", "android"),
            customFeedApiPathSegments("/user/brealorg/m/android"),
        )
    }

    @Test
    fun malformedMultiPathsAreRejected() {
        assertNull(customFeedPathSegments("/r/android"))
        assertNull(customFeedPathSegments("/user/brealorg/m/android/extra"))
        assertNull(customFeedPathSegments("/user/brealorg/x/android"))
    }
}
