package com.mosherif.aiobridge.pc

import android.content.Context
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

/**
 * The built-in `pc` module (PC Stats): `metrics` proxies aio-server's `GET /v1/metrics` on the PC (over Tailscale).
 * Optional param `ping`: the host aio-server pings. [fetch] gets the full URL, returns the body or throws; [config] is
 * (server url, token).
 */
class PcModule(
    private val fetch: (url: String, token: String) -> String,
    private val config: () -> Pair<String, String>,
    override val manifest: JSONObject,
) : Module {
    override val id = "pc"

    /** Result of the last `metrics` call, for the settings panel. */
    @Volatile var status: String = "Not set up"
        private set

    override fun call(method: String, params: JSONObject): Any? {
        val (url, token) = config()
        if (url.isBlank() || token.isBlank()) {
            status = "Not set up"
            throw AioError(1, "not configured")
        }
        try {
            val ping = params.optString("ping").takeIf { HOST.matches(it) }?.let { "?ping=" + URLEncoder.encode(it, "UTF-8") } ?: ""
            return JSONObject(fetch("$url/v1/metrics$ping", token)).also { status = "Connected" }
        } catch (e: IOException) {
            status = "Can't reach the PC"
            throw AioError(2, "PC unreachable")
        } catch (e: JSONException) {
            status = "Can't reach the PC"
            throw AioError(2, "PC unreachable")
        }
    }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) = Unit // no events

    companion object {
        /** Same rule as aio-server: a host name or IPv4, no leading "-". */
        private val HOST = Regex("[a-z0-9][a-z0-9.-]{0,252}")

        private fun prefs(c: Context) = c.getSharedPreferences("pc", Context.MODE_PRIVATE)

        fun url(c: Context): String = prefs(c).getString("url", "") ?: ""

        fun hasToken(c: Context): Boolean = !prefs(c).getString("token", null).isNullOrEmpty()

        fun save(c: Context, url: String, token: String?) {
            prefs(c).edit().putString("url", url.trim().trimEnd('/')).apply { if (!token.isNullOrBlank()) putString("token", token.trim()) }.apply()
        }

        fun create(c: Context) =
            PcModule(
                ::httpGet,
                { (url(c)) to (prefs(c).getString("token", "") ?: "") },
                JSONObject(c.resources.openRawResource(R.raw.pc_module).bufferedReader().readText()),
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
