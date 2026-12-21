package com.mosherif.aiobridge.pair

data class Saved(val url: String, val token: String, val pairedHost: String?)

object Pairing {
    /** Same PC: same url, or (when a paired host is known) same host name AND token, so a name alone cannot take over. */
    fun samePc(saved: Saved?, offer: Offer): Boolean =
        saved != null && (saved.url == offer.url || (saved.pairedHost != null && saved.pairedHost == offer.host && saved.token == offer.token))
}

/** PCs that offered but are not paired, per panel, in memory. Expiry is applied in [list]; no timer. */
class FoundList(private val now: () -> Long = System::currentTimeMillis) {
    private class Entry(val offer: Offer, val seenAt: Long)

    private val entries = LinkedHashMap<String, Entry>() // key: "<app>|<url>"
    var onChange: (() -> Unit)? = null

    fun put(offer: Offer) {
        var expired = false
        val changed = synchronized(this) {
            expired = sweep()
            val key = "${offer.app}|${offer.url}"
            val known = entries.put(key, Entry(offer, now()))
            known?.offer != offer
        }
        if (changed || expired) onChange?.invoke()
    }

    fun list(app: String): List<Offer> {
        var expired = false
        val result = synchronized(this) {
            expired = sweep()
            entries.values.filter { it.offer.app == app }.map { it.offer }
        }
        if (expired) onChange?.invoke()
        return result
    }

    fun remove(app: String, url: String) {
        val removed = synchronized(this) { entries.remove("$app|$url") != null }
        if (removed) onChange?.invoke()
    }

    private fun sweep(): Boolean {
        val cutoff = now() - TTL_MS
        return entries.values.removeAll { it.seenAt < cutoff }
    }

    private companion object {
        const val TTL_MS = 180_000L
    }
}
