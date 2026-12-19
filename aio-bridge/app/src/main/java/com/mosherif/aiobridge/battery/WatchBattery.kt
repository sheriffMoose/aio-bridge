package com.mosherif.aiobridge.battery

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/**
 * The watch's battery, sent by AIO Bridge's watch app over the Wear OS Data Layer: Galaxy watches don't report it over
 * standard Bluetooth, and Samsung's own channel is closed to other apps.
 */
object WatchBattery {
    data class Reading(val name: String, val percent: Int, val charging: Boolean, val at: Long) {
        /** The watch sends at least every 15 minutes; after half an hour it's gone or off the phone. */
        fun fresh(now: Long = System.currentTimeMillis()) = now - at <= 30 * 60_000L
    }

    const val LEVEL = "/aio/battery"
    const val ASK = "/aio/battery/ask"

    @Volatile var latest: Reading? = null
        private set

    /** Called when a new reading arrives (the battery module emits `devices_changed`). */
    @Volatile var onChange: (() -> Unit)? = null

    @Volatile private var asked = 0L

    fun parse(bytes: ByteArray, at: Long = System.currentTimeMillis()): Reading? =
        runCatching {
            val j = JSONObject(String(bytes, Charsets.UTF_8))
            Reading(j.getString("name"), j.getInt("percent").also { require(it in 0..100) }, j.optBoolean("charging"), at)
        }.getOrNull()

    /** The fresh reading, if any; when there's none, asks the watch (at most once a minute). */
    fun current(context: Context): Reading? {
        latest?.takeIf { it.fresh() }?.let { return it }
        val now = System.currentTimeMillis()
        if (now - asked > 60_000L) {
            asked = now
            Wearable.getNodeClient(context).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { Wearable.getMessageClient(context).sendMessage(it.id, ASK, ByteArray(0)) }
            }
        }
        return null
    }

    class Listener : WearableListenerService() {
        override fun onMessageReceived(event: MessageEvent) {
            if (event.path != LEVEL) return
            val r = parse(event.data) ?: return
            val changed = latest?.let { it.percent != r.percent || it.charging != r.charging || !it.fresh() } ?: true
            latest = r
            if (changed) onChange?.invoke()
        }
    }
}
