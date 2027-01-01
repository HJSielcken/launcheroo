plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun isSet(variable: String) = !System.getenv(variable).isNullOrEmpty()

android {
    namespace = "nl.sielcken.launcheroo"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "nl.sielcken.launcheroo"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Without these variables, debug builds use Android's own debug key and release builds stay unsigned.
        fun signWith(name: String, config: com.android.build.api.dsl.ApkSigningConfig) {
            config.storeFile = file(System.getenv("${name}_KEYSTORE"))
            config.storePassword = System.getenv("${name}_KEYSTORE_PASSWORD")
            config.keyAlias = "launcheroo"
            config.keyPassword = config.storePassword
        }
        if (isSet("DEBUG_KEYSTORE")) signWith("DEBUG", getByName("debug"))
        if (isSet("RELEASE_KEYSTORE")) signWith("RELEASE", create("release"))
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8 removes unused code and resources, and makes the rest smaller and faster.
            optimization {
                enable = true
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.core)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.kotlin.test.junit)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.kotlin.test.junit)
}
