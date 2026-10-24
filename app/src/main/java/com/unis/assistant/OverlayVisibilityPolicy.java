package com.unis.assistant;

public final class OverlayVisibilityPolicy {
    private OverlayVisibilityPolicy() {
    }

    public static boolean shouldAllowGeneralOverlay(
            boolean incomingCallActive,
            boolean incomingCallLifecycleActive
    ) {
        return !incomingCallActive
                && !incomingCallLifecycleActive;
    }

    public static boolean shouldRestoreExplicitOverlaySession(
            boolean explicitSessionActive,
            boolean incomingCallLifecycleActive
    ) {
        return explicitSessionActive && !incomingCallLifecycleActive;
    }

    public static boolean shouldShowIncomingCallOverlay(
            boolean incomingCallOverlayEnabled,
            boolean incomingCallActive
    ) {
        return incomingCallOverlayEnabled
                && incomingCallActive;
    }

    public static boolean shouldShowAssistantOverlayDuringLiveConversation(
            boolean appLiveConversationModeActive,
            boolean incomingCallPanelActive
    ) {
        return !appLiveConversationModeActive || incomingCallPanelActive;
    }

    public static boolean shouldShowAssistantOverlayDuringLiveConversation(
            boolean appLiveConversationModeActive,
            boolean incomingCallPanelActive,
            boolean mainActivityForeground
    ) {
        return !appLiveConversationModeActive
                || incomingCallPanelActive
                || !mainActivityForeground;
    }

    public static boolean shouldDismissCallCallbackForExplicitOverlay(
            boolean incomingCallActive,
            boolean callbackActive,
            boolean explicitOverlayRequest
    ) {
        return !incomingCallActive && callbackActive && explicitOverlayRequest;
    }

        public static boolean shouldAllowCommandListener(
                        boolean incomingCallActive,
                        boolean incomingCallLifecycleActive
        ) {
                return incomingCallActive || !incomingCallLifecycleActive;
        }

        public static boolean shouldBlockDisabledWaterDropListener(
                boolean waterDropMode,
                boolean waterDropListeningEnabled,
                boolean incomingCallActive
        ) {
            return !incomingCallActive && waterDropMode && !waterDropListeningEnabled;
        }

    public static boolean shouldKeepAssistantVisibleWhileAppForeground(
            boolean incomingCallActive,
            boolean explicitSessionOverlay,
            boolean explicitOverlayRequest
    ) {
        return false;
    }

        public static boolean shouldSuppressForAppVoicePriority(
                        boolean appVoicePriority,
                        boolean explicitSessionOverlay,
                        boolean explicitOverlayRequest
        ) {
                return appVoicePriority && !explicitSessionOverlay && !explicitOverlayRequest;
        }

        public static boolean shouldShowGeneralOverlay(
                        boolean mainActivityForeground,
                        boolean incomingCallActive,
                        boolean incomingCallLifecycleActive,
                        boolean overlayEnabled
        ) {
                return !mainActivityForeground
                                && !incomingCallActive
                                && !incomingCallLifecycleActive
                                && overlayEnabled;
        }

        public static boolean shouldShowGeneralOverlay(
                boolean mainActivityForeground,
                boolean incomingCallActive,
                boolean incomingCallLifecycleActive,
                boolean overlayEnabled,
                boolean overlayPermission
        ) {
                return overlayPermission && shouldShowGeneralOverlay(
                                mainActivityForeground,
                                incomingCallActive,
                                incomingCallLifecycleActive,
                                overlayEnabled
                );
        }

        public static boolean shouldEnableGeneralOverlay(
                            boolean manualPowerButtonActivation,
                            boolean liveConversationSentHome
        ) {
                    return manualPowerButtonActivation || liveConversationSentHome;
        }

        public static boolean shouldCompleteExplicitOverlayRequest(
                        boolean mainActivityForeground,
                        boolean explicitOverlayRequest
        ) {
                return explicitOverlayRequest && !mainActivityForeground;
        }

        public static boolean shouldShowPowerButtonOverlay(
                        boolean incomingCallActive,
                        boolean incomingCallLifecycleActive,
                        boolean overlayEnabled
        ) {
                return !incomingCallActive
                                && !incomingCallLifecycleActive
                                && overlayEnabled;
        }

        public static boolean shouldPreservePowerButtonOverlayDuringActivityTransition(
                        boolean mainActivityForeground,
                        boolean explicitOverlayRequest,
                        boolean powerButtonIntroPending,
                        boolean overlayDismissed
        ) {
                return mainActivityForeground
                                && explicitOverlayRequest
                                && powerButtonIntroPending
                                && !overlayDismissed;
        }

        public static boolean shouldRetryExplicitOverlayAfterForeground(
                        boolean mainActivityForeground,
                        boolean explicitOverlayRequest,
                        boolean incomingCallActive,
                        boolean incomingCallLifecycleActive
        ) {
                return mainActivityForeground
                                && explicitOverlayRequest
                                && !incomingCallActive
                                && !incomingCallLifecycleActive;
        }

        public static boolean shouldResumeWakeAfterSession(
                        boolean wakeEngineEnabled,
                        boolean incomingCallActive,
                        boolean incomingCallLifecycleActive
        ) {
                return wakeEngineEnabled
                                && !incomingCallActive
                                && !incomingCallLifecycleActive;
        }

        public static boolean shouldDeferIdleSessionClose(
                        boolean commandListening,
                        AssistantState state
        ) {
                return commandListening
                                || state == AssistantState.WAKE_DETECTED
                                || state == AssistantState.LISTENING
                                || state == AssistantState.PROCESSING
                                || state == AssistantState.EXECUTING
                                || state == AssistantState.SPEAKING;
        }

    public static boolean shouldDeferOverlayCloseForActiveSpeech(
            boolean responseSpeechActive,
            boolean force
    ) {
        return responseSpeechActive && !force;
    }

    public static boolean shouldKeepResponseWindowVisible(
            boolean responseSpeechActive,
            boolean responseWorkPending,
            boolean sessionActive,
            AssistantState state
    ) {
        return responseSpeechActive
                || responseWorkPending
                || (sessionActive && (
                        state == AssistantState.PROCESSING
                                || state == AssistantState.EXECUTING
                                || state == AssistantState.SPEAKING
                ));
    }

    public static boolean shouldShowResponseWindow(
            boolean responseWindowEnabled,
            boolean liveConversationActive
    ) {
        return responseWindowEnabled || liveConversationActive;
    }

    public static boolean shouldEnableResponseWindowForSession(
            boolean responseWindowEnabled,
            boolean liveSceneScanVisible,
            boolean powerButtonInteractionActive
    ) {
        return responseWindowEnabled
                || liveSceneScanVisible
                || powerButtonInteractionActive;
    }

    public static boolean shouldShowResponseWindow(
            boolean responseWindowEnabled,
            boolean liveConversationActive,
            boolean avatarReady
    ) {
        return avatarReady && shouldShowResponseWindow(
                responseWindowEnabled,
                liveConversationActive
        );
    }

    public static boolean isPowerButtonAvatarReadyForResponse(
            boolean introPending,
            boolean introVisible,
            boolean avatarEntranceAnimating,
            boolean gatewayReady,
            boolean presentationTransitionAnimating
    ) {
        if (avatarEntranceAnimating || presentationTransitionAnimating) {
            return false;
        }
        return !(introPending || introVisible) || gatewayReady;
    }

    public static boolean isPowerButtonPresentationInProgress(
            boolean dropMode,
            boolean promptMode,
            boolean introPending,
            boolean introVisible,
            boolean avatarEntranceAnimating,
            boolean presentationTransitionAnimating,
            boolean gatewayReady
    ) {
        return (dropMode || promptMode)
                    && ((introPending && !gatewayReady)
                        || avatarEntranceAnimating
                        || presentationTransitionAnimating
                        || (introVisible && !gatewayReady));
    }

    public static boolean shouldPreserveResponseWindowForBackgroundLiveConversation(
            boolean liveConversationActive
    ) {
        return liveConversationActive;
    }

    public static boolean shouldDeferOverlayCloseForCall(
            boolean incomingCallActive,
            boolean incomingCallLifecycleActive,
            boolean persistedCallLifecycleActive,
            AssistantState state
    ) {
        return incomingCallActive
                || incomingCallLifecycleActive
                || persistedCallLifecycleActive
                || state == AssistantState.INCOMING_CALL
                || state == AssistantState.ANNOUNCING_CALLER
                || state == AssistantState.CALL_LISTENING
                || state == AssistantState.CALL_PROCESSING
                || state == AssistantState.CALL_ACTIVE;
    }

    public static boolean shouldHideIdleOverlayAfterTimeout(
            boolean sessionActive,
            boolean callActive,
            boolean callLifecycleActive,
            AssistantState state,
            boolean mainActivityForeground
    ) {
        return !sessionActive
                && !callActive
                && !callLifecycleActive
                && isOverlayInactiveState(state)
                && !mainActivityForeground;
    }

    public static boolean shouldDismissOverlayOnOutsideTouch(
            boolean enabled,
            boolean sessionActive,
            boolean callActive,
            boolean callLifecycleActive,
            AssistantState state
    ) {
        return enabled
                && !sessionActive
                && !callActive
                && !callLifecycleActive
                && isOverlayInactiveState(state);
    }

    private static boolean isOverlayInactiveState(AssistantState state) {
        return state == AssistantState.IDLE
                || state == AssistantState.OVERLAY_SHOWN
                || state == AssistantState.ERROR
                || state == AssistantState.STOPPED
                || state == AssistantState.CALL_ENDED;
    }

    public static boolean shouldShowOverlayInBackground(
            boolean callLifecycleActive,
            boolean mainActivityForeground,
            boolean powerButtonSessionActive,
            boolean liveConversationSentHome,
            boolean explicitlyDismissed
    ) {
        return !callLifecycleActive
                && !mainActivityForeground
                && !explicitlyDismissed
                && (powerButtonSessionActive || liveConversationSentHome);
    }

    public static boolean shouldKeepConversationOverlayVisible(
            boolean liveModeActive,
            boolean conversationModeActive
    ) {
        return liveModeActive || conversationModeActive;
    }

    public static boolean shouldKeepConversationSessionOpenAfterTaskCompletion(
            boolean liveCameraActive,
            boolean liveCameraStartupPending,
            boolean appLiveConversationModeActive,
            boolean oneShotPowerButtonTask,
            boolean forceClose
    ) {
        return !forceClose
                && !oneShotPowerButtonTask
                && (liveCameraActive
                    || liveCameraStartupPending
                    || appLiveConversationModeActive);
    }

    public static boolean shouldPreserveAppConversationMicrophone(
            boolean appConversationModeActive,
            boolean mainActivityForeground
    ) {
        return appConversationModeActive && mainActivityForeground;
    }

                                        public static boolean shouldAutoShowMusicOverlay(
                                                        boolean musicPlaying,
                                                        boolean explicitOverlayRequest,
                                                        boolean explicitlyDismissed,
                                                                        boolean incomingCallLifecycleActive,
                                                        boolean sessionActive,
                                                        boolean introPending,
                                                        boolean introVisible,
                                                        boolean mainActivityForeground
                                        ) {
                                                return musicPlaying
                                                                && explicitOverlayRequest
                                                                && !explicitlyDismissed
                                                                && !incomingCallLifecycleActive
                                                                && !sessionActive
                                                                && !introPending
                                                                && !introVisible
                                                                && !mainActivityForeground;
                                        }

    public static boolean shouldFinalizeIncomingCall(boolean lifecycleActive, boolean persistedLifecycleActive) {
        return lifecycleActive || persistedLifecycleActive;
    }

}
