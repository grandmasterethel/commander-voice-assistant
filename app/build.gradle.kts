plugins {
    id("com.android.application")
}

android {
    namespace = "app.errand"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.errand"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        // Modern phones (Pixel included) are arm64; keeps the APK small.
        ndk { abiFilters += "arm64-v8a" }
    }

    // "full" is the normal app. "offline" has no INTERNET permission at all, so Android itself guarantees
    // that Errand never goes online. It installs alongside the full app as "Errand Offline".
    flavorDimensions += "network"
    productFlavors {
        create("full") {
            dimension = "network"
            buildConfigField("boolean", "OFFLINE", "false")
        }
        create("offline") {
            dimension = "network"
            applicationIdSuffix = ".offline"
            versionNameSuffix = "-offline"
            buildConfigField("boolean", "OFFLINE", "true")
        }
    }
    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Sideloaded personal build: sign release with the debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("com.alphacephei:vosk-android:0.3.75") {
        exclude(group = "net.java.dev.jna")
    }
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    testImplementation("junit:junit:4.13.2")
}
