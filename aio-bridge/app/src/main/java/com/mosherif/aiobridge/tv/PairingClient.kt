// Ported from tronikos/androidtvremote2 (Apache-2.0), pairing.py PairingProtocol. Modified: Kotlin, blocking I/O.
package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.tv.proto.PoloProto.OuterMessage
import java.security.KeyStore
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

class PairingFailed(message: String) : Exception(message)

/** Pairs with a TV on port 6467: [start] makes the TV show a code, [finish] sends the secret for that code. */
class PairingClient(private val keys: KeyStore) {
    private var socket: SSLSocket? = null

    /** Blocking. After it returns, the TV shows a 6-character code. */
    fun start(host: String) {
        cancel()
        val s = Tls.socket(host, PORT, keys, STEP_TIMEOUT_MS)
        socket = s
        try {
            exchange(s, Messages.pairingRequest(CertStore.NAME)) { it.hasPairingRequestAck() }
            exchange(s, Messages.options()) { it.hasOptions() }
            exchange(s, Messages.configuration()) { it.hasConfigurationAck() }
        } catch (e: Exception) {
            cancel()
            throw e
        }
    }

    /**
     * Blocking. Throws [InvalidCodeException] for a mistyped code without sending anything, so the user can retype;
     * throws [PairingFailed] if the TV rejects it.
     */
    fun finish(code: String) {
        val s = socket ?: throw PairingFailed("Pairing not started")
        val client = keys.getCertificate(CertStore.ALIAS).publicKey as RSAPublicKey
        val server = s.session.peerCertificates[0].publicKey as RSAPublicKey
        val secret = PairingSecret.compute(client, server, code.trim())
        try {
            exchange(s, Messages.secret(secret)) { it.hasSecretAck() }
        } finally {
            cancel()
        }
    }

    fun cancel() {
        socket?.close()
        socket = null
    }

    private fun exchange(s: SSLSocket, msg: OuterMessage, expected: (OuterMessage) -> Boolean) {
        Framing.write(s.outputStream, msg)
        val reply = Framing.read(s.inputStream, OuterMessage.parser())
        if (reply.status != OuterMessage.Status.STATUS_OK || !expected(reply)) {
            throw PairingFailed("TV answered ${reply.status}")
        }
    }

    private companion object {
        const val PORT = 6467
        const val STEP_TIMEOUT_MS = 10_000
    }
}
