package io.github.brealorg.subshell.ui.screens

import io.github.brealorg.subshell.harness.readSourceText
import io.github.brealorg.subshell.harness.SUBSHELL_PACKAGE_DIR
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mute01A1PresentationPolicyTest {
    private fun source(relative: String): String {
        val path = File("src/main/java/${SUBSHELL_PACKAGE_DIR}/$relative")
        check(path.isFile) { "Missing source fixture: ${path.path}" }
        return path.readSourceText()
    }

    @Test
    fun postOverflowUsesTimedMuteSheetInsteadOfPreviewToast() {
        val source = source("ui/components/Common.kt")

        assertTrue(source.contains("Mute ${'$'}{state.subredditLabel(post.community)}…"))
        assertTrue(source.contains("CommunityMuteSheet("))
        assertTrue(source.contains("state.muteCommunity(post.community, expiresAtEpochMillis)"))
        assertTrue(source.contains("state.unmuteCommunity(post.community)"))
        assertFalse(source.contains("Mute flow preview"))
    }

    @Test
    fun communitySurfaceOffersMuteAndUnmuteWithoutBlockingDirectAccess() {
        val source = source("ui/screens/CommunityScreen.kt")

        assertTrue(source.contains("\"Mute community…\""))
        assertTrue(source.contains("\"Unmute community\""))
        assertTrue(source.contains("CommunityMuteSheet("))
        assertTrue(source.contains("state.openSearch()"))
        assertTrue(source.contains("communityFeedPostsInDisplayOrder("))
    }

    @Test
    fun homeProjectionFiltersBeforeLazyItemsAndRefreshesAtExpiry() {
        val source = source("ui/screens/HomeScreen.kt")
        val projection = source.indexOf("filterMutedCommunityPosts(")
        // ISSUE234_FEED_POST_LAYOUTS_V1: the posts are emitted through feedPostItems now.
        val lazyItems = source.indexOf("feedPostItems(visiblePosts")

        assertTrue(projection >= 0)
        assertTrue(lazyItems > projection)
        // COMMUNITYAUDIT01_AN_EXPIRED_MUTE_ENDS_ON_RETURN_V1: Home's expiry refresh is the shared
        // effect, which also reads the clock again on every return.
        assertTrue(source.contains("CommunityMuteClockEffect(state)"))
        val effect = source("ui/app/CommunityMuteClock.kt")
        assertTrue(effect.contains("state.millisUntilNextCommunityMuteExpiry()"))
        assertTrue(effect.contains("state.refreshCommunityMuteClock()"))
        assertTrue(source.contains("Muted communities fill this page"))
    }

    @Test
    fun durationSheetIncludesPresetsCustomTimeAndIndefiniteMute() {
        val source = source("ui/components/CommunityMuteSheet.kt")

        assertTrue(source.contains("CommunityMutePreset.entries"))
        assertTrue(source.contains("\"Until…\""))
        assertTrue(source.contains("DatePickerDialog("))
        assertTrue(source.contains("TimePickerDialog("))
        assertTrue(source.contains("CommunityMutePreset.INDEFINITE"))
    }
}
