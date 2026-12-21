package com.mosherif.aiobridge.smartthings

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.io.IOException

/**
 * The SmartThings sign-in's landing page: SmartThings sends the browser back to `http://localhost:61973/finish?code=…`
 * (the only redirect its CLI client accepts), so this phone listens there while a sign-in is open, then stops.
 */
object StLogin {
    private const val MAX_OPEN_MS = 10 * 60_000L
    private var server: NanoHTTPD? = null

    /** Called after a sign-in finishes (true) or fails (false), on NanoHTTPD's thread. */
    @Volatile var onDone: ((Boolean) -> Unit)? = null

    /** Starts listening and returns the URL to open in the browser. */
    @Synchronized
    fun start(c: Context): String {
        val auth = StAuth.get(c)
        stop()
        val s =
            object : NanoHTTPD("127.0.0.1", StAuth.PORT) {
                @Volatile private var answered: Boolean? = null

                @Synchronized
                override fun serve(session: IHTTPSession): Response {
                    if (session.uri != "/finish") return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                    answered?.let { return newFixedLengthResponse(Response.Status.OK, "text/html", page(it)) } // a reload or prefetch
                    val code = session.parameters["code"]?.firstOrNull()
                    val ok =
                        code != null &&
                            try {
                                auth.finish(code, session.parameters["state"]?.firstOrNull())
                                true
                            } catch (e: IOException) {
                                Log.w("StLogin", "sign-in failed: ${e.message}")
                                false
                            }
                    answered = ok
                    stopLater(this, 1_000) // after this answer has gone out
                    onDone?.invoke(ok)
                    return newFixedLengthResponse(Response.Status.OK, "text/html", page(ok))
                }
            }
        s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
        server = s
        stopLater(s, MAX_OPEN_MS)
        return auth.authorizeUrl()
    }

    private fun stopLater(s: NanoHTTPD, ms: Long) =
        Thread {
            Thread.sleep(ms)
            synchronized(this) { if (server === s) stop() }
        }.start()

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
    }

    private fun page(ok: Boolean): String {
        val text = if (ok) "Signed in to SmartThings. Go back to AIO Bridge." else "SmartThings sign-in didn't work. Go back to AIO Bridge and try again."
        return """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"><title>AIO Bridge</title></head>""" +
            """<body style="font:18px system-ui,sans-serif;background:#262626;color:#ececec;padding:32px">$text</body></html>"""
    }
}
