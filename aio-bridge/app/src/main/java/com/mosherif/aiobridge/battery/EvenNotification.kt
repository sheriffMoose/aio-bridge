package com.mosherif.aiobridge.battery

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * The Even app's ongoing notification ("G2: 47%  R1: 60%") is the only place outside Even's own Bluetooth link that
 * shows the ring's battery, so AIO Bridge reads it (with the user's notification access).
 */
object EvenNotification {
    /** Latest levels by model ("g2", "ring1"); empty while there's no Even notification or no access. */
    @Volatile var levels: Map<String, Int> = emptyMap()
        private set

    /** Called when [levels] changes (the battery module emits `devices_changed`). */
    @Volatile var onChange: (() -> Unit)? = null

    private val LINE = Regex("""\b(G2|R1):\s*(\d{1,3})%""")
    private val MODEL = mapOf("G2" to "g2", "R1" to "ring1")

    fun parse(text: CharSequence?): Map<String, Int> =
        LINE.findAll(text ?: "").mapNotNull { m ->
            m.groupValues[2].toInt().takeIf { it in 0..100 }?.let { MODEL.getValue(m.groupValues[1]) to it }
        }.toMap()

    fun allowed(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.contains(ComponentName(context, Listener::class.java).flattenToString()) == true

    /** After an app update Android can leave the listener unbound until reboot: ask for it again. */
    fun rebind(context: Context) {
        if (allowed(context)) NotificationListenerService.requestRebind(ComponentName(context, Listener::class.java))
    }

    internal fun update(new: Map<String, Int>) {
        if (new == levels) return
        levels = new
        onChange?.invoke()
    }

    class Listener : NotificationListenerService() {
        override fun onListenerConnected() = read()

        override fun onListenerDisconnected() = update(emptyMap())

        override fun onNotificationPosted(sbn: StatusBarNotification) {
            if (sbn.packageName == EVEN) read()
        }

        override fun onNotificationRemoved(sbn: StatusBarNotification) {
            if (sbn.packageName == EVEN) read()
        }

        private fun read() =
            update(
                runCatching { activeNotifications }.getOrNull().orEmpty()
                    .filter { it.packageName == EVEN }
                    .fold(emptyMap()) { acc, n -> acc + parse(n.notification.extras.getCharSequence("android.text")) },
            )
    }

    private const val EVEN = "com.even.sg"
}
