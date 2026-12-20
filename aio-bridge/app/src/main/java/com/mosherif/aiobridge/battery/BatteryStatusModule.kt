package com.mosherif.aiobridge.battery

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import org.json.JSONArray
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

/** A connected Bluetooth device that reports its battery (earbuds, headphones, some watches). */
data class Gadget(val name: String, val kind: String, val percent: Int) {
    fun json(): JSONObject = JSONObject().put("name", name).put("kind", kind).put("percent", percent)

    companion object {
        /** From BluetoothClass.Device.Major: what the glasses draw for it. */
        fun kind(major: Int) =
            when (major) {
                0x0400 -> "audio"
                0x0700 -> "watch"
                0x0200 -> "phone"
                else -> "other"
            }

        fun of(name: String, major: Int, level: Int): Gadget? = if (level !in 0..100) null else Gadget(name, kind(major), level)
    }
}

/** The Even R1 as a `devices` entry, when it answered. */
internal fun ringGadget(levels: EvenLevels): List<Gadget> = listOfNotNull(levels.ring?.let { Gadget("Even R1", "ring", it.percent) })

/**
 * The built-in `battery` module (Battery Status): `level` and `changed` for this phone; `devices` and
 * `devices_changed` for connected Bluetooth devices that report a level (needs AIO Bridge's Nearby devices
 * permission). The G2's and R1's levels come from asking them over Bluetooth ([EvenBle]).
 */
class BatteryStatusModule(private val context: Context, val even: EvenBle = EvenBle.forDevice(context)) : Module {
    override val id = "battery"
    override val manifest = JSONObject(context.resources.openRawResource(R.raw.battery_module).bufferedReader().readText())

    @Volatile private var sink: ((String, JSONObject) -> Unit)? = null
    private var last: Reading? = null

    private val phone =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val r = Reading.of(intent) ?: return
                if (r == last) return // the broadcast also fires for temperature and voltage
                last = r
                sink?.invoke("changed", r.json())
            }
        }

    private val bluetooth =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val s = sink ?: return // nobody listening: don't ask the glasses and ring for nothing
                runCatching { devices(cachedOnly = true) }.onSuccess { s("devices_changed", it) } // permission may be revoked
            }
        }

    init {
        val changed = { sink?.let { s -> runCatching { devices(cachedOnly = true) }.onSuccess { s("devices_changed", it) } }; Unit }
        even.onChange = changed
        WatchBattery.onChange = changed
        context.registerReceiver(phone, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val f = IntentFilter(BATTERY_LEVEL_CHANGED).apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        context.registerReceiver(bluetooth, f, Context.RECEIVER_EXPORTED) // system broadcasts
    }

    override fun call(method: String, params: JSONObject): Any? =
        when (method) {
            "level" ->
                (Reading.of(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) ?: throw AioError(1, "battery level unknown")).json()
                    .apply { android.provider.Settings.Global.getString(context.contentResolver, "device_name")?.let { put("name", it) } }
            "devices" -> devices()
            else -> throw IllegalArgumentException(method) // the hub only forwards methods in the manifest
        }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) {
        this.sink = sink
    }

    /** The dashboard widget's data, the G2's and R1's levels asked for over Bluetooth. */
    fun widget(): String {
        val phone = runCatching { call("level", JSONObject()) as JSONObject }.getOrNull()
            ?.let { BatteryWidget.Entry(it.optString("name", "Phone"), it.getInt("percent"), "phone", it.getBoolean("charging")) }
        val glasses = even.fresh().g2?.percent
        val devices = runCatching { devices().getJSONArray("devices") }.getOrDefault(JSONArray())
        return BatteryWidget.json(BatteryWidget.entries(phone, glasses, devices))
    }

    private fun allowed() = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** {devices: [...]}, or error 2 until Nearby devices is allowed. [cachedOnly]: don't wait for Bluetooth (main thread). */
    private fun devices(cachedOnly: Boolean = false): JSONObject {
        // The ring first: the glasses get their own level from the Even SDK, but not the ring's.
        val watch = WatchBattery.current(context)
        val ring = ringGadget(if (cachedOnly) even.cached() else even.fresh()) +
            listOfNotNull(watch?.let { Gadget(it.name, "watch", it.percent) })
        if (!allowed()) {
            if (ring.isEmpty()) throw AioError(2, "open AIO Bridge and allow Nearby devices")
            return JSONObject().put("devices", JSONArray(ring.map { it.json() }))
        }
        val list =
            context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().mapNotNull { d ->
                // getBatteryLevel is hidden API (stable since Android 8.1): -1 when not connected or not reported.
                val level = runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1)
                Gadget.of(d.name ?: return@mapNotNull null, d.bluetoothClass?.majorDeviceClass ?: 0, level)
            }
        // distinctBy: LE Audio earbuds are bonded twice (classic and LE) under one name.
        return JSONObject().put("devices", JSONArray((ring + list.filter { it.name != watch?.name }.distinctBy { it.name }.sortedByDescending { it.kind == "audio" }).map { it.json() }))
    }

    private companion object {
        const val BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    }
}
