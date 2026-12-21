package com.mosherif.aiobridge.pair

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfferServerTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    @Test
    fun `tailnetAddress ignores non-VPN networks`() {
        assertEquals("100.118.44.69", tailnetAddress(listOf(false to listOf(ip("100.70.1.2")), true to listOf(ip("fd7a::1"), ip("100.118.44.69"))))?.hostAddress)
        assertNull(tailnetAddress(listOf(false to listOf(ip("100.70.1.2")))))
        assertNull(tailnetAddress(listOf(true to listOf(ip("10.0.0.2")))))
    }
}
