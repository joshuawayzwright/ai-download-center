plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing is read from environment variables or ~/.gradle/gradle.properties.
// Never commit a keystore or its passwords. With no keystore configured,
// bundleRelease produces an unsigned bundle for verification only.
fun signingValue(name: String): String? =
    (System.getenv(name) ?: providers.gradleProperty(name).orNull)?.takeIf { it.isNotBlank() }

val uploadStore = signingValue("SOLO_UPLOAD_STORE_FILE")

android {
    namespace = "au.com.thesoloserviceprovider.solo"
    compileSdk = 36

    defaultConfig {
        applicationId = "au.com.thesoloserviceprovider.solo"
        minSdk = 26
        targetSdk = 36
        versionCode = (signingValue("SOLO_VERSION_CODE") ?: "12").toInt()
        versionName = "1.8.0"
        // Shared SOLO API (docs/SOLO-SHARED-API-CONTRACT.md). Override with
        // -PSOLO_API_URL=https://... for testing; it must be HTTPS.
        val apiUrl = signingValue("SOLO_API_URL") ?: "https://thesoloserviceprovider.com.au/api/solo-chat"
        require(apiUrl.startsWith("https://")) { "SOLO_API_URL must use HTTPS" }
        buildConfigField("String", "SOLO_API_URL", "\"$apiUrl\"")
        // Photo and file attachments: OFF. The SOLO server doesn't accept attachments yet and
        // reading photos needs a paid vision model. -PSOLO_ATTACHMENTS=true turns the UI on in a
        // local debug build only (release always forces it off, below).
        val attachments = signingValue("SOLO_ATTACHMENTS") == "true"
        buildConfigField("boolean", "ATTACHMENTS_ENABLED", attachments.toString())
    }

    signingConfigs {
        if (uploadStore != null) {
            create("upload") {
                storeFile = file(uploadStore)
                storePassword = signingValue("SOLO_UPLOAD_STORE_PASSWORD")
                keyAlias = signingValue("SOLO_UPLOAD_KEY_ALIAS")
                keyPassword = signingValue("SOLO_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (uploadStore != null) signingConfig = signingConfigs.getByName("upload")
            // Attachments stay off in every release build, whatever -PSOLO_ATTACHMENTS says.
            buildConfigField("boolean", "ATTACHMENTS_ENABLED", "false")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
    }

    testOptions { unitTests.isIncludeAndroidResources = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    // Google Play in-app rating dialog (Play In-App Review).
    implementation("com.google.android.play:review:2.0.2")
    // Google Play Billing for SOLO AI Pro subscriptions (adds the BILLING permission).
    implementation("com.android.billingclient:billing-ktx:9.1.0")
    // Play Billing and Play In-App Review both pull androidx.fragment 1.1.0 (2019) in through
    // Google Play services (play-services-base/-basement). The app has no fragments of its own;
    // this pins the current stable release so the bundle no longer ships the outdated one.
    implementation("androidx.fragment:fragment:1.9.1")
    // Reminders ("Remind me"): inexact, on-device scheduling, so no exact-alarm permission.
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // The Android framework's org.json is a stub in local JVM unit tests.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    // Drives the real activity on the JVM (no emulator needed) and renders screenshots.
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.work:work-testing:2.11.2")
}

// Opt-in contract test against a running SOLO chat handler (see README):
// SOLO_BACKEND_OPEN_URL / SOLO_BACKEND_CLOSED_URL point at local harness servers.
tasks.withType<Test>().configureEach {
    listOf("SOLO_BACKEND_OPEN_URL", "SOLO_BACKEND_CLOSED_URL", "SOLO_BACKEND_ACCOUNT_URL", "SOLO_BACKEND_STREAM_URL").forEach { name ->
        System.getenv(name)?.let { systemProperty(name, it) }
    }
}

tasks.withType<JavaCompile>().configureEach { options.compilerArgs.add("-Xlint:deprecation") }
