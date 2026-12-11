package com.example.deleted

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens ONLY to incoming notifications from WhatsApp (com.whatsapp) and
 * WhatsApp Business (com.whatsapp.w4b) and saves original message text locally
 * in Room so deleted messages remain readable.
 */
class WhatsAppNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: DeletedMessageRepository

    override fun onCreate() {
        super.onCreate()
        repository = DeletedMessageRepository.getInstance(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return

        val packageName = sbn.packageName ?: return
        if (packageName !in ALLOWED_PACKAGES) return

        val notification = sbn.notification ?: return
        val flags = notification.flags

        // Ignore grouped summary headers and ongoing status/call/backup notifications
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val shortText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        val sender = when {
            rawTitle.isNotEmpty() -> rawTitle
            conversationTitle.isNotEmpty() -> conversationTitle
            else -> return
        }

        val messageText = when {
            bigText.isNotEmpty() -> bigText
            shortText.isNotEmpty() -> shortText
            else -> return
        }

        if (shouldIgnoreNotification(sender, messageText)) return

        val postTime = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()

        serviceScope.launch {
            try {
                repository.saveIncomingMessage(
                    sender = sender,
                    message = messageText,
                    sourcePackage = packageName,
                    timestamp = postTime
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to persist notification message", t)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "WANotifListener"

        const val PKG_WHATSAPP = "com.whatsapp"
        const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

        private val ALLOWED_PACKAGES = setOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)

        private val SUMMARY_COUNT_REGEX = Regex(
            "^\\d+\\s+(new\\s+)?messages?(\\s+from\\s+\\d+\\s+chats?)?$",
            RegexOption.IGNORE_CASE
        )

        private val IGNORED_EXACT_OR_SUBSTRINGS = listOf(
            "this message was deleted",
            "you deleted this message",
            "message was deleted",
            "checking for new messages",
            "backing up messages",
            "backup in progress",
            "whatsapp web is currently active",
            "linked device",
            "incoming voice call",
            "incoming video call",
            "ongoing voice call",
            "ongoing video call",
            "missed voice call",
            "missed video call",
            "sending media",
            "sending photo",
            "sending video",
            "sending document",
            "uploading",
            "finishing backup",
            "यह संदेश हटा दिया गया",
            "आपने यह संदेश हटा दिया"
        )

        private val IGNORED_SENDERS = setOf(
            "whatsapp",
            "whatsapp business",
            "backup",
            "whatsapp web"
        )

        internal fun shouldIgnoreNotification(sender: String, message: String): Boolean {
            val normalizedSender = sender.trim().lowercase()
            val normalizedMessage = message.trim().lowercase()

            if (normalizedSender.isEmpty() || normalizedMessage.isEmpty()) return true
            if (normalizedSender in IGNORED_SENDERS) return true
            if (SUMMARY_COUNT_REGEX.matches(normalizedMessage)) return true
            if (normalizedMessage.contains("new messages") && normalizedMessage.contains("chat")) return true
            if (IGNORED_EXACT_OR_SUBSTRINGS.any { normalizedMessage.contains(it) }) return true

            return false
        }
    }
}
