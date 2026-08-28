package com.antigravity.jarvis.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStatusProviderTest {
    @Test
    fun acceptsValidatedNormalNetwork() {
        assertTrue(NetworkAvailabilityPolicy.isUsable(true, true, false))
    }

    @Test
    fun acceptsVpnBeforeAndroidValidationProbeFinishes() {
        assertTrue(NetworkAvailabilityPolicy.isUsable(true, false, true))
    }

    @Test
    fun rejectsNetworkWithoutInternetCapability() {
        assertFalse(NetworkAvailabilityPolicy.isUsable(false, true, false))
        assertFalse(NetworkAvailabilityPolicy.isUsable(false, false, true))
    }

    @Test
    fun rejectsUnvalidatedNonVpnNetwork() {
        assertFalse(NetworkAvailabilityPolicy.isUsable(true, false, false))
    }
}
