package com.mosherif.aiobridge.pair

import org.json.JSONObject

data class Offer(val app: String, val url: String, val token: String, val host: String)

sealed interface Check {
    data class Ok(val offer: Offer) : Check

    data class No(val status: Int, val error: String) : Check
}

/** Validates an offer from a PC app: source in the tailnet, well-formed body, url host == source. */
object Offers {
    private val URL = Regex("""http://(\d{1,3}(?:\.\d{1,3}){3}):(\d{1,5})""")

    fun inTailnet(ip: String): Boolean {
        val octets = ip.split(".").map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return false }
        // Canonical form only: rejects "100.064.0.1", "+100.+64.0.0".
        return octets.size == 4 && octets.joinToString(".") == ip && octets[0] == 100 && octets[1] in 64..127
    }

    /** The IPv4 text of a well-formed `http://a.b.c.d:port` url (port 1-65535), else null. */
    internal fun urlIp(url: String?): String? {
        val m = url?.let { URL.matchEntire(it) } ?: return null
        return m.groupValues[1].takeIf { m.groupValues[2].toInt() in 1..65535 }
    }

    /** Dotted-quad IPv4 with octets 0-255 and no leading zeros or signs. */
    internal fun canonicalIp(ip: String): Boolean {
        val octets = ip.split(".").map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return false }
        return octets.size == 4 && octets.joinToString(".") == ip
    }

    internal fun tokenOk(token: String?) =
        token != null && token.length in 16..256 && token == token.trim() && token.all { it in ' '..'~' }

    internal fun cleanHost(host: String?) = (host ?: "").filterNot { it.isISOControl() }.take(64)

    fun check(sourceIp: String, body: String): Check {
        if (!inTailnet(sourceIp)) return Check.No(403, "not your device")
        val o = try { JSONObject(body) } catch (e: Exception) { return Check.No(400, "bad body") }
        val app = o.opt("app") as? String
        val url = o.opt("url") as? String
        val token = o.opt("token") as? String
        val urlIp = urlIp(url)
        if (app !in setOf("pc", "agent") || urlIp == null || !tokenOk(token)) return Check.No(400, "bad body")
        if (urlIp != sourceIp) return Check.No(403, "not your device")
        return Check.Ok(Offer(app!!, url!!, token!!, cleanHost(o.opt("host") as? String)))
    }
}
