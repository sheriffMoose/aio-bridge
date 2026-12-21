package com.mosherif.aiobridge.smartthings

import com.mosherif.aiobridge.sdk.AioError
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SmartThingsModuleTest {
    private val manifest = JSONObject(File("src/main/res/raw/smartthings_module.json").readText())
    private val calls = mutableListOf<String>()
    private val id1 = "11111111-1111-1111-1111-111111111111"
    private val id2 = "22222222-2222-2222-2222-222222222222"
    private val id3 = "33333333-3333-3333-3333-333333333333"

    private fun device(id: String, label: String?, room: String?, switch: String?, health: String = "ONLINE", name: String = "n-$id") =
        JSONObject()
            .put("deviceId", id)
            .put("name", name)
            .apply { if (label != null) put("label", label) }
            .put("locationId", "L1")
            .apply { if (room != null) put("roomId", room) }
            .put("healthState", JSONObject().put("state", health))
            .put(
                "components",
                JSONArray().put(
                    JSONObject()
                        .put("id", "main")
                        .put(
                            "capabilities",
                            JSONArray().apply {
                                put(JSONObject().put("id", "healthCheck"))
                                if (switch != null) put(JSONObject().put("id", "switch").put("status", JSONObject().put("switch", JSONObject().put("value", switch))))
                            },
                        ),
                ),
            )

    private val rooms = """{"items":[{"roomId":"R1","name":"Office"},{"roomId":"R2","name":"Den"}]}"""

    private val events = mutableListOf<String>()

    private fun module(token: () -> String? = { "tok" }, routes: (String, String, String?) -> String) =
        SmartThingsModule({ method, url, tok, body -> calls += "$method $url $tok ${body ?: ""}".trim(); routes(method, url, body) }, token, manifest, { events += "expire" }, { events += "signOut" })

    private fun page(vararg d: JSONObject, next: String? = null) =
        JSONObject().put("items", JSONArray(d.toList())).put("_links", JSONObject().apply { if (next != null) put("next", JSONObject().put("href", next)) }).toString()

    private fun devices(m: SmartThingsModule) = (m.call("devices", JSONObject()) as JSONObject).getJSONArray("devices")

    @Test
    fun manifestIsTheModule() {
        assertEquals("smartthings", manifest.getString("x-aio-id"))
        val methods = manifest.getJSONArray("methods").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }
        assertEquals(listOf("devices", "switch"), methods)
    }

    @Test
    fun notSignedInIsError1() {
        val m = module(token = { null }) { _, _, _ -> "{}" }
        assertEquals(1, assertThrows(AioError::class.java) { m.call("devices", JSONObject()) }.code)
        assertEquals("Signed out", m.status)
    }

    @Test
    fun listsOnlySwitchesSortedByRoomThenLabel() {
        val m =
            module { _, url, _ ->
                if (url.contains("/rooms")) rooms
                else page(device(id1, "Lamp", "R1", "on"), device(id2, "Lock", "R1", null), device(id3, "Fan", "R2", "off", health = "OFFLINE"))
            }
        val list = devices(m)
        assertEquals(2, list.length())
        assertEquals(JSONObject("""{"id":"$id3","label":"Fan","room":"Den","on":false,"online":false}""").toString(), list.getJSONObject(0).toString())
        assertEquals(JSONObject("""{"id":"$id1","label":"Lamp","room":"Office","on":true,"online":true}""").toString(), list.getJSONObject(1).toString())
        assertEquals("GET https://api.smartthings.com/v1/devices?includeStatus=true&includeHealth=true tok", calls[0])
        assertEquals("GET https://api.smartthings.com/v1/locations/L1/rooms tok", calls[1])
        assertEquals("Signed in", m.status)
    }

    @Test
    fun followsNextPages() {
        val next = "https://api.smartthings.com/v1/devices?page=2"
        val m =
            module { _, url, _ ->
                when {
                    url.contains("/rooms") -> rooms
                    url == next -> page(device(id2, "B", "R1", "off"))
                    else -> page(device(id1, "A", "R1", "on"), next = next)
                }
            }
        assertEquals(2, devices(m).length())
    }

    @Test
    fun accountIsTheHomesAndSwitchCount() {
        val m = module { _, url, _ ->
            when {
                url.contains("/rooms") -> rooms
                url.endsWith("/locations/L1") -> JSONObject().put("name", "My home").toString()
                else -> page(device(id1, "A", "R1", "on"), device(id2, "B", "R1", "off"))
            }
        }
        devices(m)
        devices(m)
        assertEquals(listOf("My home") to 2, m.account)
        assertEquals(1, calls.count { it.contains("/locations/L1 ") }) // the name is fetched once
    }

    @Test
    fun roomsAreCached() {
        val m = module { _, url, _ -> if (url.contains("/rooms")) rooms else page(device(id1, "A", "R1", "on")) }
        devices(m)
        devices(m)
        assertEquals(1, calls.count { it.contains("/rooms") })
    }

    @Test
    fun missingRoomAndLabel() {
        val m = module { _, url, _ -> if (url.contains("/rooms")) rooms else page(device(id1, null, null, null).also { d -> d.getJSONArray("components").getJSONObject(0).getJSONArray("capabilities").put(JSONObject().put("id", "switch")) }) }
        val d = devices(m).getJSONObject(0)
        assertEquals("n-$id1", d.getString("label"))
        assertEquals("No room", d.getString("room"))
        assertEquals(JSONObject.NULL, d.get("on"))
    }

    @Test
    fun switchPostsTheCommand() {
        val m = module { _, _, _ -> """{"results":[{"status":"ACCEPTED"}]}""" }
        val r = m.call("switch", JSONObject().put("id", id1).put("on", false)) as JSONObject
        assertEquals(false, r.getBoolean("on"))
        assertEquals("""POST https://api.smartthings.com/v1/devices/$id1/commands tok {"commands":[{"component":"main","capability":"switch","command":"off"}]}""", calls.single())
    }

    @Test
    fun badIdIsError3() {
        val m = module { _, _, _ -> "{}" }
        assertEquals(3, assertThrows(AioError::class.java) { m.call("switch", JSONObject().put("id", "../x").put("on", true)) }.code)
        assertEquals(0, calls.size)
    }

    @Test
    fun http401TwiceSignsOut() {
        val m = module { _, _, _ -> throw SmartThingsModule.HttpStatus(401) }
        assertEquals(1, assertThrows(AioError::class.java) { m.call("devices", JSONObject()) }.code)
        assertEquals(listOf("expire", "signOut"), events)
        assertEquals("Signed out", m.status)
    }

    @Test
    fun http401OnceRefreshesAndRetries() {
        var first = true
        val m = module { _, _, _ -> if (first) { first = false; throw SmartThingsModule.HttpStatus(401) } else """{"results":[]}""" }
        assertEquals(true, (m.call("switch", JSONObject().put("id", id1).put("on", true)) as JSONObject).getBoolean("on"))
        assertEquals(listOf("expire"), events)
    }

    @Test
    fun unreadableRoomsMeanNoRoom() {
        val m = module { _, url, _ -> if (url.contains("/rooms")) throw SmartThingsModule.HttpStatus(403) else page(device(id1, "A", "R1", "on")) }
        assertEquals("No room", devices(m).getJSONObject(0).getString("room"))
    }

    @Test
    fun unreachableIsError2() {
        val m = module { _, _, _ -> throw IOException("timeout") }
        assertEquals(2, assertThrows(AioError::class.java) { m.call("devices", JSONObject()) }.code)
        assertEquals("Can't reach SmartThings", m.status)
        val n = module(token = { throw IOException("timeout") }) { _, _, _ -> "{}" }
        assertEquals(2, assertThrows(AioError::class.java) { n.call("devices", JSONObject()) }.code)
    }

    @Test
    fun badJsonIsError2() {
        val m = module { _, _, _ -> "<html>" }
        assertEquals(2, assertThrows(AioError::class.java) { m.call("devices", JSONObject()) }.code)
    }
}
