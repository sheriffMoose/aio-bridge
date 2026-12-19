// Ported from tronikos/androidtvremote2 (Apache-2.0), pairing.py async_finish_pairing. Modified: Kotlin port.
package com.mosherif.aiobridge.tv

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

class InvalidCodeException(message: String) : Exception(message)

/** The pairing secret the TV expects for the 6-hex-char code it shows on screen. */
object PairingSecret {
    fun compute(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray {
        if (code.length != 6 || !code.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            throw InvalidCodeException("Code must be 6 hex characters")
        }
        val sha = MessageDigest.getInstance("SHA-256")
        for (n in listOf(client.modulus, client.publicExponent, server.modulus, server.publicExponent)) {
            sha.update(minimalBytes(n))
        }
        sha.update(code.substring(2).chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        val digest = sha.digest()
        // The first code byte is a checksum of the digest: lets us reject a typo before talking to the TV.
        if ((digest[0].toInt() and 0xFF) != code.substring(0, 2).toInt(16)) {
            throw InvalidCodeException("Code doesn't match")
        }
        return digest
    }
}

/** Unsigned big-endian bytes with no leading zero (BigInteger.toByteArray adds a sign byte). */
fun minimalBytes(x: BigInteger): ByteArray {
    val b = x.toByteArray()
    return if (b.size > 1 && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
}
