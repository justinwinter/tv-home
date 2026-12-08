plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.jw.tvhome"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.jw.tvhome"
        minSdk = 31
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
        ndk {
            // The TV runs 32-bit apps only (every installed app reports primaryCpuAbi=armeabi-v7a).
            // Add "arm64-v8a" here if an install ever fails with INSTALL_FAILED_NO_MATCHING_ABIS.
            abiFilters += listOf("armeabi-v7a")
        }
    }

    // Debug and release both use Android's standard debug key (made on your computer the first time you build,
    // in ~/.android/debug.keystore). Build and install from the same computer each time and updates install
    // over the old app, keeping your settings. A different computer has a different key: uninstall first.

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        // What the TV runs. A debuggable build runs interpreted on the TV's 32-bit CPU: opening the drawer
        // took 357 ms and going back to the row 140 ms (bench 05). Same key as debug, so `adb install -r`
        // updates in place and keeps the voice model, favorites and the Home role. Not minified: sherpa-onnx
        // reaches Java classes and fields by name over JNI. Install with scripts/install-tv.sh: it also
        // compiles the app ahead of time with the Compose baseline profiles this build carries.
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            isDebuggable = false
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
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // On-device speech to text (k2-fsa/sherpa-onnx v2.0.3, Apache-2.0). Not on Maven: fetched by
    // scripts/fetch-voice.sh into app/libs (git-ignored) and checked against its SHA-256.
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM tests (Android's copy is a stub off-device).
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // The screensaver test bakes a real bitmap, so it needs Android's graphics (native mode).
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// Try the phone picker on the Mac (see scripts/art-server-dev.sh): the real server and page on 127.0.0.1:8765.
val artServerDevRuntime = configurations.detachedConfiguration(dependencies.create("org.jetbrains.kotlin:kotlin-stdlib:2.0.21"))

tasks.register<JavaExec>("artServerDev") {
    group = "verification"
    description = "Serves the art picker page on http://127.0.0.1:8765 against a temp folder (Mac only)."
    dependsOn("compileDebugKotlin", "compileDebugUnitTestKotlin")
    classpath = files(
        layout.buildDirectory.dir("tmp/kotlin-classes/debug"),
        layout.buildDirectory.dir("tmp/kotlin-classes/debugUnitTest"),
        artServerDevRuntime,
    )
    mainClass.set("dev.jw.tvhome.art.ArtServerDevKt")
    args(rootProject.projectDir.absolutePath)
}
