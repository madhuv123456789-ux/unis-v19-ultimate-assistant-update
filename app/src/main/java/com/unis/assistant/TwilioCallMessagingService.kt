package com.unis.assistant

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class TwilioCallMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        TwilioCallPushClient.registerDevice(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["type"]) {
            "call_approval" -> TwilioCallNotifications.showApproval(
                this,
                message.data["approvalId"].orEmpty(),
                message.data["callerNumber"].orEmpty(),
                message.data["callerName"].orEmpty(),
                message.data["purpose"].orEmpty(),
                message.data["expiresInSeconds"]?.toLongOrNull() ?: 45L
            )
            "call_message" -> {
                val messageId = message.data["messageId"].orEmpty()
                val shown = TwilioCallNotifications.showMessage(
                    this,
                    message.data["callerNumber"].orEmpty(),
                    message.data["callerName"].orEmpty(),
                    message.data["purpose"].orEmpty(),
                    message.data["message"].orEmpty(),
                    messageId
                )
                if (shown) TwilioCallPushClient.acknowledgeMessage(this, messageId)
            }
        }
    }
}
