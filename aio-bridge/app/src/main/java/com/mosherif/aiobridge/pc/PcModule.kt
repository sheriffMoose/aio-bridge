package com.mosherif.aiobridge.pc

import android.content.Context
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.KeyValue
import com.mosherif.aiobridge.hub.MemoryKeyValue
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.hub.PrefsKeyValue
import com.mosherif.aiobridge.sdk.AioError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

/**
 * The built-in `pc` module (PC Stats): `metrics` proxies aio-server's `GET /v1/metrics` on the PC (over Tailscale).
 * Optional params: `ping`, the host aio-server pings; `layout`, the plugin's grid ({cols, rows, cells}) for the
 * dashboard widget; `widgetRefresh`, seconds between widget pushes (15, 30, 60 or 300). All are kept in [kv] for
 * [widget] and [widgetRefresh]; `widget` (0.1.1's first four keys) is declared but ignored.
 * [fetch] gets the full URL, returns the body or throws; [config] is (server url, token).
 */
class PcModule(
    private val fetch: (url: String, token: String) -> String,
    private val config: () -> Pair<String, String>,
    override val manifest: JSONObject,
    private val kv: KeyValue = MemoryKeyValue(),
) : Module {
    override val id = "pc"

    /** Result of the last `metrics` call, for the settings panel. */
    @Volatile var status: String = "Not set up"
        private set

    override fun call(method: String, params: JSONObject): Any? {
        val host = params.optString("ping").takeIf { HOST.matches(it) }
        keep("ping", host)
        keep("widgetRefresh", params.optInt("widgetRefresh").takeIf { it in REFRESHES }?.toString())
        keep("layout", PcWidget.layout(params.optJSONObject("layout"))?.let { PcWidget.json(it).toString() })
        val (url, token) = config()
        if (url.isBlank() || token.isBlank()) {
            status = "Not set up"
            throw AioError(1, "not configured")
        }
        try {
            val ping = host?.let { "?ping=" + URLEncoder.encode(it, "UTF-8") } ?: ""
            return JSONObject(fetch("$url/v1/metrics$ping", token)).also { status = "Connected" }
        } catch (e: IOException) {
            status = "Can't reach the PC"
            throw AioError(2, "PC unreachable")
        } catch (e: JSONException) {
            status = "Can't reach the PC"
            throw AioError(2, "PC unreachable")
        }
    }

    /** Polled every second: write only what changed. */
    private fun keep(k: String, v: String?) {
        if (v != null && kv.get(k) != v) kv.put(k, v)
    }

    /**
     * The dashboard widget's data (relay, at the user's widget refresh rate). aio-server samples only while polled: the first call wakes
     * it, the second, [wait] ms later, has values (skipped when it was already awake: the plugin is open). Uses the
     * plugin's last ping host so the target doesn't reset.
     */
    fun widget(wait: Long = 5_000): String {
        val params = JSONObject().apply { kv.get("ping")?.let { put("ping", it) } }
        val layout = kv.get("layout")?.let { runCatching { PcWidget.layout(JSONObject(it)) }.getOrNull() } ?: PcWidget.DEFAULT_LAYOUT
        return try {
            var snap = call("metrics", params) as JSONObject
            if (snap.optJSONObject("values")?.isNull("cpu_pct") != false) {
                Thread.sleep(wait)
                snap = call("metrics", params) as JSONObject
            }
            PcWidget.update(snap.optJSONObject("values") ?: JSONObject(), layout)
        } catch (e: AioError) {
            PcWidget.update(null, layout, if (e.code == 1) "Set up PC in AIO Bridge" else "PC offline")
        }
    }

    /** Seconds the PC widget relay waits between pushes: the plugin's last choice, else a minute. */
    fun widgetRefresh(): Long = kv.get("widgetRefresh")?.toIntOrNull()?.takeIf { it in REFRESHES }?.toLong() ?: 60

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) = Unit // no events

    companion object {
        /** Same rule as aio-server: a host name or IPv4, no leading "-". */
        private val HOST = Regex("[a-z0-9][a-z0-9.-]{0,252}")

        private val REFRESHES = setOf(15, 30, 60, 300)

        private fun prefs(c: Context) = c.getSharedPreferences("pc", Context.MODE_PRIVATE)

        fun url(c: Context): String = prefs(c).getString("url", "") ?: ""

        fun pairedHost(c: Context): String? = prefs(c).getString("paired_host", null)

        fun hasToken(c: Context): Boolean = !prefs(c).getString("token", null).isNullOrEmpty()

        fun save(c: Context, url: String, token: String?) {
            prefs(c).edit().putString("url", url.trim().trimEnd('/')).apply { if (!token.isNullOrBlank()) putString("token", token.trim()) }.apply()
        }

        fun create(c: Context) =
            PcModule(
                ::httpGet,
                { (url(c)) to (prefs(c).getString("token", "") ?: "") },
                JSONObject(c.resources.openRawResource(R.raw.pc_module).bufferedReader().readText()),
                PrefsKeyValue(prefs(c)),
            )

        private fun httpGet(url: String, token: String): String {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.connectTimeout = 1_500
                conn.readTimeout = 1_500 // both under the plugin's 4.5 s call timeout
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}") // 401 too
                return conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }
    }
}
