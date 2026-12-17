// AGP 9 compiles Kotlin itself (built-in Kotlin), so there is no kotlin-android plugin.
// Kotlin 2.5 is needed because InnerTubeX is built with it.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
