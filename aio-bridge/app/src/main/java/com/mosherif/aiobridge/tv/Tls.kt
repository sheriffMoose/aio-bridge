// Ported from tronikos/androidtvremote2 (Apache-2.0), androidtv_remote.py _load_cert_chain. Modified: Kotlin/JSSE.
package com.mosherif.aiobridge.tv

import android.annotation.SuppressLint
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

object Tls {
    /**
     * TLS to the TV with our client certificate. The TV's certificate is self-signed and is not checked: the
     * protocol's trust comes from the pairing code, which mixes both certificates' keys.
     */
    fun socket(host: String, port: Int, keys: KeyStore, timeoutMs: Int = 5000): SSLSocket {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keys, CertStore.PASSWORD)
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, arrayOf(TrustAll), null) }
        val s = ctx.socketFactory.createSocket() as SSLSocket
        try {
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = timeoutMs
            s.startHandshake() // surface certificate rejection here, as "not paired"
        } catch (e: Exception) {
            s.close()
            throw e
        }
        return s
    }

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private object TrustAll : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
