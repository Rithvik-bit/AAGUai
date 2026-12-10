pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "aagu"
include(":core")

// The Android app needs the Android SDK. Include it only where one is set up,
// so `gradle :core:test` works on any machine with a JDK.
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null || file("local.properties").exists()
if (hasAndroidSdk) include(":app")
