package com.unis.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;
import android.util.Log;

import androidx.core.content.ContextCompat;

/** Creates the lightweight UNIS assistant session used by the system assistant role. */
public final class UnisVoiceInteractionSessionService extends VoiceInteractionSessionService {
    private static final String TAG = "UNIS-VoiceSession";

    @Override public VoiceInteractionSession onNewSession(Bundle args) {
        return new UnisVoiceInteractionSession(this);
    }

    private static final class UnisVoiceInteractionSession extends VoiceInteractionSession {
        UnisVoiceInteractionSession(Context context) { super(context); }

        @Override public void onShow(Bundle args, int showFlags) {
            super.onShow(args, showFlags);
            try {
                Context context = getContext();
                if (context == null) {
                    finish();
                    return;
                }

                boolean microphoneAllowed = hasMicrophonePermission(context);
                boolean overlayAllowed = canDrawOverlays(context);

                if (!microphoneAllowed) {
                    Log.w(TAG, "Voice interaction session blocked: microphone permission is not enabled");
                    android.widget.Toast.makeText(context, "Microphone permission is not enabled. Please enable it to use voice assistance.", android.widget.Toast.LENGTH_LONG).show();
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !overlayAllowed) {
                    Log.w(TAG, "Voice interaction session blocked: overlay permission is not enabled");
                    android.widget.Toast.makeText(context, "Overlay permission is not enabled. Please enable it to show the assistant.", android.widget.Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }

                Intent overlay = new Intent(context, OverlayService.class)
                        .putExtra("show_overlay", true)
                        .putExtra("start_command", microphoneAllowed)
                        .putExtra("power_button_intro", true)
                        .putExtra("voice_permission_degraded", !microphoneAllowed)
                        .putExtra("voice_assist_session_show", true);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(overlay);
                } else {
                    context.startService(overlay);
                }

                Log.i(TAG, "VoiceInteractionSession: OverlayService started (microphoneAllowed=" + microphoneAllowed + ")");
                finish();
            } catch (SecurityException e) {
                Log.w(TAG, "Voice session start blocked by current platform policy", e);
                try { finish(); } catch (Exception ignored) {}
            } catch (Exception e) {
                Log.e(TAG, "Unable to open UNIS overlay", e);
                try { finish(); } catch (Exception ignored) {}
            }
        }

        @Override public void onHide() {
            super.onHide();
            Log.i(TAG, "VoiceInteractionSession hidden; no independent microphone session");
        }

        private boolean hasMicrophonePermission(Context context) {
            return ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }

        private boolean canDrawOverlays(Context context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return true;
            }
            return Settings.canDrawOverlays(context);
        }

        private void openPermissionSettings(Context context) {
            try {
                Intent settingsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.getPackageName(), null));
                settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(settingsIntent);
            } catch (Exception e) {
                Log.w(TAG, "Unable to open app settings for assistant permission recovery", e);
            }
        }

        private void openOverlaySettings(Context context) {
            try {
                Intent settingsIntent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.fromParts("package", context.getPackageName(), null));
                settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(settingsIntent);
            } catch (Exception e) {
                Log.w(TAG, "Unable to open overlay settings for assistant recovery", e);
                openPermissionSettings(context);
            }
        }
    }
}
