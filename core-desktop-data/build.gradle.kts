import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("app.cash.sqldelight") version "2.0.2"
}

sqldelight {
    databases {
        create("PrivaMeshDb") {
            packageName.set("org.privamesh.desktop.db")
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    // The protocol layers, shared with the Android client through the composite
    // build declared in settings.gradle.kts.
    implementation("org.privamesh:core-crypto")
    implementation("org.privamesh:core-chain")
    implementation("org.privamesh:core-messaging")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")

    // Local store. SQLDelight over raw JDBC for the same reason Room is used on
    // Android: the schema and every query are checked when the project builds,
    // not when a user hits the broken one.
    implementation("app.cash.sqldelight:sqlite-driver:2.0.2")
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")

    // DPAPI on Windows. Only loaded there; the dev store is used elsewhere.
    implementation("net.java.dev.jna:jna-platform:5.15.0")

    // QR, both directions: shown on screen for a phone to scan, and read back
    // out of a screenshot, since a desktop usually has no camera pointed at the
    // other person's phone.
    api("com.google.zxing:core:3.5.3")
    implementation("com.google.zxing:javase:3.5.3")

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "failed")
        showStandardStreams = true
    }
}
