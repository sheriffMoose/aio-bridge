package com.mosherif.aiobridge.sdk

import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** Signing-certificate fingerprints, used by modules to recognise the real hub and by the hub to key approvals. */
object Signing {
    const val HUB_PACKAGE = "com.mosherif.aiobridge"

    /**
     * SHA-256 of the AIO Bridge builds a module will answer.
     * shortcut: only the developer's debug key is pinned; add the release certificate when a release keystore exists.
     */
    val HUB_CERTS = setOf("d1d32e6c430b01f5f7cf2ba7c802e550f04b51b7957f98339b4ddaa305bbf80c")

    @Suppress("DEPRECATION")
    fun certSha256(pm: PackageManager, pkg: String): Set<String> {
        val sigs =
            if (Build.VERSION.SDK_INT >= 28) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return emptySet()
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            } else {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
            } ?: return emptySet()
        return sigs.map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }
}
