import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.subtube.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.subtube.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 11
        versionName = "1.9"
        // Phones only: keeps the on-device text reader (for subscription screenshots) small.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // The signing key stays out of git. Put subtube.jks next to this file and a keystore.properties
    // (storePassword, keyAlias, keyPassword) in the project root; without them the debug key is used.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val ownKey = file("subtube.jks").exists() && keystoreProps.getProperty("storePassword") != null
    signingConfigs {
        if (ownKey) create("subtube") {
            storeFile = file("subtube.jks")
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
            // Sign with every scheme so the APK installs on any Android version and vendor installer.
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }
    buildTypes {
        val signing = signingConfigs.getByName(if (ownKey) "subtube" else "debug")
        debug { signingConfig = signing }
        release {
            isMinifyEnabled = false
            signingConfig = signing
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxParallelForks = 2
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.pierfrancescosoffritti.androidyoutubeplayer:core:13.1.0")
    // Reads channel names from subscription screenshots, on the phone, with no account or upload.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Reads Hindi channel names in screenshots.
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    // Reaches the audio tracks, quality and captions of YouTube's embedded player.
    implementation("androidx.webkit:webkit:1.12.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
