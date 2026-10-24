package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OverlayVisibilityPolicyTest {
    @Test
    public void foregroundIdleOverlayStaysHidden() {
        assertFalse(OverlayVisibilityPolicy.shouldKeepAssistantVisibleWhileAppForeground(
                false,
                false,
                false
        ));
    }

    @Test
    public void callAndSessionStatesStillBlockGeneralOverlay() {
        assertFalse(OverlayVisibilityPolicy.shouldKeepAssistantVisibleWhileAppForeground(
                true,
                false,
                false
        ));
        assertFalse(OverlayVisibilityPolicy.shouldKeepAssistantVisibleWhileAppForeground(
                false,
                true,
                false
        ));
        assertFalse(OverlayVisibilityPolicy.shouldKeepAssistantVisibleWhileAppForeground(
                false,
                false,
                true
        ));
    }

        @Test
        public void explicitOverlayRequestsOverrideAppVoicePriority() {
                assertTrue(OverlayVisibilityPolicy.shouldSuppressForAppVoicePriority(true, false, false));
                assertFalse(OverlayVisibilityPolicy.shouldSuppressForAppVoicePriority(true, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldSuppressForAppVoicePriority(true, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldSuppressForAppVoicePriority(false, false, false));
        }

        @Test
        public void generalOverlayRequiresEnablementAndAppBackground() {
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, false, false, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, false, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, false, true, true));
                assertTrue(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, false, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, true, true, false));
        }

        @Test
        public void generalOverlayRequiresPermissionAndStaysHiddenOverMainActivity() {
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        true, false, false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        true, false, false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        true, true, false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        true, false, true, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        true, false, false, false, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        false, false, false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        false, false, false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        false, false, false, false, true
                ));
        }

        @Test
        public void generalOverlayRequiresManualPowerButtonOrLiveHomeExit() {
                assertFalse(OverlayVisibilityPolicy.shouldEnableGeneralOverlay(false, false));
                assertTrue(OverlayVisibilityPolicy.shouldEnableGeneralOverlay(true, false));
                assertTrue(OverlayVisibilityPolicy.shouldEnableGeneralOverlay(false, true));
        }

        @Test
        public void backgroundOverlayRequiresManualPowerButtonOrLiveHomeExit() {
                assertTrue(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, false, true, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, false, false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, true, false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, false, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, false, false, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        true, false, true, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(
                        false, false, false, false, false
                ));
        }

        @Test
        public void assistantOverlayStaysHiddenWhileMainActivityIsForeground() {
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, false, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, false, true, true));
        }

        @Test
        public void onlyExplicitAssistantActivationRetriesAfterMainActivityLeavesForeground() {
                assertTrue(OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                        true, true, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                        true, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                        true, true, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                        true, true, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                        false, true, false, false
                ));
        }

        @Test
        public void explicitOverlayRequestCompletesOnlyAfterMainActivityIsBackgrounded() {
                assertFalse(OverlayVisibilityPolicy.shouldCompleteExplicitOverlayRequest(
                        true, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldCompleteExplicitOverlayRequest(
                        false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldCompleteExplicitOverlayRequest(
                        false, false
                ));
        }

        @Test
        public void generalOverlayIsSuppressedForTheEntireIncomingCallLifecycle() {
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, true, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(true, false, true, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, true, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, true, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowGeneralOverlay(false, false, true, true));
        }

        @Test
        public void incomingCallOverlayHasAnIndependentVisibilityGate() {
                assertTrue(OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(true, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(false, true));
        }

        @Test
        public void liveConversationSuppressesAssistantOverlayButKeepsIncomingCallPanel() {
                assertFalse(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        true, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        true, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        false, false
                ));
        }

        @Test
        public void liveConversationOverlayIsAllowedOnlyAfterActivityLeavesForeground() {
                assertFalse(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        true, false, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        true, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        true, true, true
                ));
        }

        @Test
        public void explicitPowerButtonOverlayCanShowOverMainActivity() {
                assertTrue(OverlayVisibilityPolicy.shouldShowPowerButtonOverlay(
                        false, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowPowerButtonOverlay(
                        true, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowPowerButtonOverlay(
                        false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldShowPowerButtonOverlay(
                        false, false, false
                ));
        }

        @Test
        public void explicitPowerButtonOverlaySurvivesMainActivityTransition() {
                assertTrue(OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                        true, true, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                        false, true, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                        true, false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                        true, true, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                        true, true, true, true
                ));
        }

        @Test
        public void finalizesCallFromInMemoryOrPersistedLifecycleState() {
                assertTrue(OverlayVisibilityPolicy.shouldFinalizeIncomingCall(true, false));
                assertTrue(OverlayVisibilityPolicy.shouldFinalizeIncomingCall(false, true));
                assertFalse(OverlayVisibilityPolicy.shouldFinalizeIncomingCall(false, false));
        }

        @Test
        public void blocksGeneralOverlayDuringActiveCallLifecycle() {
                assertFalse(OverlayVisibilityPolicy.shouldAllowGeneralOverlay(true, false));
                assertFalse(OverlayVisibilityPolicy.shouldAllowGeneralOverlay(false, true));
                assertFalse(OverlayVisibilityPolicy.shouldAllowGeneralOverlay(true, true));
                assertTrue(OverlayVisibilityPolicy.shouldAllowGeneralOverlay(false, false));
        }

        @Test
        public void restoresOnlyExplicitOverlaySessionsOutsideCallLifecycle() {
                assertTrue(OverlayVisibilityPolicy.shouldRestoreExplicitOverlaySession(true, false));
                assertFalse(OverlayVisibilityPolicy.shouldRestoreExplicitOverlaySession(false, false));
                assertFalse(OverlayVisibilityPolicy.shouldRestoreExplicitOverlaySession(true, true));
        }

        @Test
        public void callOverlayRequiresSettingAndAnActiveIncomingCall() {
                assertTrue(OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(true, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(true, false));
        }

        @Test
        public void explicitOverlayActivationDismissesOnlyAnEndedCallCallback() {
                assertTrue(OverlayVisibilityPolicy.shouldDismissCallCallbackForExplicitOverlay(
                        false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissCallCallbackForExplicitOverlay(
                        true, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissCallCallbackForExplicitOverlay(
                        false, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissCallCallbackForExplicitOverlay(
                        false, false, true
                ));
        }

        @Test
        public void incomingCallListenerIgnoresStaleWaterDropMicrophoneToggle() {
                assertFalse(OverlayVisibilityPolicy.shouldBlockDisabledWaterDropListener(
                        true, false, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldBlockDisabledWaterDropListener(
                        true, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldBlockDisabledWaterDropListener(
                        true, true, false
                ));
        }

        @Test
        public void allowsGeneralOverlayWhenNoCallIsActive() {
                assertTrue(OverlayVisibilityPolicy.shouldAllowGeneralOverlay(false, false));
        }

        @Test
        public void resumesWakeModeAfterSessionOnlyWhenEnabledAndCallIsInactive() {
                assertTrue(OverlayVisibilityPolicy.shouldResumeWakeAfterSession(true, false, false));
                assertFalse(OverlayVisibilityPolicy.shouldResumeWakeAfterSession(false, false, false));
                assertFalse(OverlayVisibilityPolicy.shouldResumeWakeAfterSession(true, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldResumeWakeAfterSession(true, false, true));
        }

        @Test
        public void idleCloseWaitsUntilCommandAndSpeechAreFinished() {
                assertTrue(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(true, AssistantState.IDLE));
                assertTrue(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(false, AssistantState.PROCESSING));
                assertTrue(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(false, AssistantState.EXECUTING));
                assertTrue(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(false, AssistantState.SPEAKING));
                assertFalse(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(false, AssistantState.IDLE));
                assertFalse(OverlayVisibilityPolicy.shouldDeferIdleSessionClose(false, AssistantState.ERROR));
        }

        @Test
        public void responseWindowStaysVisibleDuringSpeechEvenWithoutAnActiveSession() {
                assertTrue(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        true, false, false, AssistantState.IDLE
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        false, true, false, AssistantState.IDLE
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        false, false, true, AssistantState.SPEAKING
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        false, false, true, AssistantState.PROCESSING
                ));
                assertFalse(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        false, false, false, AssistantState.IDLE
                ));
                assertFalse(OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        false, false, true, AssistantState.IDLE
                ));
        }

        @Test
        public void overlayCloseWaitsForResponseSpeechUnlessForced() {
                assertTrue(OverlayVisibilityPolicy.shouldDeferOverlayCloseForActiveSpeech(
                        true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDeferOverlayCloseForActiveSpeech(
                        true, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDeferOverlayCloseForActiveSpeech(
                        false, false
                ));
        }

        @Test
        public void liveConversationForcesAndPreservesTheOverlayResponseWindow() {
                assertTrue(OverlayVisibilityPolicy.shouldShowResponseWindow(false, true));
                assertTrue(OverlayVisibilityPolicy.shouldShowResponseWindow(true, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowResponseWindow(false, false));
                assertTrue(OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                        false, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                        false, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                        false, true, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldShowResponseWindow(true, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowResponseWindow(true, false, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowResponseWindow(false, false, true));
                assertTrue(OverlayVisibilityPolicy.shouldPreserveResponseWindowForBackgroundLiveConversation(true));
                assertFalse(OverlayVisibilityPolicy.shouldPreserveResponseWindowForBackgroundLiveConversation(false));
        }

        @Test
        public void powerButtonResponseWaitsUntilAvatarEntranceAndTransitionsFinish() {
                assertFalse(OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
                        true, false, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
                        true, true, true, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
                        false, true, false, true, true
                ));
                assertTrue(OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
                        true, true, false, true, false
                ));
                assertTrue(OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
                        false, false, false, false, false
                ));
        }

        @Test
        public void powerButtonPresentationQueuesResponsesUntilAvatarEntranceFinishes() {
                assertTrue(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        true, true, true, false, false, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        true, true, false, true, false, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        true, true, false, false, false, true, true
                ));
                assertFalse(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        true, true, false, true, false, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        true, true, true, true, false, false, true
                ));
                assertFalse(OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
                        false, false, true, true, true, true, true
                ));
        }

        @Test
        public void overlayCloseIsDeferredUntilIncomingCallLifecycleFinishes() {
                assertTrue(OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
                        true, false, false, AssistantState.CALL_ACTIVE
                ));
                assertTrue(OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
                        false, true, false, AssistantState.IDLE
                ));
                assertTrue(OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
                        false, false, true, AssistantState.IDLE
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
                        false, false, false, AssistantState.CALL_ENDED
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
                        false, false, false, AssistantState.IDLE
                ));
        }

        @Test
        public void idleOverlayHidesOnlyWhenAssistantAndCallAreIdle() {
                assertTrue(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.IDLE, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.OVERLAY_SHOWN, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.ERROR, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.STOPPED, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.CALL_ENDED, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        true, false, false, AssistantState.IDLE, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, true, false, AssistantState.IDLE, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, true, AssistantState.IDLE, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.LISTENING, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.PROCESSING, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.SPEAKING, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                        false, false, false, AssistantState.IDLE, true
                ));
        }

        @Test
        public void outsideTouchDismissalIsOptionalAndNeverInterruptsActiveWork() {
                assertTrue(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        true, false, false, false, AssistantState.OVERLAY_SHOWN
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        false, false, false, false, AssistantState.OVERLAY_SHOWN
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        true, true, false, false, AssistantState.IDLE
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        true, false, true, false, AssistantState.IDLE
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        true, false, false, true, AssistantState.IDLE
                ));
                assertFalse(OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                        true, false, false, false, AssistantState.LISTENING
                ));
        }

        @Test
        public void backgroundOverlayShowsOnlyForPowerButtonOrConversationMode() {
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, false, false, false, false));
                assertTrue(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, false, true, false, false));
                assertTrue(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, false, false, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, true, false, true, false));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, false, true, false, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(false, false, false, true, true));
                assertFalse(OverlayVisibilityPolicy.shouldShowOverlayInBackground(true, false, true, true, false));
        }

        @Test
        public void liveAndConversationModesKeepTheOverlayVisible() {
                assertTrue(OverlayVisibilityPolicy.shouldKeepConversationOverlayVisible(true, false));
                assertTrue(OverlayVisibilityPolicy.shouldKeepConversationOverlayVisible(false, true));
                assertFalse(OverlayVisibilityPolicy.shouldKeepConversationOverlayVisible(false, false));
        }

        @Test
        public void onlyOngoingLiveModeOrCameraKeepsSessionOpenAfterTaskCompletion() {
                assertFalse(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        true, false, true, true, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        true, false, true, false, true
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        true, false, false, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        false, false, true, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        false, true, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                        false, false, false, false, false
                ));
        }

        @Test
        public void foregroundConversationMicrophoneSurvivesOverlayHideOnlyWhileConversationIsActive() {
                assertTrue(OverlayVisibilityPolicy.shouldPreserveAppConversationMicrophone(true, true));
                assertFalse(OverlayVisibilityPolicy.shouldPreserveAppConversationMicrophone(true, false));
                assertFalse(OverlayVisibilityPolicy.shouldPreserveAppConversationMicrophone(false, true));
        }

        @Test
        public void musicOverlayRequiresExplicitEnablementAndIsSuppressedDuringCallLifecycle() {
                assertFalse(OverlayVisibilityPolicy.shouldAutoShowMusicOverlay(
                        true, false, false, false, false, false, false, false
                ));
                assertTrue(OverlayVisibilityPolicy.shouldAutoShowMusicOverlay(
                        true, true, false, false, false, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldAutoShowMusicOverlay(
                        true, true, true, false, false, false, false, false
                ));
                assertFalse(OverlayVisibilityPolicy.shouldAutoShowMusicOverlay(
                        true, true, false, true, false, false, false, false
                ));
        }
}
