package com.pocketai.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class CapturedNotification(val app: String, val title: String, val text: String, val category: String, val time: Long)

class SmartNotificationService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        runCatching { activeNotifications?.forEach { addSbn(it) } }
    }

    override fun onListenerDisconnected() { instance = null; super.onListenerDisconnected() }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        addSbn(sbn)
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val vips = getSharedPreferences("pocketai_rules", 0).getStringSet("vips", emptySet()) ?: emptySet()
        if (title.isNotBlank() && vips.any { title.contains(it, true) }) onVipNotification?.invoke(title, text)
    }

    private fun addSbn(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == "com.pocketai.app" || pkg == "android" || (n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" | ") { it.toString().trim() }.orEmpty()
        val text = big.ifBlank { lines }.ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty() }
        if (title.isBlank() && text.isBlank()) return
        val cat = when {
            pkg.contains("whatsapp") || pkg.contains("messaging") || pkg.contains("telegram") -> "Chats"
            pkg.contains("gm") || pkg.contains("mail") || pkg.contains("outlook") -> "Email"
            (title + " " + text).contains(Regex("(?i)otp|urgent|alert|bank|payment|missed call")) -> "Urgent"
            else -> "Updates"
        }
        synchronized(recent) {
            recent.removeAll { it.app == pkg.substringAfterLast(".") && it.title == title && it.text == text }
            recent.add(0, CapturedNotification(pkg.substringAfterLast("."), title, text, cat, sbn.postTime))
            if (recent.size > 35) recent.removeAt(recent.lastIndex)
        }
    }

    companion object {
        @Volatile var instance: SmartNotificationService? = null
        @Volatile var onVipNotification: ((String, String) -> Unit)? = null
        val recent = mutableListOf<CapturedNotification>()
        fun snapshot(): List<CapturedNotification> {
            instance?.let { svc -> runCatching { svc.activeNotifications?.forEach { svc.addSbn(it) } } }
            return synchronized(recent) { recent.toList() }
        }
    }
}
