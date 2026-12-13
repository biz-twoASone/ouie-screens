plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

/**
 * Short git SHA of the working tree, suffixed with "-dirty" when there are
 * uncommitted changes — an APK built from a dirty tree is not reproducible from
 * its SHA alone and must say so. "nogit" when git is unavailable (source
 * archive, no .git dir); the build still succeeds rather than failing hard.
 */
val gitShortSha: String = try {
    val sha = providers.exec {
        commandLine("git", "rev-parse", "--short=7", "HEAD")
    }.standardOutput.asText.get().trim()
    val dirty = providers.exec {
        commandLine("git", "status", "--porcelain")
    }.standardOutput.asText.get().isNotBlank()
    if (sha.isEmpty()) "nogit" else if (dirty) "$sha-dirty" else sha
} catch (_: Exception) {
    "nogit"
}

/**
 * Release signing inputs, each read from the Gradle property of that name, else
 * the environment variable of that name (android-tv/README.md, "Release
 * build"). Release builds used to be signed with the builder's own
 * ~/.android/debug.keystore, which is how the key that signed the first
 * deployed APKs was lost: every APK the fleet has installed must be signed by
 * one key, or Android refuses the update. A release build with any of these
 * unset FAILS; it never falls back to another key. Never commit a keystore or
 * password: this repository is public.
 */
val releaseSigningNames = listOf(
    "SCREENS_RELEASE_STORE_FILE",
    "SCREENS_RELEASE_STORE_PASSWORD",
    "SCREENS_RELEASE_KEY_ALIAS",
    "SCREENS_RELEASE_KEY_PASSWORD",
)
val releaseSigning: Map<String, String> = releaseSigningNames.mapNotNull { name ->
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull
        ?.takeIf { it.isNotBlank() }
        ?.let { name to it }
}.toMap()
val releaseSigningMissing: List<String> = releaseSigningNames - releaseSigning.keys

android {
    namespace = "app.ouie.screens"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.ouie.screens"
        minSdk = 26              // Android TV 8.0 floor; current F&B TVs are newer
        targetSdk = 35
        versionCode = 11

        // versionName is what the TV reports as `screens.app_version` on every
        // heartbeat, so it MUST identify the build. It didn't: every build from
        // 2026-05-21 onward reported a static "1.0.0-ouie", which is why the
        // 2026-06/07 ESSEL Bogor outage couldn't be diagnosed from the
        // dashboard — there was no way to tell whether a stranded TV had the
        // identity-recovery fix (PR #11) or a pre-fix build. The short git SHA
        // makes each build distinguishable without an on-site `adb shell
        // dumpsys package`. Falls back to "nogit" for source-archive builds.
        versionName = "1.2.0-ouie+$gitShortSha"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Compiled screens API base, baked at build time; the app uses it until
        // a server-sent api_base_url hint is validated and adopted, and returns
        // to it when the server stops sending one. Precedence:
        //   1. -PSCREENS_COMPILED_API_BASE_URL=https://<host>/api/screens/v1/
        //   2. -PSUPABASE_URL=<url>: legacy edge functions at <url>/functions/v1/
        //      (local Supabase smoke only)
        //   3. ouie PROD's screens API, https://ouie.app/api/screens/v1/
        // Gradle properties only, never environment variables, so a stray shell
        // variable on a build machine cannot repoint a build.
        val apiBaseUrl = (project.findProperty("SCREENS_COMPILED_API_BASE_URL") as String?)
            ?: (project.findProperty("SUPABASE_URL") as String?)?.let { it.trimEnd('/') + "/functions/v1/" }
            ?: "https://ouie.app/api/screens/v1/"
        require(Regex("^https?://[^/?#\\s]+/([^?#\\s]*/)?$").matches(apiBaseUrl)) {
            "SCREENS_COMPILED_API_BASE_URL must be an http(s) URL ending with '/' (Retrofit resolves endpoints relative to it)"
        }
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    signingConfigs {
        // Only when every input is set; otherwise checkReleaseSigning fails the
        // release build before anything is packaged.
        if (releaseSigningMissing.isEmpty()) {
            create("release") {
                storeFile = file(releaseSigning.getValue("SCREENS_RELEASE_STORE_FILE"))
                storePassword = releaseSigning.getValue("SCREENS_RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigning.getValue("SCREENS_RELEASE_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("SCREENS_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false                // no obfuscation in v1 — logs readable
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    testOptions {
        unitTests {
            // Without this, the stubbed android.jar makes every android.util.Log
            // call throw RuntimeException("Stub!"). That is not cosmetic: code
            // like PairingViewModel's `catch { Log.w(...); appState.toError(...) }`
            // has the Stub! exception escape the catch block, so a JVM test sees
            // the error state never being reached while a real device is fine.
            // It silently made the pairing failure path untestable off-device.
            isReturnDefaultValues = true
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
            )
        }
    }
}

// Gates the release packaging tasks, not preReleaseBuild, so that unit tests
// and lint of the release variant still run on machines without the key.
val checkReleaseSigning = tasks.register("checkReleaseSigning") {
    val missing = releaseSigningMissing
    doLast {
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release signing is not configured: set ${missing.joinToString(", ")} " +
                    "as Gradle properties (-PNAME=... or ~/.gradle/gradle.properties) or " +
                    "environment variables. See android-tv/README.md, \"Release build\". " +
                    "Release builds never fall back to the debug keystore."
            )
        }
    }
}
tasks.matching { it.name == "packageRelease" || it.name == "signReleaseBundle" }
    .configureEach { dependsOn(checkReleaseSigning) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.tv.material3)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.crashlytics)

    // Media3 declared for 3b; unused here but pinned once.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    implementation(libs.androidx.security.crypto)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
