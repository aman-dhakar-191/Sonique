plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release workflow supplies -PappVersionName from the vX.Y.Z tag.
// Pack versionCode so Android always sees a monotonically increasing integer.
val appVersionName = (findProperty("appVersionName") as String?)?.removePrefix("v") ?: "0.1.0"
val versionParts = appVersionName.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
val (majorVersion, minorVersion, patchVersion) = (versionParts + List(3) { 0 }).take(3)
val appVersionCode = majorVersion * 10_000 + minorVersion * 100 + patchVersion
val signingKeystore = System.getenv("SIGNING_KEYSTORE_PATH")

android {
    namespace = "io.github.amandhakar.sonique"
    // InnerTubeX 0.14 and OkHttp 5.5 need compileSdk 37 or newer.
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.amandhakar.sonique"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingKeystore != null) {
            create("release") {
                storeFile = file(signingKeystore)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            // R8 is off for now: Ktor, kotlinx.serialization and the YouTube extractor rely on
            // reflection and generated serializers. Turn it on with keep rules once playback is proven.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
        debug { applicationIdSuffix = ".debug" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/INDEX.LIST",
            "/META-INF/io.netty.versions.properties",
            "/META-INF/DEPENDENCIES",
        )
    }
}

dependencies {
    // YouTube Music: search, up-next queues and playable stream URLs (GPL-3.0, used by Metrolist).
    implementation("com.github.MetrolistGroup.innertubex:innertubex:v0.14.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Player: ExoPlayer in a MediaSessionService, with notification and lock-screen controls.
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    // Cutting and fading clips.
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("com.google.guava:guava:33.3.1-android")

    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // AI agents (Settings > AI agents, off by default)
    implementation("aman-dhakar-191:agent-tools-sdk:0.17.0@aar")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
