package com.mosherif.aiobridge.pair

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OffersTest {
    private val src = "100.84.78.41"
    private val token = "a".repeat(64)

    private fun body(app: String = "pc", url: String = "http://$src:18795", token: String = this.token, host: String? = "PC") =
        org.json.JSONObject().put("app", app).put("url", url).put("token", token).apply { if (host != null) put("host", host) }.toString()

    private fun status(r: Check) = (r as Check.No).status

    @Test
    fun acceptsAGoodOffer() {
        assertEquals(Check.Ok(Offer("pc", "http://$src:18795", token, "PC")), Offers.check(src, body()))
        assertEquals("", ((Offers.check(src, body(host = null))) as Check.Ok).offer.host)
    }

    @Test
    fun urlHostMustEqualTheSource() {
        assertEquals(403, status(Offers.check(src, body(url = "http://100.84.78.42:18795"))))
    }

    @Test
    fun sourceOutsideTheTailnet() {
        for (ip in listOf("192.168.1.5", "100.128.0.1", "100.63.255.255")) {
            assertEquals(403, status(Offers.check(ip, body(url = "http://$ip:18795"))))
        }
        assertTrue(Offers.inTailnet("100.64.0.0") && Offers.inTailnet("100.127.255.255"))
        assertFalse(Offers.inTailnet("not an ip"))
    }

    @Test
    fun badBody() {
        val bad =
            listOf(
                "not json",
                body(app = "tv"),
                body(url = "https://$src:18795"),
                body(url = "http://host:1"),
                body(url = "http://$src"),
                body(url = "http://$src:0"),
                body(url = "http://$src:70000"),
                body(token = "a".repeat(15)),
                body(token = "a".repeat(257)),
                body(token = "a".repeat(15) + "\n"),
            )
        for (b in bad) assertEquals(b, 400, status(Offers.check(src, b)))
    }
}
