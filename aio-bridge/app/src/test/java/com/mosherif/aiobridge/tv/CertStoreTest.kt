package com.mosherif.aiobridge.tv

import java.nio.file.Files
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CertStoreTest {
    private val dir = Files.createTempDirectory("certs").toFile()

    private fun cert(store: CertStore) = store.loadOrCreate().getCertificate("client") as X509Certificate

    @Test
    fun persists() {
        assertEquals(cert(CertStore(dir)), cert(CertStore(dir)))
    }

    @Test
    fun clearMakesANewOne() {
        val first = cert(CertStore(dir))
        CertStore(dir).clear()
        assertNotEquals(first, cert(CertStore(dir)))
    }

    @Test
    fun matchesProtocolRequirements() {
        val ks = CertStore(dir).loadOrCreate()
        val c = ks.getCertificate("client") as X509Certificate
        val pub = c.publicKey as RSAPublicKey
        assertEquals(2048, pub.modulus.bitLength())
        assertEquals(65537, pub.publicExponent.toInt())
        assertEquals("CN=AIO Bridge", c.subjectX500Principal.name)
        assertEquals("SHA256withRSA", c.sigAlgName)
        assertNotNull(ks.getKey(CertStore.ALIAS, CertStore.PASSWORD))
    }
}
