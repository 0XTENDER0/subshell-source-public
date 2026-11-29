package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RedditCommentSort
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TRANSLATE14_COMMENT_SORTS_HAVE_RESOURCES_V1 (language pass on the Pixel 6, 2026-11-28): the post
 * screen showed the comment sort's English code name ("Best", "Sort comments: Best") in Norwegian
 * and Spanish. Each sort has a resource; the post screen shows it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Translate320CommentSortLabelTest {
    private fun labels() = ApplicationProvider.getApplicationContext<Application>().let { context ->
        RedditCommentSort.entries.map { sort -> context.getString(sort.labelRes) }
    }

    @Test
    fun englishKeepsReddit_sNames() {
        assertEquals(listOf("Best", "Top", "New", "Controversial", "Old"), labels())
    }

    @Test
    @Config(qualifiers = "nb")
    fun norwegian() {
        assertEquals(listOf("Best", "Topp", "Nye", "Kontroversielle", "Eldste"), labels())
    }

    @Test
    @Config(qualifiers = "b+es+419")
    fun latinAmericanSpanish() {
        assertEquals(listOf("Mejores", "Más votados", "Nuevos", "Polémicos", "Antiguos"), labels())
    }
}
