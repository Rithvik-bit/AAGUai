plugins {
    id("com.android.application") version "8.7.3"
    kotlin("android")
}

android {
    namespace = "ai.aagu.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.aagu.app"
        minSdk = 26          // Android 8.0: covers 4 GB budget phones
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
}
