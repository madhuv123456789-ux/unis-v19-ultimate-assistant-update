package com.unis.assistant;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

/**
 * Compatibility service retained for old service intents.
 * Wake recognition is owned by OverlayService and MicrophoneManager.
 */
public class BackgroundListenService extends Service {
    private static final String TAG = "UNIS-BgListenSvc";
    public static final String ACTION_HOTWORD_DETECTED = "com.unis.ACTION_HOTWORD_DETECTED";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i(TAG, "UNIS/MIC: legacy background service ignored; no audio capture");
        stopSelfResult(startId);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "UNIS/MIC: legacy background service destroyed; no audio resources");
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}