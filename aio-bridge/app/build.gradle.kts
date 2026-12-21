plugins {
    id("com.android.application")
    id("com.google.protobuf")
}

android {
    namespace = "com.mosherif.aiobridge"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mosherif.aiobridge"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.0.3"
    }

    buildFeatures {
        buildConfig = true
    }

    // android.util.Log is a stub in JVM unit tests.
    testOptions.unitTests.isReturnDefaultValues = true
    testOptions.unitTests.isIncludeAndroidResources = true

    // BouncyCastle jars each ship the same license/version files.
    packaging {
        resources.excludes += listOf("META-INF/LICENSE.md", "META-INF/NOTICE.md", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    implementation(project(":sdk"))
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.android.gms:play-services-wearable:20.0.1") // the watch app's battery (Data Layer)
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")
    implementation("com.google.protobuf:protobuf-javalite:4.37.1")

    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in JVM unit tests.
    testImplementation("org.json:json:20261213")
    // Real android.graphics in JVM tests: PC Stats widget images (store screenshots come from them).
    testImplementation("org.robolectric:robolectric:4.16")
}

protobuf {
    protoc { artifact = "com.google.protobuf:protoc:4.37.1" }
    generateProtoTasks {
        all().configureEach {
            builtins { create("java") { option("lite") } }
        }
    }
}
