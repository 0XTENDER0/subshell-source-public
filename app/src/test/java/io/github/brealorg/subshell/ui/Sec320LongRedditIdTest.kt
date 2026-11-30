package io.github.brealorg.subshell.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SEC320_A_REDDIT_ID_HAS_A_REDDIT_LENGTH_V1 (#320 adb run, E18): a link with a 100 000-character
 * post id (`/comments/<id>`, `redd.it/<id>`) was taken as a post, and opening it lowercased the id
 * once per post in memory on the main thread until Android showed "isn't responding". Reddit's
 * ids are short base36 strings, so anything longer is not a Reddit id.
 */
class Sec320LongRedditIdTest {
    private val longId = "a".repeat(100_000)

    @Test
    fun aLinkWithAnOverlongIdIsNotAPost() {
        assertNull(resolveRedditTarget("https://www.reddit.com/comments/$longId"))
        assertNull(resolveRedditTarget("https://redd.it/$longId"))
        assertNull(resolveRedditTarget("t3_$longId"))
        assertFalse(resolveRedditTarget("https://www.reddit.com/r/pics/comments/1abcxyz/t/$longId/") is RedditTarget.Comment)
        assertFalse(resolveRedditTarget("https://www.reddit.com/r/pics/s/$longId") is RedditTarget.ShareLink)
    }

    @Test
    fun anOverlongIdMatchesNoPost() {
        assertNull(redditPostTargetKey(longId))
        assertNull(redditPostTargetKey("1abc\u00e9xy"))
        assertFalse(redditTargetMatchesPost(longId, longId))
    }

    @Test
    fun realIdsStillResolve() {
        assertEquals(RedditTarget.Post("1abcxyz"), resolveRedditTarget("https://redd.it/1abcxyz"))
        // The longest base36 id a 64-bit number gives (13 characters).
        assertEquals(RedditTarget.Post("1y2p0ij32e8e7"), resolveRedditTarget("https://www.reddit.com/comments/1y2p0ij32e8e7"))
        assertEquals(
            RedditTarget.Comment("1abcxyz", "m1x2y3z"),
            resolveRedditTarget("https://www.reddit.com/r/pics/comments/1abcxyz/t/m1x2y3z/"),
        )
        assertTrue(resolveRedditTarget("https://www.reddit.com/r/pics/s/AbCdEf1234") is RedditTarget.ShareLink)
        assertTrue(redditTargetMatchesPost("t3_1ABCXYZ", "1abcxyz"))
    }
}
