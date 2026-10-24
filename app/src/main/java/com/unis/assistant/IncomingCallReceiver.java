package com.unis.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;
import android.util.Log;

/**
 * CONSOLIDATION: This receiver is now minimal.
 * 
 * All incoming-call handling is centralized in MainActivity.phoneStateReceiver.
 * This receiver only stores call metadata for MainActivity to retrieve.
 * 
 * The phoneStateReceiver in MainActivity is the SINGLE source of truth for all call state changes.
 */
public class IncomingCallReceiver extends BroadcastReceiver {
    private static final String TAG = "UNIS-IncomingCallRcv";
    public static final String PREF_CALL_OVERLAY_DISMISSED = "overlay.call_dismissed";
    
    @Override public void onReceive(Context context, Intent intent) {
        if(intent==null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) {
            return;
        }
        
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        Log.i(TAG, "UNIS/CALL: PHONE_STATE_RECEIVED state=" + state);

        SharedPreferences prefs = context.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE);
        boolean incomingCallAssistantEnabled =
            prefs.getBoolean("incoming_call_overlay_enabled", false);
        
        // Store caller metadata when ringing. Only forward later states for a
        // call that was observed ringing; outgoing calls also emit OFFHOOK/IDLE
        // and must never activate the incoming-call overlay.
        boolean trackedIncomingCall = prefs.getBoolean("call_incoming", false) &&
            (TelephonyManager.EXTRA_STATE_RINGING.equals(
                prefs.getString("incoming_state", "")) ||
             TelephonyManager.EXTRA_STATE_OFFHOOK.equals(
                prefs.getString("incoming_state", "")));
        boolean staleCallLifecycleAwaitingIdle =
            prefs.getBoolean("overlay_call_lifecycle_active", false) &&
            !prefs.getBoolean("call_incoming", false);
        boolean resetStaleLifecycleForNewRing =
            TelephonyManager.EXTRA_STATE_RINGING.equals(state) &&
                staleCallLifecycleAwaitingIdle;
        if(TelephonyManager.EXTRA_STATE_RINGING.equals(state)){
            long now = System.currentTimeMillis();
            long previousIncomingAt = prefs.getLong("incoming_at", 0L);
            boolean alreadyIncoming = prefs.getBoolean("call_incoming", false) &&
                TelephonyManager.EXTRA_STATE_RINGING.equals(
                    prefs.getString("incoming_state", ""));
            String broadcastNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            String number = broadcastNumber == null || broadcastNumber.trim().isEmpty()
                ? (alreadyIncoming ? prefs.getString("incoming_number", "") : "")
                : broadcastNumber.trim();
            if (alreadyIncoming && now - previousIncomingAt < 5000L) {
                Log.i(TAG, "Repeated RINGING event received; refreshing call overlay state");
            }
            if (resetStaleLifecycleForNewRing) {
                Log.w(TAG, "UNIS/CALL: clearing stale previous call lifecycle before new RINGING event");
            }
            if (incomingCallAssistantEnabled && !alreadyIncoming) {
                // Release wake/command ownership before the foreground host is
                // scheduled. Duplicate RINGING broadcasts must not interrupt
                // the active call-decision listener.
                MicrophoneManager.INSTANCE.stopListening("incoming_call_detected");
            }
            Log.i(TAG, "UNIS/CALL: NUMBER_RECEIVED=" + (number == null || number.isEmpty() ? "unknown" : number));
            Log.i(TAG, "UNIS/CALL: CONTACT_LOOKUP_DEFERRED_TO_OVERLAY=true");
            prefs.edit()
                .putString("incoming_number", number)
                .putString("incoming_caller_name", "")
                .putString("incoming_caller_name_number", number)
                .putLong("incoming_at", alreadyIncoming && previousIncomingAt > 0L
                    ? previousIncomingAt : now)
                .putString("incoming_state", TelephonyManager.EXTRA_STATE_RINGING)
                .putBoolean("call_incoming", true)
                .putBoolean(PREF_CALL_OVERLAY_DISMISSED, false)
                .apply();
            Log.i(TAG, "Incoming call stored: " + (number == null ? "unknown" : number));
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ||
                TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            boolean callAssistantListening = MicrophoneManager.INSTANCE.isCallListening();
            if (trackedIncomingCall || callAssistantListening ||
                (TelephonyManager.EXTRA_STATE_IDLE.equals(state) && staleCallLifecycleAwaitingIdle)) {
                if ((incomingCallAssistantEnabled && trackedIncomingCall) || callAssistantListening) {
                    // Do not leave call recognition active while the call is
                    // active or ended, even if the overlay is being recreated.
                    MicrophoneManager.INSTANCE.stopListening("call_" +
                        (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ? "offhook" : "idle"));
                }
                prefs.edit()
                    .putString("incoming_state", state)
                    .putBoolean("call_incoming",
                        !TelephonyManager.EXTRA_STATE_IDLE.equals(state))
                    .putBoolean(
                        PREF_CALL_OVERLAY_DISMISSED,
                        TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ||
                            TelephonyManager.EXTRA_STATE_IDLE.equals(state) ||
                            prefs.getBoolean(PREF_CALL_OVERLAY_DISMISSED, false))
                    .apply();
            }
        }

        boolean shouldForwardToIncomingCallOverlay =
            incomingCallAssistantEnabled &&
                (TelephonyManager.EXTRA_STATE_RINGING.equals(state) ||
                    trackedIncomingCall ||
                    MicrophoneManager.INSTANCE.isCallListening() ||
                    (TelephonyManager.EXTRA_STATE_IDLE.equals(state) && staleCallLifecycleAwaitingIdle));
        if (!shouldForwardToIncomingCallOverlay) {
            Log.i(TAG, "UNIS/CALL: assistant disabled or no tracked incoming call; leaving phone state to Android " + state);
            return;
        }

        try {
            // Start the foreground host only when a new ringing call needs
            // the overlay. It must not keep or reopen the microphone.
            // Route every phone-state event through the foreground host. A
            // receiver cannot reliably start a background OverlayService on
            // Android O and later.
            Intent foreground = new Intent(context, UnisForegroundService.class)
                .setAction(UnisForegroundService.ACTION_START)
                .putExtra(TelephonyManager.EXTRA_STATE, state)
                .putExtra(TelephonyManager.EXTRA_INCOMING_NUMBER,
                    prefs.getString("incoming_number", ""));
            if (resetStaleLifecycleForNewRing) {
                foreground.putExtra("reset_stale_call_lifecycle", true);
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(foreground);
            } else {
                context.startService(foreground);
            }
            Log.i(TAG, "UNIS/CALL: OVERLAY_START_REQUESTED state=" + state);
            Log.i(TAG, "UNIS/CALL: FOREGROUND_SERVICE_STARTED");
        } catch (Exception e) {
            Log.w(TAG, "Could not forward phone state to OverlayService", e);
        }
    }

}
