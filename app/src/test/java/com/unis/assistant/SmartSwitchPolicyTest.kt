package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSwitchPolicyTest {
    @Test fun resolvesConnectivityStates() {
        assertEquals(SmartSwitchPolicy.State.LOCAL, SmartSwitchPolicy.resolveState(false, true, false))
        assertEquals(SmartSwitchPolicy.State.CHECKING, SmartSwitchPolicy.resolveState(true, true, false))
        assertEquals(SmartSwitchPolicy.State.ONLINE, SmartSwitchPolicy.resolveState(true, false, true))
        assertEquals(SmartSwitchPolicy.State.SERVER_CONNECTED, SmartSwitchPolicy.resolveState(true, false, false, true))
        assertEquals(SmartSwitchPolicy.State.LOCAL_FALLBACK, SmartSwitchPolicy.resolveState(true, false, false))
    }

    @Test fun speechProviderFollowsSmartSwitch() {
        assertTrue(SmartSwitchPolicy.shouldUseOnDeviceRecognition(true, false))
        assertFalse(SmartSwitchPolicy.shouldUseOnDeviceRecognition(true, true))
        assertFalse(SmartSwitchPolicy.shouldUseOnDeviceRecognition(false, false))
    }

    @Test fun configuredBackendCanBeAttemptedBeforeHealthProbeCompletes() {
        assertTrue(SmartSwitchPolicy.canAttemptBackendRequest(true, false, true))
        assertTrue(SmartSwitchPolicy.canAttemptBackendRequest(true, true, false))
        assertFalse(SmartSwitchPolicy.canAttemptBackendRequest(false, true, true))
        assertFalse(SmartSwitchPolicy.canAttemptBackendRequest(true, false, false))
    }

    @Test fun configuredLocalLanBackendCanBeAttemptedWithoutInternet() {
        assertTrue(SmartSwitchPolicy.canAttemptBackendRequest(true, false, false, true))
        assertFalse(SmartSwitchPolicy.canAttemptBackendRequest(false, false, false, true))
    }

    @Test fun readinessUsesTheSelectedProviderWhenReported() {
        assertTrue(SmartSwitchPolicy.isSelectedProviderReady(true, false))
        assertFalse(SmartSwitchPolicy.isSelectedProviderReady(false, true))
        assertTrue(SmartSwitchPolicy.isSelectedProviderReady(null, true))
        assertFalse(SmartSwitchPolicy.isSelectedProviderReady(null, false))
    }

    @Test fun detectsOnlyOnlineToOfflineTransitionsAsSignalLoss() {
        assertTrue(SmartSwitchPolicy.hasLostOnlineSignal(true, false))
        assertFalse(SmartSwitchPolicy.hasLostOnlineSignal(false, false))
        assertFalse(SmartSwitchPolicy.hasLostOnlineSignal(true, true))
    }
}