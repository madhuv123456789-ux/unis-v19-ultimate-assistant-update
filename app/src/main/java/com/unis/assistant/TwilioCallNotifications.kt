package com.unis.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

object TwilioCallNotifications {
    const val EXTRA_APPROVAL_ID = "twilio_approval_id"
    const val EXTRA_DECISION = "twilio_approval_decision"
    private const val CHANNEL_ID = "unis_twilio_call_approval"
    private const val CHANNEL_NAME = "UNIS call approvals"
    private const val TAG = "UNIS-CallPush"

    fun showApproval(
        context: Context,
        approvalId: String,
        callerNumber: String,
        callerName: String,
        purpose: String,
        expiresInSeconds: Long
    ) {
        if (approvalId.isBlank()) {
            android.util.Log.w(TAG, "Ignored call approval notification without an approval ID")
            return
        }
        val notificationId = approvalId.hashCode()
        val details = listOf(callerName, callerNumber, purpose)
            .filter(String::isNotBlank)
            .joinToString("\n")
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle("Incoming call for UNIS")
            .setContentText(details.take(100))
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setTimeoutAfter(expiresInSeconds.coerceAtLeast(1L) * 1000L)
        builder.addAction(
            0,
            "Accept",
            actionIntent(context, notificationId, approvalId, "accept")
        )
        builder.addAction(
            0,
            "Reject",
            actionIntent(context, notificationId, approvalId, "reject")
        )
        notify(context, notificationId, builder.build())
    }

    fun showMessage(
        context: Context,
        callerNumber: String,
        callerName: String,
        purpose: String,
        message: String,
        messageId: String = ""
    ): Boolean {
        val details = listOf(
            callerName,
            callerNumber,
            purpose,
            message
        ).filter(String::isNotBlank).joinToString("\n")
        val id = messageId.takeIf(String::isNotBlank)?.hashCode() ?: details.hashCode()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle("Caller left a message")
            .setContentText(details.take(100))
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        return notify(context, id, notification)
    }

    fun showDecisionResult(context: Context, approvalId: String, decision: String) {
        val id = approvalId.hashCode()
        val accepted = decision == "accept"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle(if (accepted) "Calling you to connect" else "Call declined")
            .setContentText(
                if (accepted) "Answer the incoming call to speak with the caller."
                else "The caller has been asked to leave a message."
            )
            .setAutoCancel(true)
            .build()
        notify(context, id, notification)
    }

    fun showDecisionFailure(context: Context, approvalId: String, detail: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle("Call decision was not sent")
            .setContentText("Open UNIS and try again. $detail")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "Open UNIS and try again. $detail"
            ))
            .setAutoCancel(true)
            .build()
        notify(context, approvalId.hashCode(), notification)
    }

    private fun actionIntent(
        context: Context,
        notificationId: Int,
        approvalId: String,
        decision: String
    ): PendingIntent {
        val intent = Intent(context, TwilioCallApprovalReceiver::class.java)
            .setAction("com.unis.assistant.TWILIO_CALL_${decision.uppercase()}")
            .putExtra(EXTRA_APPROVAL_ID, approvalId)
            .putExtra(EXTRA_DECISION, decision)
        return PendingIntent.getBroadcast(
            context,
            notificationId xor decision.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notify(context: Context, id: Int, notification: android.app.Notification): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH)
            )
        }
        try {
            manager.notify(id, notification)
            return true
        } catch (error: SecurityException) {
            android.util.Log.e(TAG, "Notification permission is not available for call approval", error)
            return false
        }
    }
}
