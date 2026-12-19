plugins {
    id("com.android.application")
}

android {
    namespace = "com.mosherif.aiobridge"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mosherif.aiobridge"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    // BouncyCastle jars each ship the same license/version files.
    packaging {
        resources.excludes += listOf("META-INF/LICENSE.md", "META-INF/NOTICE.md", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")

    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in JVM unit tests.
    testImplementation("org.json:json:20261213")
}
