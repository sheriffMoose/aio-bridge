package com.mosherif.aiobridge.samples.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.mosherif.aiobridge.sdk.AioError
import com.mosherif.aiobridge.sdk.AioModuleService
import org.json.JSONObject

/** One battery reading. */
data class Reading(val percent: Int, val charging: Boolean) {
    fun json(): JSONObject = JSONObject().put("percent", percent).put("charging", charging)

    companion object {
        /** From ACTION_BATTERY_CHANGED extras; null when the system has no level yet. */
        fun of(level: Int, scale: Int, plugged: Int): Reading? =
            if (level < 0 || scale <= 0) null else Reading(level * 100 / scale, plugged != 0)

        fun of(intent: Intent?): Reading? =
            intent?.let {
                of(
                    it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                    it.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                    it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
                )
            }
    }
}

/** The sample aio/1 module: `battery.level`, and `battery.changed` whenever the percent or charging state changes. */
class BatteryModule : AioModuleService() {
    private var last: Reading? = null

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val r = Reading.of(intent) ?: return
                if (r == last) return // the broadcast also fires for temperature and voltage
                last = r
                emit("changed", r.json())
            }
        }

    override fun handle(method: String, params: JSONObject): Any? =
        when (method) {
            "level" -> (Reading.of(sticky()) ?: throw AioError(1, "battery level unknown")).json()
            else -> throw AioError(-32601, "no method $method") // the hub checks the manifest first, so this is a guard
        }

    override fun onSubscribed() {
        last = null
        registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) // sticky: delivers the current reading at once
    }

    override fun onUnsubscribed() {
        runCatching { unregisterReceiver(receiver) }
    }

    private fun sticky(): Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
}
