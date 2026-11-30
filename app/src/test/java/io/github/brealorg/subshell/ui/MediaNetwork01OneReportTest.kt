package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.media.VideoNetworkSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * MEDIANETWORK01_ONE_NETWORK_REPORT_FOR_VIDEO_AND_PICTURES_V1 (review 2026-11-21): one network
 * report, read two ways. Video autoplay keeps its old start (unmetered until a report) and
 * needs a validated unmetered network; comment pictures wait until the monitor has reported
 * and count unvalidated mobile data as metered.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaNetwork01OneReportTest {
    private fun state() = SubshellState(initialInteractionSideConfigured = true)

    @Test
    fun beforeAnyReportVideoIsUnmeteredAndPicturesWait() {
        val state = state()
        assertTrue(state.videoNetworkUnmetered)
        assertNull(state.mediaNetworkMetered)
    }

    @Test
    fun theCoordinatorsStartingSnapshotHoldsVideoButNotYetPictures() {
        val state = state()
        state.updateMediaNetwork(VideoNetworkSnapshot(), known = false)
        assertFalse(state.videoNetworkUnmetered)
        assertNull(state.mediaNetworkMetered)
    }

    @Test
    fun unvalidatedMobileDataHoldsBoth() {
        val state = state()
        state.updateMediaNetwork(VideoNetworkSnapshot(hasInternetCapability = true, validated = false, metered = true), known = true)
        assertFalse(state.videoNetworkUnmetered)
        assertEquals(true, state.mediaNetworkMetered)
    }

    @Test
    fun wifiAllowsBoth() {
        val state = state()
        state.updateMediaNetwork(VideoNetworkSnapshot(hasInternetCapability = true, validated = true, metered = false), known = true)
        assertTrue(state.videoNetworkUnmetered)
        assertEquals(false, state.mediaNetworkMetered)
    }

    @Test
    fun offlinePicturesComeFromTheCacheAndVideoWaits() {
        val state = state()
        state.updateMediaNetwork(VideoNetworkSnapshot(), known = true)
        assertFalse(state.videoNetworkUnmetered)
        assertEquals(false, state.mediaNetworkMetered)
    }
}
