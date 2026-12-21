package com.mosherif.aiobridge.smartthings

import android.content.Context
import com.mosherif.aiobridge.R
import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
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
    private val expire: () -> Unit = {},
    private val signOut: () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) : Module {
    override val id = "smartthings"

    /** Result of the last call, for the settings panel. */
    @Volatile var status: String = "Not signed in"
        private set

    private val rooms = ConcurrentHashMap<String, Pair<Long, Map<String, String>>>() // locationId → (fetched at, roomId → name)

    /** The SmartThings account as the API shows it (it has no email or name): location names and the switch count of
     *  the last device list, for the settings panel. */
    @Volatile var account: Pair<List<String>, Int>? = null
        private set

    // shortcut: a location's name is fetched once per app run, so a rename shows after a restart.
    private val locationNames = ConcurrentHashMap<String, String>()

    class HttpStatus(val code: Int) : IOException("HTTP $code")

    override fun call(method: String, params: JSONObject): Any? =
        try {
            try {
                run(method, params)
            } catch (e: HttpStatus) {
                if (e.code != 401) throw e
                expire() // a token we thought valid: refresh once and retry
                try {
                    run(method, params)
                } catch (e: HttpStatus) {
                    if (e.code == 401) signOut()
                    throw e
                }
            }
        } catch (e: AioError) {
            if (e.code == 1) status = "Signed out"
            throw e
        } catch (e: HttpStatus) {
            if (e.code == 401) {
                status = "Signed out"
                throw AioError(1, "not signed in")
            }
            unreachable(e)
        } catch (e: IOException) {
            unreachable(e)
        } catch (e: JSONException) {
            unreachable(e)
        }

    private fun run(method: String, params: JSONObject): Any {
        val tok = token() ?: throw AioError(1, "not signed in")
        return when (method) {
            "devices" -> JSONObject().put("devices", devices(tok))
            "switch" -> switch(tok, params)
            else -> throw AioError(-32601, "method not found")
        }.also { status = "Signed in" }
    }

    private fun unreachable(e: Exception): Nothing {
        System.err.println("smartthings: call failed: $e") // logcat tag System.err; plain println keeps unit tests free of android.util.Log
        status = "Can't reach SmartThings"
        throw AioError(2, "SmartThings unreachable")
    }

    private fun devices(tok: String): JSONArray {
        val all = ArrayList<JSONObject>()
        var url: String? = "$API/devices?includeStatus=true&includeHealth=true"
        while (url != null) {
            val page = JSONObject(http("GET", url, tok, null))
            page.getJSONArray("items").let { a -> (0 until a.length()).forEach { all += a.getJSONObject(it) } }
            url = page.optJSONObject("_links")?.optJSONObject("next")?.optString("href")?.takeIf { it.startsWith(HOST) }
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
        account = all.map { it.optString("locationId") }.filter { it.isNotEmpty() }.distinct().mapNotNull { locationName(tok, it) } to out.size
        return JSONArray(out.sortedWith(compareBy({ it.getString("room").lowercase() }, { it.getString("label").lowercase() })))
    }

    private fun locationName(tok: String, location: String): String? =
        locationNames[location]
            ?: try {
                JSONObject(http("GET", "$API/locations/$location", tok, null)).optString("name").takeIf { it.isNotEmpty() }?.also { locationNames[location] = it }
            } catch (e: HttpStatus) {
                if (e.code == 401) throw e
                null // a shared location we can't read: left out
            } catch (e: JSONException) {
                null
            }

    private fun roomNames(tok: String, location: String): Map<String, String> {
        rooms[location]?.let { (at, names) -> if (now() - at < ROOMS_TTL) return names }
        val names =
            try {
                val a = JSONObject(http("GET", "$API/locations/$location/rooms", tok, null)).getJSONArray("items")
                (0 until a.length()).associate { a.getJSONObject(it).let { r -> r.getString("roomId") to r.optString("name") } }
            } catch (e: HttpStatus) {
                if (e.code == 401) throw e
                emptyMap() // e.g. a shared location we can't read: its devices show "No room"
            } catch (e: JSONException) {
                emptyMap()
            }
        return names.also { rooms[location] = now() to it }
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
        private const val HOST = "https://api.smartthings.com/"
        private const val API = "${HOST}v1"
        private const val ROOMS_TTL = 10 * 60_000L
        private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        fun create(c: Context): SmartThingsModule {
            val auth = StAuth.get(c)
            return SmartThingsModule(::request, auth::accessToken, JSONObject(c.resources.openRawResource(R.raw.smartthings_module).bufferedReader().readText()), auth::expire, auth::signOut)
        }

        private fun request(method: String, url: String, token: String, body: String?): String {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 2_500
                conn.readTimeout = 3_000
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
