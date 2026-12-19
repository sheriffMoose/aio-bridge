package com.mosherif.aiobridge.tv

import java.math.BigInteger
import java.security.KeyFactory
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingSecretTest {
    // Vector computed independently in Python with androidtvremote2's formula (see plan, Task 4 Step 1).
    private val v = JSONObject(javaClass.getResource("/pairing-vector.json")!!.readText())

    private fun key(mod: String, exp: Int) =
        KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(BigInteger(mod, 16), BigInteger.valueOf(exp.toLong()))) as RSAPublicKey

    private val client = key(v.getString("clientModulus"), v.getInt("clientExponent"))
    private val server = key(v.getString("serverModulus"), v.getInt("serverExponent"))

    @Test
    fun vectorMatches() {
        val digest = PairingSecret.compute(client, server, v.getString("code"))
        assertEquals(v.getString("digest"), digest.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun lowercaseCodeAccepted() {
        val digest = PairingSecret.compute(client, server, v.getString("code").lowercase())
        assertEquals(v.getString("digest"), digest.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun wrongCodeRejected() {
        val code = v.getString("code")
        val otherFirstByte = "%02X".format((code.substring(0, 2).toInt(16) + 1) % 256)
        assertThrows(InvalidCodeException::class.java) {
            PairingSecret.compute(client, server, otherFirstByte + code.substring(2))
        }
    }

    @Test
    fun badFormatRejected() {
        for (bad in listOf("12345", "GGGGGG", "1234567", "")) {
            assertThrows(InvalidCodeException::class.java) { PairingSecret.compute(client, server, bad) }
        }
    }

    @Test
    fun minimalBytesStripsSign() {
        assertArrayEquals(byteArrayOf(0x80.toByte()), minimalBytes(BigInteger("80", 16)))
        assertArrayEquals(byteArrayOf(1, 0, 1), minimalBytes(BigInteger.valueOf(65537)))
    }
}
