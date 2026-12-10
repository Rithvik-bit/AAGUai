// aagu-core: pure Kotlin, no Android dependency, so the engine is testable on any JVM
// and can later ship as an SDK to banking and UPI apps.
plugins {
    kotlin("jvm")
    `java-library`
}

// Target Java 17 bytecode (Android-compatible) without pinning a JDK install.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }
