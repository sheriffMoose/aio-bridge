package com.mosherif.aiobridge.battery

import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends the Battery Status dashboard widget's data to the relay (`relay/` in this repo), because Even Hub only takes
 * a trusted HTTPS widget URL and AIO Bridge on 127.0.0.1 can't have one. Each paired plugin's copy goes under its
 * token's hash; the widget fetches it with the token. Only changed data is sent.
 */
class WidgetRelay(
    private val hashes: () -> List<String>,
    private val data: () -> String,
    private val send: (hash: String, body: String) -> Boolean = ::put,
) {
    private val sent = HashMap<String, String>() // hash -> last body the relay accepted

    @Synchronized
    fun push() {
        val list = hashes().takeIf { it.isNotEmpty() } ?: return // nothing paired: don't even ask the glasses
        val body = runCatching(data).getOrNull() ?: return
        for (h in list) if (sent[h] != body && send(h, body)) sent[h] = body
    }

    companion object {
        const val URL_BASE = "https://aio-relay.mosherif-labs.workers.dev/w/battery/"

        private fun put(hash: String, body: String): Boolean =
            runCatching {
                val c = URL(URL_BASE + hash).openConnection() as HttpURLConnection
                c.requestMethod = "PUT"
                c.doOutput = true
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                (c.responseCode in 200..299).also { c.disconnect() }
            }.getOrDefault(false)
    }
}
