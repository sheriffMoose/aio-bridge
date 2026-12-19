package com.mosherif.aiobridge.core

import fi.iki.elonen.NanoHTTPD

/** Localhost HTTP front door: CORS for the plugin WebView, then hands every request to the [Router]. */
class BridgeServer(
    private val router: Router,
    host: String = "127.0.0.1",
    port: Int = 8770,
) : NanoHTTPD(host, port) {
    override fun serve(session: IHTTPSession): Response {
        val res =
            if (session.method == Method.OPTIONS) {
                newFixedLengthResponse(Code(204), null, null, 0).apply {
                    addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
                    addHeader("Access-Control-Allow-Headers", "Authorization")
                }
            } else {
                val r = router.route(session.method.name, session.uri)
                if (r.json == null) {
                    newFixedLengthResponse(Code(r.status), null, null, 0)
                } else {
                    newFixedLengthResponse(Code(r.status), "application/json", r.json)
                }
            }
        res.addHeader("Access-Control-Allow-Origin", "*")
        res.addHeader("Cache-Control", "no-store")
        return res
    }

    private class Code(private val code: Int) : Response.IStatus {
        override fun getRequestStatus() = code

        override fun getDescription() = "$code"
    }
}
