package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.hub.Module
import com.mosherif.aiobridge.sdk.AioError
import org.json.JSONArray
import org.json.JSONObject

/** Finding and pairing TVs, for plugins that pair from their own page ([TvController] provides it). */
interface TvPairing {
    /** Listens on the Wi-Fi for [ms]; (name, host) for each TV found. */
    fun find(ms: Long): List<Pair<String, String>>

    /** Blocking: the TV then shows a code. */
    fun start(host: String)

    /** Blocking: throws [InvalidCodeException] for a wrong code, anything else when pairing broke. */
    fun finish(host: String, name: String, code: String)

    /** Every paired TV as (name, host); the client certificate is shared, so each stays paired until forgotten. */
    fun paired(): List<Pair<String, String>>

    /** The host keys go to, or null. */
    fun active(): String?

    /** Switches to a paired TV; false when [host] isn't paired. */
    fun use(host: String): Boolean

    /** Forgets [host] (the active TV when null); the certificate goes with the last one. */
    fun forget(host: String?)
}

/** The built-in `tv` module: Google TV keys, connection state and pairing over aio/1. */
class TvRpcModule(
    private val link: () -> TvLink?,
    private val tvName: () -> String?,
    private val disconnect: () -> Unit,
    private val connect: () -> Unit, // only key presses and `tv.connect` reconnect, so a Disconnect survives status reads
    private val pairing: TvPairing? = null,
) : Module {
    override val id = "tv"

    override val manifest: JSONObject = JSONObject(MANIFEST).also { m ->
        m.getJSONArray("methods").getJSONObject(0).getJSONArray("params").getJSONObject(0).getJSONObject("schema")
            .put("enum", JSONArray(TvKeys.codes.keys.toList()))
    }

    @Volatile private var sink: ((String, JSONObject) -> Unit)? = null
    private var last: String? = null

    override fun call(method: String, params: JSONObject): Any? =
        when (method) {
            "key" -> key(params.getString("key"))
            "status" -> status()
            "connect" -> params.optString("host").let { if (it.isEmpty()) connect().let { null } else use(it) }
            "disconnect" -> disconnect().let { null }
            "find" -> find()
            "pair" -> pair(params.getString("host"), params.optString("name").ifEmpty { params.getString("host") })
            "code" -> code(params.getString("code"))
            "forget" -> pairer().forget(params.optString("host").ifEmpty { null }).let { null }
            else -> throw IllegalArgumentException(method) // the hub only forwards methods in the manifest
        }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) {
        this.sink = sink
    }

    /** Call when the connection may have changed; emits `tv.state` if the status differs from the last one sent. */
    @Synchronized
    fun changed() {
        val s = status()
        if (s.toString() == last) return
        last = s.toString()
        sink?.invoke("state", s)
    }

    private fun status(): JSONObject {
        val tv = link()
        return JSONObject()
            .put("paired", tvName() != null && tv?.state != TvState.NOT_PAIRED) // a saved TV stays paired while disconnected
            .put("connected", tv?.state == TvState.CONNECTED)
            .put("name", tvName() ?: JSONObject.NULL)
            .also { j -> pairing?.let { j.put("tvs", tvs(it)) } } // its presence tells a plugin it can switch TVs
    }

    private fun tvs(p: TvPairing): JSONArray {
        val active = p.active()
        return JSONArray(p.paired().map { (n, h) -> JSONObject().put("name", n).put("host", h).put("active", h == active) })
    }

    private fun use(host: String): Any? {
        if (!pairer().use(host)) throw AioError(NOT_PAIRED, "not_paired")
        return null
    }

    private var pending: Pair<String, String>? = null // (host, name) between `pair` and `code`

    private fun pairer() = pairing ?: throw AioError(PAIR_FAILED, "pair_failed")

    private fun find(): JSONObject =
        JSONObject().put(
            "tvs",
            JSONArray(pairer().find(FIND_MS).distinct().map { (n, h) -> JSONObject().put("name", n).put("host", h) }),
        )

    @Synchronized
    private fun pair(host: String, name: String): Any? {
        pending = null
        runCatching { pairer().start(host) }.onFailure { throw AioError(PAIR_FAILED, "pair_failed") }
        pending = host to name
        return null
    }

    @Synchronized
    private fun code(code: String): Any? {
        val (host, name) = pending ?: throw AioError(PAIR_FAILED, "pair_failed")
        try {
            pairer().finish(host, name, code.trim())
        } catch (e: InvalidCodeException) {
            throw AioError(WRONG_CODE, "wrong_code") // the TV still shows the same code: keep the pairing for a retype
        } catch (e: Exception) {
            pending = null
            throw AioError(PAIR_FAILED, "pair_failed")
        }
        pending = null
        return null
    }

    private fun key(name: String): Any? {
        val code = TvKeys.codes.getValue(name) // the manifest's enum already rejected unknown keys
        connect()
        val tv = link()
        // After a disconnect or a TV wake-up the link is still handshaking: give it a moment rather than fail.
        val until = System.currentTimeMillis() + CONNECT_WAIT_MS
        while (tv?.state == TvState.CONNECTING && System.currentTimeMillis() < until) Thread.sleep(50)
        return when {
            tv == null || tv.state == TvState.NOT_PAIRED -> throw AioError(NOT_PAIRED, "not_paired")
            tv.send(code) -> null
            else -> throw AioError(TV_UNREACHABLE, "tv_unreachable")
        }
    }

    companion object {
        const val TV_UNREACHABLE = 1
        const val NOT_PAIRED = 2
        const val PAIR_FAILED = 3
        const val WRONG_CODE = 4
        const val FIND_MS = 3000L
        const val CONNECT_WAIT_MS = 1500L // under the plugin's 2 s call timeout

        private val STATUS = """{"type":"object","properties":{"paired":{"type":"boolean"},"connected":{"type":"boolean"},"name":{"type":["string","null"]},"tvs":{"type":"array","items":{"type":"object","properties":{"name":{"type":"string"},"host":{"type":"string"},"active":{"type":"boolean"}}}}}}"""
        private val MANIFEST =
            """
            {"openrpc":"1.3.2","info":{"title":"Google TV","version":"1.0.0"},"x-aio-id":"tv","x-aio-protocol":"aio/1",
             "methods":[
              {"name":"key","summary":"Press a remote key","params":[{"name":"key","required":true,"schema":{"type":"string"}}],
               "result":{"name":"none","schema":{"type":"null"}},"x-aio-timeout-ms":3000,
               "errors":[{"code":1,"message":"tv_unreachable"},{"code":2,"message":"not_paired"}]},
              {"name":"status","summary":"Pairing and connection state","params":[],"result":{"name":"status","schema":$STATUS}},
              {"name":"connect","summary":"Reconnect to the active TV, or switch to the paired TV at host","params":[{"name":"host","schema":{"type":"string"}}],"result":{"name":"none","schema":{"type":"null"}},"errors":[{"code":2,"message":"not_paired"}]},
              {"name":"disconnect","summary":"Drop the connection until the next key or connect","params":[],"result":{"name":"none","schema":{"type":"null"}}},
              {"name":"find","summary":"Google TVs on this Wi-Fi","params":[],"x-aio-timeout-ms":6000,
               "result":{"name":"tvs","schema":{"type":"object","properties":{"tvs":{"type":"array","items":{"type":"object","properties":{"name":{"type":"string"},"host":{"type":"string"}}}}}}}},
              {"name":"pair","summary":"Start pairing: the TV shows a code","params":[{"name":"host","required":true,"schema":{"type":"string"}},{"name":"name","schema":{"type":"string"}}],
               "result":{"name":"none","schema":{"type":"null"}},"x-aio-timeout-ms":15000,"errors":[{"code":3,"message":"pair_failed"}]},
              {"name":"code","summary":"Finish pairing with the code the TV shows","params":[{"name":"code","required":true,"schema":{"type":"string"}}],
               "result":{"name":"none","schema":{"type":"null"}},"x-aio-timeout-ms":15000,"errors":[{"code":3,"message":"pair_failed"},{"code":4,"message":"wrong_code"}]},
              {"name":"forget","summary":"Forget the TV at host (the active TV when omitted)","params":[{"name":"host","schema":{"type":"string"}}],"result":{"name":"none","schema":{"type":"null"}}}
             ],
             "x-aio-events":{"state":$STATUS}}
            """
    }
}
