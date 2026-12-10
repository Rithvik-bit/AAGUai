plugins {
    kotlin("jvm") version "2.1.0" apply false
    kotlin("android") version "2.1.0" apply false
    // The Android Gradle Plugin is declared in app/build.gradle.kts, so machines
    // without Google's Maven repo or an Android SDK can still build and test :core.
}
