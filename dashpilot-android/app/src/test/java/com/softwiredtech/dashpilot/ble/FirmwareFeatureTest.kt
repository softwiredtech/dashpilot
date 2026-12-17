package com.softwiredtech.dashpilot.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class FirmwareFeatureTest {

    private fun support(installed: String?) = FeatureSupport.of(FirmwareFeature.REGEN_LIMIT, installed)

    @Test
    fun unknownVersionIsUnknown() {
        assertEquals(FeatureSupport.Unknown, support(null))
    }

    @Test
    fun olderFirmwareNeedsUpdate() {
        assertEquals(FeatureSupport.NeedsUpdate("0.3.3"), support("0.3.2"))
        assertEquals(FeatureSupport.NeedsUpdate("0.3.3"), support("0.2.9"))
    }

    @Test
    fun minimumAndNewerAreSupported() {
        assertEquals(FeatureSupport.Supported, support("0.3.3"))
        assertEquals(FeatureSupport.Supported, support("0.3.10"))
        assertEquals(FeatureSupport.Supported, support("v0.4.0"))
    }

    @Test
    fun preReleaseOfMinimumIsSupported() {
        assertEquals(FeatureSupport.Supported, support("0.3.3-rc1"))
        assertEquals(FeatureSupport.Supported, support("0.3.3-rc9"))
    }

    @Test
    fun unparseableVersionIsSupported() {
        assertEquals(FeatureSupport.Supported, support("f3ed035-dirty"))
    }
}
