package com.jarvis.assistant.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.brain.Lang

/** One message from a notification (WhatsApp, SMS, Telegram...). */
data class InboxMessage(
    val key: String,
    val app: String,
    val sender: String,
    val text: String,
    val time: Long,
    /** The notification's "Reply" button, if it has one. */
    val reply: Notification.Action?,
    var read: Boolean = false,
)

/**
 * Lets Jarvis read your notifications (Settings > Notification access > Jarvis):
 *  - "naye messages padho" / "read my messages"
 *  - "Rahul ko reply karo ki main aa raha hoon" (uses the notification's Reply button)
 *  - announces incoming calls: "Sir, Papa ka call aa raha hai"
 * Messages are kept only in memory (never saved or uploaded).
 */
class JarvisNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile var instance: JarvisNotificationListener? = null
            private set

        fun isRunning() = instance != null

        private val inbox = ArrayList<InboxMessage>()

        /** Apps whose notifications count as "messages". */
        private val MESSAGING = mapOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business",
            "com.google.android.apps.messaging" to "Messages", "com.android.mms" to "Messages",
            "com.samsung.android.messaging" to "Messages", "com.vivo.message" to "Messages",
            "org.telegram.messenger" to "Telegram", "com.instagram.android" to "Instagram",
            "com.facebook.orca" to "Messenger", "com.snapchat.android" to "Snapchat",
            "com.google.android.gm" to "Gmail",
        )
        private val DIALERS = setOf(
            "com.google.android.dialer", "com.android.dialer", "com.android.incallui", "com.vivo.incallui",
            "com.samsung.android.incallui", "com.android.server.telecom",
        )

        /** Newest messages first. [onlyUnread] = not yet read out by Jarvis. */
        fun messages(onlyUnread: Boolean = true): List<InboxMessage> = synchronized(inbox) {
            inbox.filter { !onlyUnread || !it.read }.sortedByDescending { it.time }
        }

        fun markRead(list: List<InboxMessage>) = synchronized(inbox) { list.forEach { it.read = true } }

        /** Finds the newest message from someone whose name matches [who] ("" = newest of all). */
        fun findFrom(who: String): InboxMessage? = synchronized(inbox) {
            val q = Lang.words(who).joinToString(" ")
            inbox.filter { it.reply != null }.sortedByDescending { it.time }.firstOrNull {
                q.isEmpty() || Lang.words(it.sender).joinToString(" ").contains(q) ||
                    com.jarvis.assistant.actions.Matching.contactScore(who, it.sender) >= 70
            }
        }

        /** Sends [text] through the notification's Reply button. Returns true if sent. */
        fun reply(msg: InboxMessage, text: String): Boolean {
            val service = instance ?: return false
            val action = msg.reply ?: return false
            val inputs = action.remoteInputs ?: return false
            return runCatching {
                val intent = Intent()
                val results = Bundle()
                for (ri in inputs) results.putCharSequence(ri.resultKey, text)
                RemoteInput.addResultsToIntent(inputs, intent, results)
                action.actionIntent.send(service, 0, intent)
                true
            }.getOrDefault(false)
        }
    }

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { instance = null }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val pkg = sbn.packageName

        // Incoming call -> "Sir, Papa ka call aa raha hai"
        if (n.category == Notification.CATEGORY_CALL || pkg in DIALERS) {
            val s = Assistant.settings
            val ringing = n.fullScreenIntent != null || text.contains(Regex("(?i)incoming|calling|call aa|इनकमिंग"))
            if (s.announceCalls && title.isNotBlank() && ringing && !text.contains(Regex("(?i)ongoing|missed|on call|chal raha"))) {
                Assistant.announce("Sir, $title ka call aa raha hai.", once = "call:$title")
            }
            return
        }

        val app = MESSAGING[pkg] ?: return
        if (title.isBlank() || text.isBlank()) return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return // "5 new messages" summaries
        if (text.matches(Regex("(?i)\\d+ new messages?|checking for new messages"))) return
        val replyAction = n.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true }
        val msg = InboxMessage(sbn.key + ":" + text.hashCode(), app, title, text.take(400), sbn.postTime, replyAction)
        synchronized(inbox) {
            if (inbox.any { it.key == msg.key }) return
            inbox.add(msg)
            while (inbox.size > 40) inbox.removeAt(0)
        }
        if (Assistant.settings.announceMessages) {
            Assistant.announce("Sir, $title ka $app message: ${text.take(150)}", once = msg.key)
        }
    }
}
