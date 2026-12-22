// Top-level build file. Plugins are declared here and applied per module.
plugins {
    alias(libs.plugins.android.application) apply false
    // Not applied to :app, as AGP 9 compiles Kotlin itself. This only sets the Kotlin version it uses.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
