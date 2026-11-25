plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.pico.theelectricfactory.vibelab"
    compileSdk = 35

    defaultConfig {
        // The app's identity on the device and in the store: it cannot change once published.
        applicationId = "com.pico.theelectricfactory.vibelab.buzzoff"
        minSdk = 35
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        ndk { abiFilters.add("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    androidResources {
        // Without this the packed Spatial Editor bundle cannot be loaded at runtime.
        noCompress += listOf(".bundle")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.bom))
    implementation(libs.core)
    implementation(libs.platform)
    implementation(libs.foundation)
    implementation(libs.design)
    implementation(libs.tracking)
    implementation(libs.sense)
    implementation(project(":editor-asset"))
}

// Load-bearing: SpatialUI ships its own fork of compose.ui / compose.foundation under
// com.pico.spatial.ui:*. Letting AndroidX's versions onto the classpath causes duplicate-class
// failures. These excludes are also why app code can import androidx.compose.ui.* at all.
configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
