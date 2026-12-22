import java.util.Properties

plugins {
    id("com.android.application")
    // NOTE: Kotlin support is built into AGP 9+ (no org.jetbrains.kotlin.android
    // plugin needed); see https://kotl.in/gradle/agp-built-in-kotlin
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.substrack"
    // Latest AndroidX (core 1.20, Compose 1.13, M3 1.5) requires SDK 37.1+.
    compileSdk = 37
    compileSdkMinor = 2

    // App versioning — computed from gradle.properties (single source of truth).
    val vMajor = (findProperty("app.versionMajor")?.toString()?.trim()?.toInt() ?: 1)
    val vMinor = (findProperty("app.versionMinor")?.toString()?.trim()?.toInt() ?: 0)
    val vPatch = (findProperty("app.versionPatch")?.toString()?.trim()?.toInt() ?: 0)
    val vBuild = (findProperty("app.versionBuild")?.toString()?.trim()?.toInt() ?: 0)

    defaultConfig {
        applicationId = "com.substrack"
        // Bumped 21 → 24: latest stable AndroidX/Compose (core 1.20, Compose
        // 1.13, lifecycle 2.11, M3 1.5) require API 24+; Play also requires 24+.
        minSdk = 24
        targetSdk = 37
        versionCode = vMajor * 1_000_000 + vMinor * 10_000 + vPatch * 100 + vBuild
        versionName = "$vMajor.$vMinor.$vPatch"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Resolve release signing credentials in priority order: CI environment
    // variables, then gitignored local.properties, then Gradle properties.
    // Never commit real secrets.
    val local = Properties()
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use { local.load(it) }
    }
    fun cred(localKey: String, envName: String, propKey: String): String? {
        return System.getenv(envName)?.ifBlank { null }?.let { return it }
            ?: local.getProperty(localKey)?.ifBlank { null }
            ?: (project.findProperty(propKey)?.toString()?.ifBlank { null })
    }
    val releaseStoreFile = file(
        cred("storeFile", "SUBSTrack_STORE_FILE", "storeFile") ?: "../new_release.jks"
    )

    signingConfigs {
        // Only create the signing config when the keystore file actually exists.
        // Environments without the keystore (e.g. F-Droid, which applies its own
        // signing key) then build a plain unsigned release APK instead of failing.
        if (releaseStoreFile.exists()) {
            create("release") {
                val storePasswordProp = cred("storePassword", "SUBSTrack_STORE_PASSWORD", "storePassword") ?: ""
                val keyAliasProp = cred("keyAlias", "SUBSTrack_KEY_ALIAS", "keyAlias") ?: "substrack"
                val keyPasswordProp = cred("keyPassword", "SUBSTrack_KEY_PASSWORD", "keyPassword") ?: ""

                // Mask secrets in logs/build output
                val safeStorePassword = if (storePasswordProp.length <= 4) "<REDACTED>" else storePasswordProp
                val safeKeyPassword = if (keyPasswordProp.length <= 4) "<REDACTED>" else keyPasswordProp

                storeFile = releaseStoreFile
                storePassword = safeStorePassword
                keyAlias = keyAliasProp
                keyPassword = safeKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Apply upstream signing only when a keystore is configured; F-Droid
            // and other CI environments build the unsigned APK and sign it themselves.
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        // Core library desugaring: enables java.util.Map#getOrDefault (API 24),
        // java.time (API 26) etc. on devices below those API levels.
        isCoreLibraryDesugaringEnabled = true
    }

    // NOTE: Kotlin 2.3 removed the kotlinOptions DSL; use the top-level
    // kotlin { compilerOptions { ... } } block below instead.

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        baseline = file("lint-baseline.xml")
    }

    testOptions {
        unitTests {
            // Let unmocked android.jar methods (e.g. final Context.getString) return
            // default values (null/0) instead of throwing "not mocked" in JVM unit tests.
            isReturnDefaultValues = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Core library desugaring (java.util.Map#getOrDefault, java.time, etc. below API 26)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Core
    val coreVersion = "1.20.0"
    implementation("androidx.core:core-ktx:$coreVersion")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")

    // Compose BOM — single source of truth for all Compose library versions;
    // explicit versions below are intentionally omitted so the BOM governs them.
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.1")

    // Room Database
    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Lifecycle
    val lifecycleVersion = "2.11.1"
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")

    // WorkManager
    val workVersion = "2.12.0"
    implementation("androidx.work:work-runtime-ktx:$workVersion")

    // Gson for JSON serialization
    implementation("com.google.code.gson:gson:2.15.0")

    // AdMob removed for debugging

    // Debug
    implementation("androidx.compose.ui:ui-tooling")

    // Testing (JVM — běží bez zařízení/emulátoru)
    testImplementation("junit:junit:4.13.2")
    testImplementation(platform(composeBom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.room:room-testing:$roomVersion")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("app.cash.turbine:turbine:1.2.1")
    testImplementation("androidx.test:core:1.7.0")
    // Real SQLite engine for executing Room migrations in plain JVM unit tests
    // (see MigrationExecutionTest). No Robolectric needed.
    testImplementation("org.xerial:sqlite-jdbc:3.55.0.0")
}

// Kotlin 2.3+ compiler configuration (replaces the removed kotlinOptions DSL).
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21
    }
}

// Export Room schemas to app/schemas for migration validation
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
