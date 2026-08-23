import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(project(":core-desktop-data"))
    implementation("org.privamesh:core-crypto")
    implementation("org.privamesh:core-chain")
    implementation("org.privamesh:core-messaging")

    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "org.privamesh.desktop.MainKt"

        nativeDistributions {
            // MSI for managed installs, EXE for the download-and-run path most
            // people take. Both bundle a JRE, so there is no "install Java first".
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "PrivaMesh"
            packageVersion = "1.0.0"
            description = "Private messenger. No servers, no phone number."
            vendor = "PrivaMesh"

            windows {
                // A stable UUID: change it and Windows treats the next release as
                // a different product instead of an upgrade.
                upgradeUuid = "6E7A1C42-5B33-4E1D-9F62-7C4A9D2B8E15"
                menuGroup = "PrivaMesh"
                perUserInstall = true      // no admin prompt
                dirChooser = true
                shortcut = true
            }
        }
    }
}

tasks.test { useJUnitPlatform() }
