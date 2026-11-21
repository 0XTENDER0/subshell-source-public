package io.github.brealorg.subshell.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.ui.SwipeDistance
import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.VoteControlMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SWIPEACTION04_THE_ROW_FOLLOWS_THE_FINGER_PAST_ITS_ANCHOR_V1 (Pixel 11, 2026-11-20): the
 * row stopped at half its width while the finger went on to the screen edge, and the swipe
 * looked stuck. Past the anchor the row follows the finger; the action still runs once, on
 * release, and the row comes all the way back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwipeAction04FollowsTheFingerComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var rights = 0
    private var lefts = 0

    private fun show(withLeft: Boolean = false) {
        val upvote = voteSwipeActionVisual(
            direction = 1,
            label = UiText.Plain("Upvote"),
            palette = VoteColorPalette.RED_BLUE,
            mode = VoteControlMode.COMFORTABLE,
            enabled = true,
        )
        val downvote = voteSwipeActionVisual(
            direction = -1,
            label = UiText.Plain("Downvote"),
            palette = VoteColorPalette.RED_BLUE,
            mode = VoteControlMode.COMFORTABLE,
            enabled = true,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalSwipeDistance provides SwipeDistance.STANDARD) {
                SwipeActionSurface(
                    enabled = true,
                    leftAction = if (withLeft) downvote else null,
                    rightAction = upvote,
                    onLeft = { lefts += 1 },
                    onRight = { rights += 1 },
                    modifier = Modifier.width(360.dp).height(96.dp),
                ) { contentModifier ->
                    Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun left() = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left

    // The row is clipped to its shape: pulled left, its left edge stays put and the
    // right edge moves.
    private fun right() = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.right

    private fun dp(px: Float) = with(composeRule.density) { px.toDp().value }

    @Test
    fun theRowFollowsTheFingerPastHalfItsWidthAndComesBackOnRelease() {
        show()
        val rest = left()
        composeRule.onNodeWithTag("card").performTouchInput {
            down(Offset(20.dp.toPx(), centerY))
            repeat(50) { moveBy(Offset(6.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        val held = dp(left() - rest)
        // 300 dp of finger, less the touch slop; the anchor is at 180 dp.
        assertTrue("row is at $held dp while the finger is at 320 dp", held > 260f)
        assertEquals(0, rights)

        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, rights)
        assertEquals(rest, left(), 1f)
    }

    @Test
    fun theRowNeverPassesTheCardsEdge() {
        show()
        val rest = left()
        composeRule.onNodeWithTag("card").performTouchInput {
            down(Offset(20.dp.toPx(), centerY))
            repeat(60) { moveBy(Offset(10.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        assertTrue("row went ${dp(left() - rest)} dp", dp(left() - rest) <= 361f)
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, rights)
        assertEquals(rest, left(), 1f)
    }

    @Test
    fun takingTheSwipeBackFromPastTheAnchorRunsNothing() {
        show()
        val rest = left()
        composeRule.onNodeWithTag("card").performTouchInput {
            down(Offset(20.dp.toPx(), centerY))
            repeat(50) { moveBy(Offset(6.dp.toPx(), 0f), delayMillis = 30) }
            repeat(50) { moveBy(Offset(-6.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        // Back where it started (the touch slop stays behind), not stuck at the anchor.
        assertTrue("row is at ${dp(left() - rest)} dp", dp(left() - rest) < 20f)
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(0, rights)
        assertEquals(rest, left(), 1f)
    }

    @Test
    fun aSideWithoutAnActionGetsNoOvershoot() {
        show(withLeft = false)
        val rest = right()
        composeRule.onNodeWithTag("card").performTouchInput {
            down(Offset(300.dp.toPx(), centerY))
            repeat(40) { moveBy(Offset(-6.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        assertEquals(rest, right(), 1f)
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(0, rights)
        assertEquals(0, lefts)
    }

    @Test
    fun theLeftSideFollowsTheFingerToo() {
        show(withLeft = true)
        val rest = right()
        composeRule.onNodeWithTag("card").performTouchInput {
            down(Offset(340.dp.toPx(), centerY))
            repeat(50) { moveBy(Offset(-6.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        assertTrue("row is at ${dp(right() - rest)} dp", dp(right() - rest) < -260f)
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, lefts)
        assertEquals(rest, right(), 1f)
    }
}
