package com.unis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class TwilioCallApprovalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val approvalId = intent.getStringExtra(TwilioCallNotifications.EXTRA_APPROVAL_ID).orEmpty()
        val decision = intent.getStringExtra(TwilioCallNotifications.EXTRA_DECISION).orEmpty()
        if (approvalId.isBlank() || decision !in setOf("accept", "reject")) {
            Log.w("UNIS-CallPush", "Ignored an invalid call approval action")
            return
        }

        val pendingResult = goAsync()
        TwilioCallPushClient.submitDecision(context, approvalId, decision) { success, detail ->
            if (success) {
                TwilioCallNotifications.showDecisionResult(context, approvalId, decision)
            } else {
                TwilioCallNotifications.showDecisionFailure(context, approvalId, detail)
            }
            pendingResult.finish()
        }
    }
}
