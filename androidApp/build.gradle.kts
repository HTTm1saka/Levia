// SPDX-License-Identifier: GPL-3.0-only

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "org.leviamedia.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.ravenmedia.android"
        minSdk = 31
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = if (providers.gradleProperty("preview").isPresent) 26 else 25
        versionName = providers.gradleProperty("leviaVersion").get()

    }

    val preview = providers.gradleProperty("preview").isPresent
    val compact = providers.gradleProperty("compact").isPresent || preview
    if (preview) {
        require(!providers.gradleProperty("deviceSuite").isPresent && !providers.gradleProperty("emulatorTest").isPresent)
        sourceSets["debug"].res.srcDir("src/preview/res")
    }
    buildTypes {
        configureEach {
            if (name == "release" || (name == "debug" && compact)) {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "levia-r8.pro")
            }
        }
        debug {
            if (preview) {
                applicationIdSuffix = ".preview2"
                versionNameSuffix = "-preview.2"
            }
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
    sourceSets["main"].kotlin.directories.add("../shared/src/composeMain/kotlin")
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
    implementation(files("libs/next-main-lib.aar", if (providers.gradleProperty("emulatorTest").isPresent) "libs/next-emulator.aar" else "libs/next-natives.aar"))
    implementation("com.fasterxml.jackson.core:jackson-databind:2.23.0")
    implementation("com.fasterxml.jackson.core:jackson-annotations:2.23")
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.tukaani:xz:1.10")
    androidTestCompileOnly("com.google.errorprone:error_prone_annotations:2.36.0")
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.junit)
    implementation(project(":shared"))
    implementation(libs.coroutines.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material3)
}
