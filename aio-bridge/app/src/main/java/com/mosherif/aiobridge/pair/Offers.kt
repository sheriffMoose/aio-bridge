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

    fun check(sourceIp: String, body: String): Check {
        if (!inTailnet(sourceIp)) return Check.No(403, "not your device")
        val o = try { JSONObject(body) } catch (e: Exception) { return Check.No(400, "bad body") }
        val app = o.opt("app") as? String
        val url = o.opt("url") as? String
        val token = o.opt("token") as? String
        val m = url?.let { URL.matchEntire(it) }
        val port = m?.groupValues?.get(2)?.toInt() ?: 0
        val tokenOk = token != null && token.length in 16..256 && token == token.trim() && token.all { it in ' '..'~' }
        if (app !in setOf("pc", "agent") || m == null || port !in 1..65535 || !tokenOk) return Check.No(400, "bad body")
        if (m.groupValues[1] != sourceIp) return Check.No(403, "not your device")
        val host = ((o.opt("host") as? String) ?: "").filterNot { it.isISOControl() }.take(64)
        return Check.Ok(Offer(app!!, url, token!!, host))
    }
}
