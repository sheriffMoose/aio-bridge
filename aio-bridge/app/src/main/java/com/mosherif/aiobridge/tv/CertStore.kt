// Ported from tronikos/androidtvremote2 (Apache-2.0), certificate_generator.py. Modified: Kotlin + BouncyCastle.
package com.mosherif.aiobridge.tv

import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.RSAKeyGenParameterSpec
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * A self-signed certificate kept in app-private storage: by default the client certificate the TV remembers after
 * pairing; with [ip], the bridge's own HTTPS certificate for that address.
 */
class CertStore(dir: File, fileName: String = "client.p12", private val name: String = NAME, private val ip: String? = null) {
    private val file = File(dir, fileName)

    fun loadOrCreate(): KeyStore {
        val ks = KeyStore.getInstance("PKCS12")
        if (file.exists()) {
            file.inputStream().use { ks.load(it, PASSWORD) }
            return ks
        }
        ks.load(null, null)
        val keys =
            KeyPairGenerator.getInstance("RSA")
                .apply { initialize(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4)) }
                .generateKeyPair()
        val subject = X500Name("CN=$name")
        val now = System.currentTimeMillis()
        val holder =
            JcaX509v3CertificateBuilder(
                    subject,
                    BigInteger.valueOf(1000),
                    Date(now),
                    Date(now + TEN_YEARS_MS),
                    subject,
                    keys.public,
                )
                .addExtension(Extension.basicConstraints, true, BasicConstraints(0))
                .addExtension(
                    Extension.subjectAlternativeName,
                    false,
                    GeneralNames(listOfNotNull(GeneralName(GeneralName.dNSName, name), ip?.let { GeneralName(GeneralName.iPAddress, it) }).toTypedArray()),
                )
                .build(JcaContentSignerBuilder("SHA256withRSA").build(keys.private))
        val cert = JcaX509CertificateConverter().getCertificate(holder)
        ks.setKeyEntry(ALIAS, keys.private, PASSWORD, arrayOf(cert))
        file.parentFile?.mkdirs()
        file.outputStream().use { ks.store(it, PASSWORD) }
        return ks
    }

    fun clear() {
        file.delete()
    }

    companion object {
        const val ALIAS = "client"
        const val NAME = "AIO Bridge"
        // Only guards the file's format; the file itself sits in app-private storage.
        val PASSWORD = "aiobridge".toCharArray()
        private const val TEN_YEARS_MS = 10L * 365 * 24 * 3600 * 1000
    }
}
