package io.github.brealorg.subshell.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SEC320_NOTHING_FROM_OUTSIDE_RUNS_UNDER_THE_LOCK_V1 (#320 adb run, L1/L2): links, shares,
 * shortcuts and notification taps that arrive while locked are held, in order, until unlocked.
 */
class Sec320ExternalIntentGateTest {
    private val delivered = mutableListOf<String>()
    private val gate = ExternalIntentGate<String> { item -> delivered += item }

    @Test
    fun whatArrivesWhileLockedWaitsForTheUnlockInOrder() {
        gate.offer("link", mayRun = externalIntentsMayRun(runtimeReady = true, started = true, locked = true))
        gate.offer("search", mayRun = externalIntentsMayRun(runtimeReady = true, started = true, locked = true))
        assertEquals(emptyList<String>(), delivered)
        assertEquals(2, gate.holding)

        gate.release(externalIntentsMayRun(runtimeReady = true, started = true, locked = false))

        assertEquals(listOf("link", "search"), delivered)
        assertEquals(0, gate.holding)
    }

    @Test
    fun nothingRunsBeforeTheRuntimeIsReadyOrWhileStopped() {
        assertFalse(externalIntentsMayRun(runtimeReady = false, started = true, locked = false))
        assertFalse(externalIntentsMayRun(runtimeReady = true, started = false, locked = false))
        assertTrue(externalIntentsMayRun(runtimeReady = true, started = true, locked = false))
    }

    @Test
    fun anUnlockedAppRunsAnArrivalAtOnce() {
        gate.offer("shortcut", mayRun = true)
        assertEquals(listOf("shortcut"), delivered)
    }

    @Test
    fun anArrivalDuringADeliveryWaitsItsTurn() {
        val nested = mutableListOf<String>()
        lateinit var reentrant: ExternalIntentGate<String>
        reentrant = ExternalIntentGate { item ->
            nested += item
            if (item == "first") reentrant.offer("second", mayRun = true)
        }
        reentrant.offer("first", mayRun = true)
        assertEquals(listOf("first", "second"), nested)
    }
}
