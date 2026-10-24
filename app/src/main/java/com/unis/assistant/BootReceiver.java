package com.unis.assistant;

import android.app.*;
import android.content.*;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "UNIS-BootReceiver";

    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        try {
            MainActivity.reschedulePersistedReminders(context);
        } catch (Exception e) {
            android.util.Log.w(TAG, "Unable to reschedule reminders after boot/update", e);
        }
        try{
            // Android 14+ restricts microphone foreground-service startup from
            // boot. Restore the user's intent and let the next user/assistant
            // invocation start the microphone through the permitted path.
            SharedPreferences p = context.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE);
            p.edit()
                .putBoolean("assistant_restore_pending", p.getBoolean("wake.engine.enabled", false))
                .putLong("assistant_restore_pending_at", System.currentTimeMillis())
                .apply();
        } catch (Exception e) {
            android.util.Log.w(TAG, "Unable to persist assistant boot recovery state", e);
        }
    }
}
