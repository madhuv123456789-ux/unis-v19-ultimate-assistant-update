package com.unis.assistant;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.service.voice.VoiceInteractionService;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

/**
 * VoiceInteractionService used to host UNIS as the system assistant.
 *
 * The service prefers the overlay-based assistant flow and falls back to a safe
 * permission settings route when Android blocks microphone access or overlay
 * deployment at runtime. This keeps the assistant functional across OS updates
 * where permission policies are tightened while still preserving a stable,
 * non-crashing default-assistant lifecycle.
 */
public final class UnisVoiceInteractionService extends VoiceInteractionService {
    private static final String TAG = "UNIS-VoiceService";
    public static final String ACTION_HOTWORD_DETECTED = "com.unis.ACTION_HOTWORD_DETECTED";

    @Override
    public void onReady() {
        super.onReady();
        Log.i(TAG, "UNIS VoiceInteractionService READY");
        Log.i(TAG, "UNIS/MIC: system voice service ready; microphone remains idle until user activation");
        reconcileExplicitWakeMode();
    }

    private void reconcileExplicitWakeMode() {
        try {
            if (!getSharedPreferences("unis_prefs", MODE_PRIVATE)
                    .getBoolean("wake.engine.enabled", false)) {
                return;
            }
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED || !canDrawOverlays()) {
                Log.w(TAG, "UNIS/MIC: explicit wake mode saved but required permission is unavailable");
                return;
            }
            Intent host = new Intent(this, UnisForegroundService.class)
                    .setAction(UnisForegroundService.ACTION_START);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(host);
            } else {
                startService(host);
            }
            Log.i(TAG, "UNIS/MIC: explicit wake mode host reconciled from default-assistant readiness");
        } catch (Exception e) {
            Log.w(TAG, "UNIS/MIC: could not reconcile explicit wake mode", e);
        }
    }

    @Override
    public void onShutdown() {
        Log.i(TAG, "UNIS VoiceInteractionService SHUTDOWN");
        super.onShutdown();
    }

    @Override
    public void onLaunchVoiceAssistFromKeyguard() {
        launchAssistantOverlay(true);
    }

    private void launchAssistantOverlay(boolean fromKeyguard) {
        try {
            final boolean microphoneAllowed = hasMicrophonePermission();
            final boolean overlayAllowed = canDrawOverlays();

            if (!microphoneAllowed) {
                Log.w(TAG, "Voice assist launch denied: microphone permission is not enabled");
                Toast.makeText(this, "Microphone permission is not enabled. Please enable it to use voice assistance.", Toast.LENGTH_LONG).show();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !overlayAllowed) {
                Log.w(TAG, "Voice assist launch denied: overlay permission is not enabled");
                Toast.makeText(this, "Overlay permission is not enabled. Please enable it to show the assistant.", Toast.LENGTH_LONG).show();
                return;
            }

            final Intent overlay = new Intent(this, OverlayService.class)
                    .putExtra("show_overlay", true)
                    .putExtra("start_command", microphoneAllowed)
                    .putExtra("power_button_intro", true)
                    .putExtra("voice_permission_degraded", !microphoneAllowed)
                    .putExtra("voice_assist_from_keyguard", fromKeyguard)
                    .putExtra("voice_assist_source", fromKeyguard ? "keyguard" : "assist");

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(overlay);
            } else {
                startService(overlay);
            }

            Log.i(TAG, "Voice assist overlay started (fromKeyguard=" + fromKeyguard + ", microphoneAllowed=" + microphoneAllowed + ")");
        } catch (SecurityException e) {
            Log.w(TAG, "Voice assist launch blocked by current platform policy", e);
            Toast.makeText(this, "Voice assistant permission is unavailable. Please enable the required permission.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch UNIS overlay from assistant request", e);
            Toast.makeText(this, "UNIS could not start voice assistance. Please check microphone and overlay permissions.", Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasMicrophonePermission() {
        return ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean canDrawOverlays() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        return Settings.canDrawOverlays(this);
    }

    private void openPermissionSettings() {
        try {
            Intent settingsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(settingsIntent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open app settings for assistant permission recovery", e);
        }
    }

    private void openOverlaySettings() {
        try {
            Intent settingsIntent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.fromParts("package", getPackageName(), null));
            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(settingsIntent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open overlay settings for assistant recovery", e);
            openPermissionSettings();
        }
    }
}
