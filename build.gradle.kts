plugins {
    kotlin("jvm") version "2.1.0" apply false
    kotlin("android") version "2.1.0" apply false
    // AGP must sit on the same root classpath as the Kotlin plugin, or kotlin("android") cannot
    // see AGP classes ("com/android/build/gradle/api/BaseVariant"). :core still needs no Android SDK.
    id("com.android.application") version "8.7.3" apply false
}
