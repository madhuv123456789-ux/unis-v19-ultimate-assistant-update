package com.unis.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public final class PermissionManager {
    public static final int REQ_MICROPHONE = 1001;
    public static final int REQ_ALL_CRITICAL = 1009;
    public static final int REQ_FOREGROUND_SERVICE = 1010;
    private final Context context;
    private PermissionListener listener;

    public interface PermissionListener {
        void onPermissionGranted(int requestCode);
        void onPermissionDenied(int requestCode, String[] deniedPermissions);
        void onPermissionRationale(int requestCode, String[] permissions);
    }

    public PermissionManager(Context context) { this.context = context.getApplicationContext(); }
    public void setPermissionListener(PermissionListener listener) { this.listener = listener; }
    public boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }
    public boolean hasCriticalPermissions() { return hasPermission(Manifest.permission.RECORD_AUDIO); }
    public boolean hasForegroundServicePermissions() {
        if (!hasPermission(Manifest.permission.FOREGROUND_SERVICE)) return false;
        return Build.VERSION.SDK_INT < 34 || hasPermission(Manifest.permission.FOREGROUND_SERVICE_MICROPHONE);
    }
    public boolean canStartVoiceInteraction() {
        return hasCriticalPermissions() && hasForegroundServicePermissions() && hasNotificationPermission();
    }
    public boolean hasNotificationPermission() {
        return android.os.Build.VERSION.SDK_INT < 33 || hasPermission(Manifest.permission.POST_NOTIFICATIONS);
    }
    public void requestCriticalPermissions(Activity activity) {
        java.util.ArrayList<String> needed = new java.util.ArrayList<>();
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) needed.add(Manifest.permission.RECORD_AUDIO);
        if (android.os.Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if (needed.isEmpty()) { if (listener != null) listener.onPermissionGranted(REQ_ALL_CRITICAL); return; }
        ActivityCompat.requestPermissions(activity, needed.toArray(new String[0]), REQ_ALL_CRITICAL);
    }
    public void handlePermissionResult(int requestCode, String[] permissions, int[] grantResults) {
        boolean granted = true;
        java.util.ArrayList<String> denied = new java.util.ArrayList<>();
        for (int i = 0; i < permissions.length; i++) if (i >= grantResults.length || grantResults[i] != PackageManager.PERMISSION_GRANTED) { granted = false; denied.add(permissions[i]); }
        if (listener == null) return;
        if (granted) listener.onPermissionGranted(requestCode); else listener.onPermissionDenied(requestCode, denied.toArray(new String[0]));
    }
}
