plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.lensscan.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lensscan.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "0.8.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // One key for every build, so each installs over the last. It is in the repository: make a private one before any store release.
        getByName("debug") {
            storeFile = rootProject.file("keystore/lensscan.jks")
            storePassword = "lensscan"
            keyAlias = "lensscan"
            keyPassword = "lensscan"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Phones only; the emulator's own kind of processor would add several megabytes for nothing.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // Tables of ciphers the app has no use for, more than a megabyte of them.
    packaging { resources { excludes += listOf("org/bouncycastle/**", "META-INF/versions/**", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") } }
    lint {
        // An error stops the release. This check misses assignments of the value after a jump to another thread.
        disable += "ProduceStateDoesNotAssignValue"
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.exifinterface)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.tesseract)
    implementation(libs.pdfbox)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
