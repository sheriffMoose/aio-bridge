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
        val p = ip.split(".")
        if (p.size != 4) return false
        val n = p.map { it.toIntOrNull() ?: return false }
        return n[0] == 100 && n[1] in 64..127
    }

    fun check(sourceIp: String, body: String): Check {
        if (!inTailnet(sourceIp)) return No(403, "not your device")
        val o = try { JSONObject(body) } catch (e: Exception) { return No(400, "bad body") }
        val app = o.optString("app")
        val url = o.optString("url")
        val token = o.optString("token")
        val m = URL.matchEntire(url)
        val port = m?.groupValues?.get(2)?.toInt() ?: 0
        if (app !in setOf("pc", "agent") || m == null || port !in 1..65535 || token.length !in 16..256 || token.any { it !in ' '..'~' }) {
            return No(400, "bad body")
        }
        if (m.groupValues[1] != sourceIp) return No(403, "not your device")
        return Check.Ok(Offer(app, url, token, o.optString("host")))
    }

    private fun No(status: Int, error: String) = Check.No(status, error)
}
