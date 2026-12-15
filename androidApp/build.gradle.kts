// SPDX-License-Identifier: GPL-3.0-only

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "org.ravenmedia.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.ravenmedia.android"
        minSdk = 31
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 12
        versionName = "0.1.0-beta"

    }

    val compact = providers.gradleProperty("compact").isPresent
    buildTypes {
        configureEach {
            if (name == "release" || (name == "debug" && compact)) {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "raven-r8.pro")
            }
        }
        debug {
            if (compact) isDebuggable = false
            if (providers.gradleProperty("deviceSuite").isPresent) {
                applicationIdSuffix = ".integration"
                if (compact) proguardFiles("device-r8.pro")
            }
            ndk.abiFilters += if (providers.gradleProperty("emulatorTest").isPresent) "x86_64" else "arm64-v8a"
        }
        release { ndk.abiFilters += "arm64-v8a" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures.compose = true
    buildFeatures.buildConfig = true
    sourceSets["main"].assets.directories.add("../shared/src/main/engine")
    if (providers.gradleProperty("authorizedSmoke").isPresent) {
        sourceSets["androidTest"].kotlin.directories.add("src/authorizedSmoke/kotlin")
    }
    packaging.jniLibs.useLegacyPackaging = true
    packaging.dex.useLegacyPackaging = true
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    androidTestCompileOnly("com.google.errorprone:error_prone_annotations:2.36.0")
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.junit)
    implementation(project(":shared"))
    implementation(libs.coroutines.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material3)
    implementation(libs.youtubedl.android)
    implementation(libs.youtubedl.ffmpeg)
    implementation(libs.youtubedl.aria2c)
}


