package io.github.brealorg.subshell.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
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
 * SWIPEACTION05_THE_ROW_GOES_BACK_OVER_THE_ACTION_IT_RAN_V1 (Pixel 11, 2026-11-20): a vote
 * switches its action off while Reddit answers and flips the label, right as the row heads
 * back. The background vanished while the row was still out, then the row came back: the
 * owner's "double blink". The row now goes back over the action as it looked on release.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwipeAction05ReturnsOverItsActionComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var commits = 0

    /** Like a real vote: the action flips its label and is off for 400 ms. */
    private fun show(reduceMotion: Boolean) {
        var voted by mutableStateOf(false)
        var inFlight by mutableStateOf(false)
        composeRule.setContent {
            androidx.compose.runtime.LaunchedEffect(inFlight) {
                if (inFlight) {
                    kotlinx.coroutines.delay(400)
                    inFlight = false
                }
            }
            val visual = voteSwipeActionVisual(
                direction = 1,
                label = UiText.Plain(if (voted) "Remove upvote" else "Upvote"),
                palette = VoteColorPalette.RED_BLUE,
                mode = VoteControlMode.COMFORTABLE,
                enabled = !inFlight,
            )
            SwipeActionSurface(
                enabled = true,
                leftAction = null,
                rightAction = visual,
                onLeft = {},
                onRight = { voted = !voted; inFlight = true; commits += 1 },
                reduceMotion = reduceMotion,
                modifier = Modifier.width(360.dp).height(96.dp),
            ) { contentModifier ->
                Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
            }
        }
        composeRule.waitForIdle()
    }

    private fun left() = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left

    private fun shown(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    /** Follows the release frame by frame; returns the frames the row was still out. */
    private fun releaseAndFollow(): Int {
        val rest = left()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("card").performTouchInput {
            swipeRight(startX = 20.dp.toPx(), endX = 250.dp.toPx(), durationMillis = 1_500L)
        }
        var outFrames = 0
        repeat(40) { frame ->
            composeRule.mainClock.advanceTimeByFrame()
            val out = left() - rest
            if (out > 1f) {
                outFrames += 1
                assertEquals("frame $frame: row ${out}px out without its background", 1, shown("Upvote"))
                assertEquals("frame $frame: the label changed on the way back", 0, shown("Remove upvote"))
            }
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(1, commits)
        assertEquals(rest, left(), 1f)
        return outFrames
    }

    @Test
    fun theRowGoesBackOverTheActionItRan() {
        show(reduceMotion = false)
        assertTrue("the row glides back", releaseAndFollow() > 3)
    }

    @Test
    fun withReducedMotionTheRowAndItsBackgroundGoTogether() {
        show(reduceMotion = true)
        releaseAndFollow()
    }
}

/**
 * SWIPEACTION06_NO_ANCHOR_DROPS_WHILE_THE_ROW_IS_OUT_V1 (Pixel 11, 2026-11-20, logged on the
 * phone): a real vote switches both vote swipes off while Reddit answers. The other side lost
 * its anchor mid-return and the row snapped home in one frame. With an action on each side
 * the row must glide back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwipeAction06BothSidesReturnComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theRowGlidesBackWhenTheVoteSwitchesBothSidesOff() {
        var inFlight by mutableStateOf(false)
        var sent by mutableStateOf(0)
        var commits = 0
        composeRule.setContent {
            // As on the phone: the vote shows as in flight about 50 ms after release, while
            // the row is already on its way back, and Reddit answers 400 ms later.
            androidx.compose.runtime.LaunchedEffect(sent) {
                if (sent > 0) {
                    kotlinx.coroutines.delay(50)
                    inFlight = true
                    kotlinx.coroutines.delay(400)
                    inFlight = false
                }
            }
            fun vote(direction: Int, label: String) = voteSwipeActionVisual(
                direction = direction,
                label = UiText.Plain(label),
                palette = VoteColorPalette.RED_BLUE,
                mode = VoteControlMode.COMFORTABLE,
                enabled = !inFlight,
            )
            SwipeActionSurface(
                enabled = true,
                leftAction = vote(1, "Upvote"),
                rightAction = vote(-1, "Downvote"),
                onLeft = { sent += 1; commits += 1 },
                onRight = { sent += 1; commits += 1 },
                modifier = Modifier.width(360.dp).height(96.dp),
            ) { contentModifier ->
                Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
            }
        }
        composeRule.waitForIdle()
        val rest = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("card").performTouchInput {
            swipeRight(startX = 20.dp.toPx(), endX = 250.dp.toPx(), durationMillis = 1_500L)
        }
        val path = mutableListOf<Float>()
        repeat(40) {
            composeRule.mainClock.advanceTimeByFrame()
            path += composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left - rest
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(1, commits)
        val biggestStep = path.zipWithNext { a, b -> a - b }.maxOrNull() ?: 0f
        val stepDp = with(composeRule.density) { biggestStep.toDp().value }
        assertTrue("the row jumped $stepDp dp in one frame: ${path.map { it.toInt() }}", stepDp < 60f)
        assertTrue("the row glides back over several frames", path.count { it > 1f } > 3)
        assertEquals(rest, composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left, 1f)
    }
}

/** SWIPEACTION07 (review 2026-11-21): the anchor kept for the return is not a door for the finger. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwipeAction07ReviewComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun vote(direction: Int, label: String, enabled: Boolean) = voteSwipeActionVisual(
        direction = direction,
        label = UiText.Plain(label),
        palette = VoteColorPalette.RED_BLUE,
        mode = VoteControlMode.COMFORTABLE,
        enabled = enabled,
    )

    // SWIPEACTION07_A_SWITCHED_OFF_SIDE_IS_HELD_ONLY_ON_THE_WAY_BACK_V1
    @Test
    fun aFingerCannotPullTheRowIntoASwitchedOffSide() {
        var commits = 0
        composeRule.setContent {
            SwipeActionSurface(
                enabled = true,
                leftAction = vote(1, "Upvote", enabled = false),
                rightAction = vote(-1, "Downvote", enabled = true),
                onLeft = { commits += 1 },
                onRight = { commits += 1 },
                modifier = Modifier.width(360.dp).height(96.dp),
            ) { contentModifier ->
                Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
            }
        }
        composeRule.waitForIdle()
        // Pulled left, the clipped row's right edge moves in.
        val restRight = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.right
        var leftmost = restRight
        composeRule.onNodeWithTag("card").performTouchInput {
            down(androidx.compose.ui.geometry.Offset(180.dp.toPx(), centerY))
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(4.dp.toPx(), 0f), delayMillis = 30) }
            repeat(50) { moveBy(androidx.compose.ui.geometry.Offset(-5.dp.toPx(), 0f), delayMillis = 30) }
        }
        composeRule.waitForIdle()
        leftmost = minOf(leftmost, composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.right)
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals("the row went into the switched-off side", restRight, leftmost, 1f)
        assertEquals(0, commits)
    }

    // SWIPEACTION07_THE_RAN_ACTION_STAYS_UNTIL_THE_ROW_RESTS_V1
    @Test
    fun aGrabOnTheWayBackKeepsTheBackground() {
        var inFlight by mutableStateOf(false)
        var sent by mutableStateOf(0)
        composeRule.setContent {
            androidx.compose.runtime.LaunchedEffect(sent) {
                if (sent > 0) {
                    kotlinx.coroutines.delay(50)
                    inFlight = true
                    kotlinx.coroutines.delay(2_000)
                    inFlight = false
                }
            }
            SwipeActionSurface(
                enabled = true,
                leftAction = vote(1, if (sent > 0) "Remove upvote" else "Upvote", enabled = !inFlight),
                rightAction = vote(-1, "Downvote", enabled = !inFlight),
                onLeft = { sent += 1 },
                onRight = { sent += 1 },
                modifier = Modifier.width(360.dp).height(96.dp),
            ) { contentModifier ->
                Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
            }
        }
        composeRule.waitForIdle()
        val rest = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("card").performTouchInput {
            swipeRight(startX = 20.dp.toPx(), endX = 250.dp.toPx(), durationMillis = 1_500L)
        }
        // Into the way back, after the vote went in flight.
        repeat(8) { composeRule.mainClock.advanceTimeByFrame() }
        assertTrue(composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left - rest > 10f)
        composeRule.onNodeWithTag("card").performTouchInput {
            down(androidx.compose.ui.geometry.Offset(200.dp.toPx(), centerY))
            moveBy(androidx.compose.ui.geometry.Offset(12.dp.toPx(), 0f))
            moveBy(androidx.compose.ui.geometry.Offset(12.dp.toPx(), 0f))
        }
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        val out = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.left - rest
        assertTrue("row is held out ($out px)", out > 10f)
        assertEquals(
            "the background vanished under the finger",
            1,
            composeRule.onAllNodesWithText("Downvote").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag("card").performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }
}
