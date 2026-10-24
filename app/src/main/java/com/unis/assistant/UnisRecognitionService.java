package com.unis.assistant;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.ArrayList;

/**
 * SpeechRecognizer-backed RecognitionService implementation. This forwards
 * speech recognition events from SpeechRecognizer to the RecognitionService
 * Callback so the VoiceInteractionService/session can receive transcripts.
 * 
 * FIX #3: Now delegates to MicrophoneManager instead of creating independent recognizer
 */
public class UnisRecognitionService extends RecognitionService {
    private static final String TAG = "UNIS-RecService";

    // Delegates to MicrophoneManager instead of creating independent SpeechRecognizer
    private long microphoneManagerGeneration = -1L;  // Generation from MicrophoneManager
    private Callback curCallback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "UNIS/MIC: RecognitionService created");
    }

    @Override
    protected void onStartListening(final Intent recognizerIntent, final Callback listener) {
        Log.i(TAG, "UNIS/MIC: onStartListening - delegating to MicrophoneManager");
        mainHandler.post(() -> {
            try {
                curCallback = listener;
                
                // Stop any previous session
                if (microphoneManagerGeneration >= 0) {
                    try { 
                        Log.i(TAG, "UNIS/MIC: Stopping previous session (gen=" + microphoneManagerGeneration + ")");
                        MicrophoneManager.INSTANCE.stopListening("RecognitionService"); 
                    } catch (Exception ignored) {}
                    microphoneManagerGeneration = -1L;
                }
                
                // Create listener that forwards to RecognitionService callback
                RecognitionListener forwardingListener = new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        try { if (curCallback != null) curCallback.readyForSpeech(params); }
                        catch (Exception e) { Log.w(TAG, "UNIS/MIC: readyForSpeech failed", e); }
                    }
                    @Override public void onBeginningOfSpeech() {
                        try { if (curCallback != null) curCallback.beginningOfSpeech(); }
                        catch (Exception e) { Log.w(TAG, "UNIS/MIC: beginningOfSpeech failed", e); }
                    }
                    @Override public void onRmsChanged(float rmsdB) {
                        try { if (curCallback != null) curCallback.rmsChanged(rmsdB); }
                        catch (Exception e) { Log.w(TAG, "UNIS/MIC: rmsChanged failed", e); }
                    }
                    @Override public void onBufferReceived(byte[] buffer) { }
                    @Override public void onEndOfSpeech() {
                        try { if (curCallback != null) curCallback.endOfSpeech(); }
                        catch (Exception e) { Log.w(TAG, "UNIS/MIC: endOfSpeech failed", e); }
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        try {
                            if (curCallback != null && partialResults != null) {
                                curCallback.partialResults(partialResults);
                            }
                        } catch (Exception e) { Log.w(TAG, "UNIS/MIC: partialResults failed", e); }
                    }
                    @Override public void onEvent(int eventType, Bundle params) { }
                    @Override public void onResults(Bundle results) {
                        try {
                            if (curCallback != null) {
                                // ensure results are in the expected key
                                if (results == null) {
                                    results = new Bundle();
                                }
                                if (!results.containsKey(SpeechRecognizer.RESULTS_RECOGNITION)) {
                                    ArrayList<String> empty = new ArrayList<>();
                                    results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, empty);
                                }
                                curCallback.results(results);
                            }
                        } catch (Exception e) { Log.w(TAG, "UNIS/MIC: onResults failed", e); }
                        finally {
                            stopManagedSession("RecognitionService-result");
                        }
                    }
                    @Override public void onError(int error) {
                        try {
                            Log.i(TAG, "UNIS/MIC: Recognizer error " + error);
                            if (curCallback != null) curCallback.error(error);
                        } catch (Exception e) { Log.w(TAG, "UNIS/MIC: onError failed", e); }
                        finally {
                            stopManagedSession("RecognitionService-error");
                        }
                    }
                };
                
                // Delegate to MicrophoneManager
                Log.i(TAG, "UNIS/MIC: Requesting command listening from MicrophoneManager");
                microphoneManagerGeneration = MicrophoneManager.INSTANCE.startCommandListeningWithIntent(
                    forwardingListener,
                    recognizerIntent
                );
                
                if (microphoneManagerGeneration < 0) {
                    Log.w(TAG, "UNIS/MIC: MicrophoneManager rejected listening (already in use)");
                    try { if (listener != null) listener.error(SpeechRecognizer.ERROR_CLIENT); } catch (Exception ignored) {}
                }
                
            } catch (Exception e) {
                Log.w(TAG, "UNIS/MIC: Failed to start listening via MicrophoneManager", e);
                try { if (listener != null) listener.error(SpeechRecognizer.ERROR_CLIENT); } catch (Exception ignored) {}
            }
        });
    }

    private void stopManagedSession(String reason) {
        if (microphoneManagerGeneration < 0) {
            return;
        }
        Log.i(TAG, "UNIS/MIC: releasing system recognition session (" + reason + ")");
        MicrophoneManager.INSTANCE.stopListening(reason);
        microphoneManagerGeneration = -1L;
    }

    @Override
    protected void onStopListening(final Callback listener) {
        Log.i(TAG, "UNIS/MIC: onStopListening");
        mainHandler.post(() -> {
            try {
                if (microphoneManagerGeneration >= 0) {
                    Log.i(TAG, "UNIS/MIC: Stopping MicrophoneManager listening (gen=" + microphoneManagerGeneration + ")");
                    MicrophoneManager.INSTANCE.stopListening("RecognitionService-Stop");
                    microphoneManagerGeneration = -1L;
                }
            } catch (Exception e) { Log.w(TAG, "UNIS/MIC: onStopListening failed", e); }
        });
    }

    @Override
    protected void onCancel(final Callback listener) {
        Log.i(TAG, "UNIS/MIC: onCancel");
        mainHandler.post(() -> {
            try {
                if (microphoneManagerGeneration >= 0) {
                    Log.i(TAG, "UNIS/MIC: Canceling MicrophoneManager listening (gen=" + microphoneManagerGeneration + ")");
                    MicrophoneManager.INSTANCE.stopListening("RecognitionService-Cancel");
                    microphoneManagerGeneration = -1L;
                }
                if (listener != null) listener.error(SpeechRecognizer.ERROR_CLIENT);
            } catch (Exception e) { Log.w(TAG, "UNIS/MIC: onCancel failed", e); }
        });
    }
}
