package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UnisForegroundServiceTest {
    @Test
    public void incomingCallWithoutOverlay_usesInAppFallback() {
        assertTrue(UnisForegroundService.shouldLaunchMainActivityFallback(true, false));
        assertFalse(UnisForegroundService.shouldLaunchMainActivityFallback(false, false));
        assertFalse(UnisForegroundService.shouldLaunchMainActivityFallback(true, true));
    }

    @Test
    public void incomingCallFallback_requiresRealPermissionStateAndSourceIntent() {
        assertTrue(UnisForegroundService.shouldLaunchMainActivityFallback(true, false, true));
        assertFalse(UnisForegroundService.shouldLaunchMainActivityFallback(true, true, true));
        assertFalse(UnisForegroundService.shouldLaunchMainActivityFallback(true, false, false));
        assertFalse(UnisForegroundService.shouldLaunchMainActivityFallback(false, false, true));
    }

    @Test
    public void overlayRecovery_requiresPermissionAndAnActiveGeneralSession() {
        assertTrue(UnisForegroundService.shouldRecoverOverlayService(
                true, false, true, false, false, false));
        assertTrue(UnisForegroundService.shouldRecoverOverlayService(
                true, false, false, true, false, false));
        assertTrue(UnisForegroundService.shouldRecoverOverlayService(
                true, false, false, false, true, false));
        assertFalse(UnisForegroundService.shouldRecoverOverlayService(
                false, false, true, true, true, false));
        assertFalse(UnisForegroundService.shouldRecoverOverlayService(
                true, true, true, true, true, false));
        assertFalse(UnisForegroundService.shouldRecoverOverlayService(
                true, false, true, true, true, true));
        assertFalse(UnisForegroundService.shouldRecoverOverlayService(
                true, false, false, false, false, false));
    }
}
