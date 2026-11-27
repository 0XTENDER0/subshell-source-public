package io.github.brealorg.subshell.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VIDEOAUDIT01_A_HOLD_SWALLOWS_ONLY_ITS_OWN_TAP_V1 (code review of video, 2026-11-24), on the gate
 * the full-screen tap detector uses (Robolectric cannot play the video, so the controls stay
 * forced on and a compose test cannot see a tap toggle them).
 */
class VideoAudit01HoldTapTest {
    @Test
    fun theReleaseOfAHoldIsNotATap() {
        val gate = HoldForSpeedTapGate()
        gate.onPress()
        gate.onHeld()
        assertFalse(gate.takeTap())
    }

    @Test
    fun aHoldThatEndedInADoubleTapLeavesTheNextTapToTheReader() {
        val gate = HoldForSpeedTapGate()
        gate.onPress()
        gate.onHeld()
        gate.onPress() // second press of the double tap; no single tap follows

        gate.onPress()
        assertTrue(gate.takeTap())
    }

    @Test
    fun aHoldWhoseDragWasTakenLeavesTheNextTapToTheReader() {
        val gate = HoldForSpeedTapGate()
        gate.onPress()
        gate.onHeld() // the swipe layer took the drag: no tap

        gate.onPress()
        assertTrue(gate.takeTap())
    }
}
