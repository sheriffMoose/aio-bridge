package com.mosherif.aiobridge.hub

import org.json.JSONObject

/**
 * Battery of the Even devices, as glasses apps report it (`hub.device`). Android can't read it: the Even app owns
 * that Bluetooth link, but the Even Hub SDK gives each glasses app the levels.
 */
class Devices(private val clock: () -> Long = System::currentTimeMillis) {
    data class Report(val battery: Int, val charging: Boolean, val at: Long)

    private val reports = HashMap<String, Report>()

    /** The last report for [model] ("g2", "ring1"), or null when there is none from the last 10 minutes. */
    fun latest(model: String): Report? = synchronized(reports) { reports[model] }?.takeIf { clock() - it.at <= FRESH_MS }

    fun builtin() =
        RpcHandler.Builtin { p, _ ->
            val model = p.optString("model")
            val battery = p.optInt("battery", -1)
            if (model !in MODELS || battery !in 0..100) throw HubError(-32602, "expected {model: g2|ring1, battery: 0..100, charging?: boolean}")
            synchronized(reports) { reports[model] = Report(battery, p.optBoolean("charging"), clock()) }
            JSONObject()
        }

    companion object {
        const val FRESH_MS = 10 * 60_000L
        val MODELS = setOf("g2", "ring1")
    }
}
