package com.mosherif.aiobridge.core

import com.mosherif.aiobridge.hub.HttpFront
import com.mosherif.aiobridge.sdk.Rpc
import fi.iki.elonen.NanoHTTPD

/** Localhost HTTP plumbing for [HttpFront]: reads the body and headers, adds CORS. One thread per request (long-polls). */
class BridgeServer(
    private val front: HttpFront,
    host: String = "127.0.0.1",
    port: Int = 8770,
) : NanoHTTPD(host, port) {
    override fun serve(session: IHTTPSession): Response {
        val h = session.headers // NanoHTTPD lower-cases header names
        val length = h["content-length"]?.toIntOrNull() ?: 0
        val r =
            if (length > Rpc.MAX_BYTES) {
                com.mosherif.aiobridge.hub.Resp(413, """{"error":"body over 512 KB"}""")
            } else {
                val body = if (length > 0) String(session.inputStream.readNBytesCompat(length), Charsets.UTF_8) else ""
                front.respond(session.method.name, session.uri, h["host"], h["origin"], h["authorization"], body, session.queryParameterString)
            }
        val res =
            if (r.json == null) newFixedLengthResponse(Code(r.status), null, null, 0)
            else newFixedLengthResponse(Code(r.status), "application/json", r.json)
        res.addHeader("Access-Control-Allow-Origin", "*")
        res.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        res.addHeader("Access-Control-Allow-Headers", "Authorization, Content-Type")
        res.addHeader("Cache-Control", "no-store")
        res.addHeader("Access-Control-Allow-Private-Network", "true") // WebView pages calling 127.0.0.1 (Private Network Access)
        return res
    }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return if (off == n) buf else buf.copyOf(off)
    }

    private class Code(private val code: Int) : Response.IStatus {
        override fun getRequestStatus() = code

        override fun getDescription() = "$code"
    }
}
