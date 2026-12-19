plugins {
    id("com.android.library")
}

android {
    namespace = "com.mosherif.aiobridge.sdk"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        aidl = true
    }

    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in JVM unit tests.
    testImplementation("org.json:json:20261213")
}
