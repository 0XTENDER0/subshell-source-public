package io.github.brealorg.subshell.data.network

import io.github.brealorg.subshell.data.error.REDDIT_BLOCK_PAGE_REASON
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIAG05_THE_EXPECTED_MORECHILDREN_BLOCK_IS_NOT_A_REFUSAL_V1 */
class Diag05ExpectedMoreChildrenBlockTest {
    @Test
    fun onlyTheMoreChildrenBlockPageIsExpected() {
        assertTrue(isExpectedRedditRefusal("/api/morechildren", 403, REDDIT_BLOCK_PAGE_REASON))
        assertTrue(isExpectedRedditRefusal("/api/morechildren/", 403, REDDIT_BLOCK_PAGE_REASON))
        // The same block elsewhere is news, as is any other answer from morechildren.
        assertFalse(isExpectedRedditRefusal("/api/info", 403, REDDIT_BLOCK_PAGE_REASON))
        assertFalse(isExpectedRedditRefusal("/r/subshell/hot", 403, REDDIT_BLOCK_PAGE_REASON))
        assertFalse(isExpectedRedditRefusal("/api/morechildren", 403, null))
        assertFalse(isExpectedRedditRefusal("/api/morechildren", 401, REDDIT_BLOCK_PAGE_REASON))
        assertFalse(isExpectedRedditRefusal("/api/morechildren", 429, null))
    }
}
