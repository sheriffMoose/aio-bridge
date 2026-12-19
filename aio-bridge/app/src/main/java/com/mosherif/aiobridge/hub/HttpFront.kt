package com.mosherif.aiobridge.hub

/** What the HTTP server sends back: a status and an optional JSON body. */
data class Resp(val status: Int, val json: String? = null)

/**
 * The aio/1 front door, free of HTTP plumbing so it can be tested: only loopback Host headers (blocks DNS rebinding),
 * only `POST /rpc`, and the bearer token turned into the caller's grant.
 */
class HttpFront(private val rpc: RpcHandler, private val tokens: TokenStore) {
    fun respond(method: String, path: String, host: String?, origin: String?, auth: String?, body: String): Resp {
        if (host?.lowercase() !in HOSTS) return Resp(403, """{"error":"forbidden host"}""")
        if (method == "OPTIONS") return Resp(204)
        if (method != "POST" || path != "/rpc") return Resp(404, """{"error":"use POST /rpc (aio/1)"}""")
        val token = auth?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim()
        val grant = tokens.check(token, origin)
        val out = rpc.handle(body, RpcHandler.Caller(grant?.modules, origin))
        return if (out == null) Resp(204) else Resp(200, out)
    }

    private companion object {
        val HOSTS = setOf("127.0.0.1:8770", "localhost:8770")
    }
}
