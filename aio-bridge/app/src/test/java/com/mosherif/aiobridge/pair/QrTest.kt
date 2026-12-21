package com.mosherif.aiobridge.pair

import java.net.URLEncoder
import org.junit.Assert.assertEquals
import org.junit.Test

class QrTest {
    private val token = "a".repeat(64)

    private fun code(app: String = "pc", url: String = "http://100.84.78.41:18795", token: String = this.token, host: String = "PC") =
        "aiobridge:pair?app=$app&url=${URLEncoder.encode(url, "UTF-8")}&token=${URLEncoder.encode(token, "UTF-8")}&host=${URLEncoder.encode(host, "UTF-8")}"

    private fun no(text: String, status: Int, error: String) = assertEquals(Check.No(status, error), Qr.parse(text, "pc"))

    @Test
    fun goodPcCode() =
        assertEquals(Check.Ok(Offer("pc", "http://100.84.78.41:18795", token, "PC")), Qr.parse(code(), "pc"))

    @Test
    fun lanUrlIsAccepted() =
        assertEquals(Check.Ok(Offer("pc", "http://192.168.1.20:18795", token, "PC")), Qr.parse(code(url = "http://192.168.1.20:18795"), "pc"))

    @Test
    fun otherPanelsCode() = no(code(app = "agent"), 409, "code for agent")

    @Test
    fun notOurCodes() {
        no("https://example.com", 400, "not a pairing code")
        no("WIFI:S:x;;", 400, "not a pairing code")
        no(code(url = "http://example.com:18795"), 400, "not a pairing code")
        no(code(url = "http://300.1.1.1:18795"), 400, "not a pairing code")
        no(code(url = "http://100.84.78.41:0"), 400, "not a pairing code")
        no(code(token = "a".repeat(15)), 400, "not a pairing code")
        no(code(token = "$token "), 400, "not a pairing code")
        no(code(app = "tv"), 400, "not a pairing code")
    }

    @Test
    fun hostIsCleanedAndCapped() {
        assertEquals("a".repeat(64), ((Qr.parse(code(host = "a".repeat(100)), "pc")) as Check.Ok).offer.host)
        assertEquals("ab", ((Qr.parse(code(host = "a\nb"), "pc")) as Check.Ok).offer.host)
    }

    @Test
    fun missingHostIsEmpty() {
        val t = code().substringBeforeLast("&host=")
        assertEquals("", (Qr.parse(t, "pc") as Check.Ok).offer.host)
    }
}
