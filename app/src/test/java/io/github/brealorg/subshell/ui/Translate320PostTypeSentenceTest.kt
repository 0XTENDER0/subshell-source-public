package io.github.brealorg.subshell.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TRANSLATE14_A_REFUSED_POST_TYPE_IS_A_WHOLE_SENTENCE_V1 (found by the es-419 draft, #299): the
 * composer put the English type name ("link", "media") into a translated sentence, so Norwegian
 * read "tillater ikke link-innlegg". Each post type has its own whole sentence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Translate320PostTypeSentenceTest {
    private val textOnly = ComposerCommunityPolicy(community = "subshell", allowedPostTypes = setOf(ComposerPostType.TEXT))
    private val linkDraft = PostComposerDraft(type = ComposerPostType.LINK, community = "subshell", title = "A link post")
    private val mediaDraft = PostComposerDraft(type = ComposerPostType.MEDIA, community = "subshell", title = "A media post")

    @Test
    fun englishNamesTheTypeInItsOwnSentence() {
        assertEquals("This community doesn't allow link posts", validatePostComposerDraft(linkDraft, listOf("subshell"), textOnly)?.s)
        assertEquals("This community doesn't allow media posts", validatePostComposerDraft(mediaDraft, listOf("subshell"), textOnly)?.s)
    }

    @Test
    @Config(qualifiers = "nb")
    fun norwegianReadsNorwegianTypes() {
        assertEquals("Dette fellesskapet tillater ikke lenkeinnlegg", validatePostComposerDraft(linkDraft, listOf("subshell"), textOnly)?.s)
        assertEquals("Dette fellesskapet tillater ikke medieinnlegg", validatePostComposerDraft(mediaDraft, listOf("subshell"), textOnly)?.s)
    }
}
