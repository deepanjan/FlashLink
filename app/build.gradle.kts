import java.util.Base64
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/**
 * The values that are kept out of this source tree.
 *
 * The address of the relay and the key that opens it are not part of the
 * repository. A build reads them from the build machine, so a copy of this
 * source never names the server and never carries the key. They can come from
 * a Gradle property, an environment variable, or the untracked
 * local.properties file:
 *
 *   flashlink.relay.host=relay.example.com
 *   flashlink.relay.key=<base64 of 32 random bytes>
 *
 * A build without them talks over the local network only, which is the safe
 * answer for anybody who builds this source themselves.
 */
val localBuildProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun buildValue(name: String, environment: String): String =
    providers.gradleProperty(name).orNull
        ?: providers.environmentVariable(environment).orNull
        ?: localBuildProperties.getProperty(name)
        ?: ""

val relayHost = buildValue("flashlink.relay.host", "FLASHLINK_RELAY_HOST").trim()
val relayKey = buildValue("flashlink.relay.key", "FLASHLINK_RELAY_KEY").trim()

/**
 * The private key that signs the release build.
 *
 * The key is not part of the repository. A build that does not find it falls
 * back to the debug key, so the source can always be built and nobody is
 * handed a signing key by accident.
 */
val signingStoreFile = buildValue("flashlink.signing.storeFile", "FLASHLINK_SIGNING_STORE_FILE")
    .trim()
val signingStorePassword =
    buildValue("flashlink.signing.storePassword", "FLASHLINK_SIGNING_STORE_PASSWORD")
val signingKeyAlias = buildValue("flashlink.signing.keyAlias", "FLASHLINK_SIGNING_KEY_ALIAS").trim()
val signingKeyPassword =
    buildValue("flashlink.signing.keyPassword", "FLASHLINK_SIGNING_KEY_PASSWORD")
val hasReleaseKey = signingStoreFile.isNotBlank() &&
    signingStorePassword.isNotBlank() &&
    signingKeyAlias.isNotBlank()

// The host travels through the app in an encoded form, so it does not sit in
// the package as readable text.
val relayHostEncoded = if (relayHost.isBlank()) {
    ""
} else {
    Base64.getEncoder().encodeToString(relayHost.toByteArray(Charsets.UTF_8))
}

android {
    namespace = "com.flashlink.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.flashlink.app"
        minSdk = 26
        targetSdk = 35
        // Version 0 was the first build that friends received.
        // Version 1 (v1.0.0) was the Naruto village theme.
        // Version 2 (v1.1.0) was the Black Spider theme, which was withdrawn
        // because its widget did not lay out correctly.
        // Version 3 (v1.2.0) is the Naruto theme with a working camera scanner.
        // Version 4 (v1.3.0) seals everything the app keeps on the phone and
        // signs the build with a private key.
        versionCode = 5
        versionName = "1.3.0"
        // Shown in Settings, so the installed update is easy to recognise.
        buildConfigField("String", "VersionLabel", "\"1.3\"")
        // The relay address and its key come from the build machine and are
        // not part of this repository.
        buildConfigField("String", "RelayHostEncoded", "\"$relayHostEncoded\"")
        buildConfigField("String", "RelayKey", "\"$relayKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // The release build is signed with the private key of the build
            // machine. Without that key the debug key is used, so the source
            // stays buildable for anybody who downloads it.
            signingConfig = if (hasReleaseKey) {
                signingConfigs.create("release") {
                    storeFile = file(signingStoreFile)
                    storePassword = signingStorePassword
                    keyAlias = signingKeyAlias
                    keyPassword = signingKeyPassword
                }
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // OkHttp only loads the public suffix list when it parses cookies. FlashLink
        // never uses cookies, so the list is dead weight in the APK.
        resources.excludes += "okhttp3/internal/publicsuffix/publicsuffixes.gz"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")

    val cameraXVersion = "1.4.1"
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")

    // Compose tooling is only needed for live previews in Android Studio. The project
    // has no @Preview composables, so it is left out to keep the debug APK small.
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
