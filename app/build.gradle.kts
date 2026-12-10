import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.github.triplet.play")
}

// Release signing lives in keystore.properties (untracked, next to the
// gitignored release.keystore). Builds without it still work — the release
// build type just stays unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.fancyshark.wpdialer"
    // 37: required by the 2026.08 Compose BOM. targetSdk stays 36 (Play's
    // current requirement) — compileSdk only raises the API surface we
    // compile against, not runtime behavior.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.fancyshark.wpdialer"
        // 33 floor: Android 13 keeps per-app languages, notification
        // permission, and themed icons. Audio routing has a CallAudioState
        // compat path for 33 (CallEndpoint is 34+).
        minSdk = 29
        targetSdk = 36
        versionCode = 13
        versionName = "1.3.2"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Embed native symbol tables in the AAB so Play can symbolicate
            // crashes in the androidx native libs (removes a Console warning).
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystoreProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // R8 smoke-test build: identical to release but debug-signed and
        // side-by-side installable, so testing minification never requires
        // uninstalling the real (data-carrying) app.
        create("releaseTest") {
            initWith(getByName("release"))
            applicationIdSuffix = ".r8test"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    // JVM unit tests cover the pure logic (number identity, backup
    // validation); android.jar stubs return defaults instead of throwing.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    bundle {
        // The in-app language picker needs all locales installed — Play's
        // per-language splits would strip fr/ar from most installs. The
        // whole app is ~3 MB; splitting saves nothing worth the breakage.
        language {
            enableSplit = false
        }
    }
}

// Play publishing: `.\gradlew.bat publishReleaseBundle` builds the signed
// AAB and uploads it to the closed testing track with the release notes in
// src/main/play/release-notes. Key = untracked play-service-account.json
// (service account; NEVER commit). Without the key the tasks stay disabled.
val playKey = rootProject.file("play-service-account.json")
play {
    enabled.set(playKey.exists())
    if (playKey.exists()) serviceAccountCredentials.set(playKey)
    track.set("Dialer 8 - Beta")  // custom closed track (API name)
    defaultToAppBundles.set(true)
    releaseStatus.set(com.github.triplet.gradle.androidpublisher.ReleaseStatus.COMPLETED)
}

// Kotlin 2.x compilerOptions DSL (kotlinOptions was removed in Kotlin 2.4).
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // icons-extended is frozen upstream at 1.7.8 (final release).
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    // Installs the baseline profiles bundled with the Compose libraries so
    // ART pre-compiles the hot paths — faster cold start and first scroll.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.42")
    // Tip jar. Products must exist in Play Console; until then (or on
    // devices without Play) the query returns nothing and the UI hides.
    // 8+ is a Play hard requirement for uploads from Aug 31, 2026; 9.x is
    // Google's current recommendation (needs the Kotlin 2.3+ toolchain).
    implementation("com.android.billingclient:billing-ktx:9.1.0")
    // Billing pulls in a pre-1.3 androidx.fragment transitively, which
    // trips the ActivityResult lint check on release builds — pin current.
    implementation("androidx.fragment:fragment:1.9.1")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Play's in-app rating sheet (data/ReviewPrompt).
    implementation("com.google.android.play:review-ktx:2.0.2")
    // QR codes: zxing core encodes (pure Java); Google code scanner reads (no camera permission).
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    testImplementation("junit:junit:4.13.2")
}
