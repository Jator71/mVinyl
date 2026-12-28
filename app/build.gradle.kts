import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.msuite.mvinyl"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.msuite.mvinyl"
        minSdk = 24
        targetSdk = 36
        // Builds on GitHub carry their build number, so "Build N" shows as version 0.1.N.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "0.1.$build"
    }

    // The signing key is never in this repository. GitHub writes it to a file from its secrets. Without them the build
    // still works, but gets a throwaway key, so it can't be installed over an earlier version.
    val keystore = System.getenv("MVINYL_KEYSTORE").orEmpty()
    signingConfigs {
        if (keystore.isNotEmpty()) {
            create("mvinyl") {
                storeFile = file(keystore)
                storePassword = System.getenv("MVINYL_KEYSTORE_PASSWORD")
                keyAlias = "mvinyl"
                keyPassword = System.getenv("MVINYL_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("mvinyl") ?: signingConfigs.getByName("debug")
        }
        debug {
            // Beside the real app, never over it.
            applicationIdSuffix = ".debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))

    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.core:core-ktx:1.16.0")

    // Jellyfin's FFmpeg decoder for Media3 is GPL, so it can't be used here. The servers convert what Android can't play.
    val media3 = "1.11.2"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
