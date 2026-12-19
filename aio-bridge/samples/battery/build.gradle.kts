plugins {
    id("com.android.application")
}

android {
    namespace = "com.mosherif.aiobridge.samples.battery"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mosherif.aiobridge.samples.battery"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation(project(":sdk"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
