package com.mosherif.aiobridge.smartthings

import android.content.Context
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The built-in `smartthings` module: `devices` lists every switchable device (switch on component `main`) with its
 * room, state and health; `switch` turns one on or off. Calls the SmartThings REST API with [StAuth]'s token.
 * [http] is (method, full url, token, JSON body or null) → response body; throws [HttpStatus] for non-2xx.
 * [token] is null when signed out and throws IOException when SmartThings can't be reached.
 */
class SmartThingsModule(
    private val http: (method: String, url: String, token: String, body: String?) -> String,
    private val token: () -> String?,
    override val manifest: JSONObject,
    private val now: () -> Long = System::currentTimeMillis,
) : Module {
    override val id = "smartthings"

    /** Result of the last call, for the settings panel. */
    @Volatile var status: String = "Not signed in"
        private set

    private val rooms = HashMap<String, Pair<Long, Map<String, String>>>() // locationId → (fetched at, roomId → name)

    class HttpStatus(val code: Int) : IOException("HTTP $code")

    override fun call(method: String, params: JSONObject): Any? =
        try {
            val tok = token() ?: throw AioError(1, "not signed in")
            when (method) {
                "devices" -> JSONObject().put("devices", devices(tok))
                "switch" -> switch(tok, params)
                else -> throw AioError(-32601, "method not found")
            }.also { status = "Signed in" }
        } catch (e: AioError) {
            if (e.code == 1) status = "Signed out"
            throw e
        } catch (e: HttpStatus) {
            if (e.code == 401) {
                status = "Signed out"
                throw AioError(1, "not signed in")
            }
            unreachable()
        } catch (e: IOException) {
            unreachable()
        } catch (e: JSONException) {
            unreachable()
        }

    private fun unreachable(): Nothing {
        status = "Can't reach SmartThings"
        throw AioError(2, "SmartThings unreachable")
    }

    private fun devices(tok: String): JSONArray {
        val all = ArrayList<JSONObject>()
        var url: String? = "$API/devices?includeStatus=true&includeHealth=true"
        while (url != null) {
            val page = JSONObject(http("GET", url, tok, null))
            page.getJSONArray("items").let { a -> (0 until a.length()).forEach { all += a.getJSONObject(it) } }
            url = page.optJSONObject("_links")?.optJSONObject("next")?.optString("href")?.takeIf { it.startsWith(API) }
        }
        val out =
            all.mapNotNull { d ->
                val main = d.optJSONArray("components")?.let { c -> (0 until c.length()).map { c.getJSONObject(it) } }?.firstOrNull { it.optString("id") == "main" } ?: return@mapNotNull null
                val sw = main.optJSONArray("capabilities")?.let { c -> (0 until c.length()).map { c.getJSONObject(it) } }?.firstOrNull { it.optString("id") == "switch" } ?: return@mapNotNull null
                val value = sw.optJSONObject("status")?.optJSONObject("switch")?.opt("value")
                val room = d.optString("roomId").takeIf { it.isNotEmpty() }?.let { roomNames(tok, d.optString("locationId"))[it] } ?: "No room"
                JSONObject()
                    .put("id", d.getString("deviceId"))
                    .put("label", d.optString("label").ifEmpty { d.optString("name") })
                    .put("room", room)
                    .put("on", if (value is String) value == "on" else JSONObject.NULL)
                    .put("online", d.optJSONObject("healthState")?.optString("state") == "ONLINE")
            }
        return JSONArray(out.sortedWith(compareBy({ it.getString("room").lowercase() }, { it.getString("label").lowercase() })))
    }

    private fun roomNames(tok: String, location: String): Map<String, String> {
        rooms[location]?.let { (at, names) -> if (now() - at < ROOMS_TTL) return names }
        val a = JSONObject(http("GET", "$API/locations/$location/rooms", tok, null)).getJSONArray("items")
        return (0 until a.length()).associate { a.getJSONObject(it).let { r -> r.getString("roomId") to r.optString("name") } }.also { rooms[location] = now() to it }
    }

    private fun switch(tok: String, params: JSONObject): JSONObject {
        val id = params.optString("id")
        if (!UUID.matches(id)) throw AioError(3, "bad device id")
        val on = params.optBoolean("on")
        val body = JSONObject().put("commands", JSONArray().put(JSONObject().put("component", "main").put("capability", "switch").put("command", if (on) "on" else "off")))
        http("POST", "$API/devices/$id/commands", tok, body.toString())
        return JSONObject().put("on", on)
    }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) = Unit // no events

    companion object {
        private const val API = "https://api.smartthings.com/v1"
        private const val ROOMS_TTL = 10 * 60_000L
        private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        fun create(c: Context): SmartThingsModule {
            val auth = StAuth.get(c)
            return SmartThingsModule(::request, auth::accessToken, JSONObject(c.resources.openRawResource(R.raw.smartthings_module).bufferedReader().readText()))
        }

        private fun request(method: String, url: String, token: String, body: String?): String {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 4_000
                conn.readTimeout = 4_000
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                if (conn.responseCode !in 200..299) throw HttpStatus(conn.responseCode)
                return conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }
    }
}
