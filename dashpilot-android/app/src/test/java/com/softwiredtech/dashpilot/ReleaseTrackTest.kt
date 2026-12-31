package com.softwiredtech.dashpilot

import com.softwiredtech.dashpilot.api.ReleaseTrack
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTrackTest {
    @Test
    fun prodOffersOnlyNewerVersions() {
        assertTrue(ReleaseTrack.PROD.offers("0.4.3", "0.4.2", false))
        assertFalse(ReleaseTrack.PROD.offers("0.4.2", "0.4.2", false))
        assertFalse(ReleaseTrack.PROD.offers("0.4.2", "0.4.3", false))
    }

    @Test
    fun prodOffersWhenDeviceIsOnAnotherTrackOrVariant() {
        assertTrue(ReleaseTrack.PROD.offers("0.4.2", "0.4.3-dev.a9baeea", false))
        assertTrue(ReleaseTrack.PROD.offers("0.4.2", "0.4.3+listen-only", false))
        assertTrue(ReleaseTrack.PROD.offers("0.4.2+listen-only", "0.4.2", true))
        assertTrue(ReleaseTrack.PROD.offers("0.4.2+listen-only", "0.4.3-dev.a9baeea+listen-only", true))
    }

    @Test
    fun prodListenOnlyFollowsVersions() {
        assertTrue(ReleaseTrack.PROD.offers("0.4.3+listen-only", "0.4.2+listen-only", true))
        assertFalse(ReleaseTrack.PROD.offers("0.4.2+listen-only", "0.4.2+listen-only", true))
        assertFalse(ReleaseTrack.PROD.offers("0.4.2+listen-only", "0.4.3+listen-only", true))
    }

    @Test
    fun devOffersWheneverTheBuildDiffers() {
        assertTrue(ReleaseTrack.DEV.offers("0.4.3-dev.5187142", "0.4.3-dev.a9baeea", false))
        assertTrue(ReleaseTrack.DEV.offers("0.4.3-dev.5187142", "0.4.4", false))
        assertTrue(ReleaseTrack.DEV.offers("0.4.3-dev.5187142+listen-only", "0.4.3-dev.5187142", true))
        assertFalse(ReleaseTrack.DEV.offers("0.4.3-dev.5187142", "0.4.3-dev.5187142", false))
    }
}
