package com.mosherif.aiobridge.hub

/** What the HTTP server sends back: a status and an optional JSON body. */
data class Resp(val status: Int, val json: String? = null)

/**
 * The aio/1 front door, free of HTTP plumbing so it can be tested: only loopback Host headers (blocks DNS rebinding),
 * `POST /rpc` with the bearer token turned into the caller's grant, and `GET /widget/<module>?token=` for Even Hub
 * dashboard widgets.
 */
class HttpFront(private val rpc: RpcHandler, private val tokens: TokenStore) {
    /** Dashboard widget data by module id: the JSON the Even app fetches for a widget. */
    val widgets = java.util.concurrent.ConcurrentHashMap<String, (Grant) -> String>()

    fun respond(method: String, path: String, host: String?, origin: String?, auth: String?, body: String, query: String? = null): Resp {
        if (host?.lowercase() !in HOSTS) return Resp(403, """{"error":"forbidden host"}""")
        if (method == "OPTIONS") return Resp(204)
        if (method == "GET" && path.startsWith("/widget/")) return widget(path.removePrefix("/widget/"), query)
        if (method != "POST" || path != "/rpc") return Resp(404, """{"error":"use POST /rpc (aio/1)"}""")
        val token = auth?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim()
        val grant = tokens.check(token, origin)
        val out = rpc.handle(body, RpcHandler.Caller(grant?.modules, origin))
        return if (out == null) Resp(204) else Resp(200, out)
    }

    // The Even app fetches widget data natively, with no Origin, and can only pass the plugin's saved token in the
    // query: so here a token counts whatever origin it was issued to (the request still has to come from this phone).
    private fun widget(id: String, query: String?): Resp {
        val make = widgets[id] ?: return Resp(404, """{"error":"no widget $id"}""")
        val token = query?.split('&')?.firstOrNull { it.startsWith("token=") }?.substringAfter('=')?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        val grant = tokens.find(token) ?: return Resp(401, """{"error":"pair Battery Status on the glasses first"}""")
        if (id !in grant.modules) return Resp(403, """{"error":"not allowed to use $id"}""")
        return Resp(200, make(grant))
    }

    private companion object {
        val HOSTS = setOf("127.0.0.1:8770", "localhost:8770", "127.0.0.1:8771", "localhost:8771") // 8771: HTTPS, for widgets
    }
}
