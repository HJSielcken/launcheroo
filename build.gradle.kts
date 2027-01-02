// The Kotlin plugins also select the Kotlin version, which is newer than the one bundled with the Android plugin.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
