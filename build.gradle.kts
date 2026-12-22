// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "9.5.3" apply false
    // Kotlin support is built into AGP 9+ — no org.jetbrains.kotlin.android plugin.
    // KSP 2.3.x is the latest stable line, built against Kotlin 2.3.x.
    id("com.google.devtools.ksp") version "2.3.16" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
