package com.mosherif.aiobridge.pair

import com.mosherif.aiobridge.hub.KeyValue

/** Saved pairing per panel (`pc`, `agent`) plus the found list. Offers never switch a panel; only [pair] does. */
class PairStore(
    private val kv: (app: String) -> KeyValue,
    val found: FoundList,
    private val switch: (app: String, on: Boolean) -> Unit,
    private val changed: (app: String) -> Unit,
) {
    fun saved(app: String): Saved? {
        val s = kv(app)
        val url = s.get("url")
        return if (url.isNullOrBlank() || s.get("token").isNullOrBlank()) null else Saved(url, s.get("token")!!, s.get("paired_host"))
    }

    /** 200: the paired PC (url/token refreshed, on/off untouched). 202: held in the found list. */
    fun handle(offer: Offer): Int {
        if (!Pairing.samePc(saved(offer.app), offer)) {
            found.put(offer)
            return 202
        }
        if (write(offer)) changed(offer.app)
        return 200
    }

    fun pair(offer: Offer) {
        write(offer)
        kv(offer.app).put("paired_host", offer.host.ifEmpty { "your PC" })
        found.remove(offer.app, offer.url)
        changed(offer.app)
        switch(offer.app, true)
    }

    fun forget(app: String) {
        val s = kv(app)
        listOf("url", "token", "paired_host").forEach { s.put(it, null) }
        if (app == "agent") switch(app, false)
    }

    /** True when url or token differed. */
    private fun write(offer: Offer): Boolean {
        val s = kv(offer.app)
        var diff = false
        for ((k, v) in listOf("url" to offer.url, "token" to offer.token)) if (s.get(k) != v) { s.put(k, v); diff = true }
        return diff
    }
}
