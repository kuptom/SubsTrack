import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.substrack"
    compileSdk = 36

    // App versioning — computed from gradle.properties (single source of truth).
    val vMajor = (findProperty("app.versionMajor")?.toString()?.trim()?.toInt() ?: 1)
    val vMinor = (findProperty("app.versionMinor")?.toString()?.trim()?.toInt() ?: 0)
    val vPatch = (findProperty("app.versionPatch")?.toString()?.trim()?.toInt() ?: 0)
    val vBuild = (findProperty("app.versionBuild")?.toString()?.trim()?.toInt() ?: 0)

    defaultConfig {
        applicationId = "com.substrack"
        minSdk = 21
        targetSdk = 36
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
        // Core library desugaring: enables java.util.Map#getOrDefault (API 24) etc.
        // on devices with minSdk 21.
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "21"
    }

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
    val coreVersion = "1.15.0"
    implementation("androidx.core:core-ktx:$coreVersion")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui:1.7.8")
    implementation("androidx.compose.ui:ui-graphics:1.7.8")
    implementation("androidx.compose.ui:ui-tooling-preview:1.7.8")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.9.2")

    // Room Database
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Lifecycle
    val lifecycleVersion = "2.8.6"
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")

    // WorkManager
    val workVersion = "2.10.0"
    implementation("androidx.work:work-runtime-ktx:$workVersion")

    // Gson for JSON serialization
    implementation("com.google.code.gson:gson:2.11.0")

    // AdMob removed for debugging

    // Debug
    implementation("androidx.compose.ui:ui-tooling")

    // Testing (JVM — běží bez zařízení/emulátoru)
    testImplementation("junit:junit:4.13.2")
    testImplementation(platform(composeBom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.room:room-testing:$roomVersion")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("app.cash.turbine:turbine:1.1.0")
    testImplementation("androidx.test:core:1.6.1")
    // Real SQLite engine for executing Room migrations in plain JVM unit tests
    // (see MigrationExecutionTest). No Robolectric needed.
    testImplementation("org.xerial:sqlite-jdbc:3.55.0.0")
}

// Export Room schemas to app/schemas for migration validation
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
