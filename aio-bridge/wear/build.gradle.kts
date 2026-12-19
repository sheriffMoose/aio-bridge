plugins {
    id("com.android.application")
}

android {
    namespace = "com.mosherif.aiobridge.wear"
    compileSdk = 36

    defaultConfig {
        // The Wear OS Data Layer only links apps with the same package name and signing key as the phone app.
        applicationId = "com.mosherif.aiobridge"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
}
