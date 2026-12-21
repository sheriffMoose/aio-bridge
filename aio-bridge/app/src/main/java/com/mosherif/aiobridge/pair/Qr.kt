package com.mosherif.aiobridge.pair

import java.net.URLDecoder

/** Parses `aiobridge:pair?app=..&url=..&token=..&host=..` from a PC's /pair page. */
object Qr {
    private const val PREFIX = "aiobridge:pair?"
    private val bad = Check.No(400, "not a pairing code")

    fun parse(text: String, expectedApp: String): Check {
        if (!text.startsWith(PREFIX)) return bad
        val q = try {
            text.removePrefix(PREFIX).split("&").associate {
                val (k, v) = (it + "=").split("=", limit = 3)
                k to URLDecoder.decode(v, "UTF-8")
            }
        } catch (e: Exception) { return bad }
        val app = q["app"]
        val url = q["url"]
        val token = q["token"]
        if (app !in setOf("pc", "agent") || Offers.urlIp(url)?.let(Offers::canonicalIp) != true || !Offers.tokenOk(token)) return bad
        if (app != expectedApp) return Check.No(409, "code for $app")
        return Check.Ok(Offer(app!!, url!!, token!!, Offers.cleanHost(q["host"])))
    }
}
