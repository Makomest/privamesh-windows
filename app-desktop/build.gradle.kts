import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * One version for the installer, the launcher and the update check.
 *
 * Override for a release build: ./gradlew packageReleaseExe -PappVersion=1.2.0
 */
val appVersion: String = (project.findProperty("appVersion") as String?) ?: "1.0.0"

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
    // Swing dispatcher: Compose Desktop runs on the AWT event thread, and without
    // this Dispatchers.Main has nowhere to post back to.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(project(":core-desktop-data"))
    implementation("org.privamesh:core-crypto")
    implementation("org.privamesh:core-chain")
    implementation("org.privamesh:core-messaging")

    testImplementation(kotlin("test"))
    // Compose UI tests run headless on the JVM: no window, no stolen focus.
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "org.privamesh.desktop.MainKt"
        // Pass -Pdemo=true through to the app, for screenshots and layout work.
        if (project.hasProperty("demo")) jvmArgs("-Dprivamesh.demo=true")
        // Read back by UpdateCheck. A jpackage launcher has no manifest to look at.
        jvmArgs("-Dprivamesh.version=$appVersion")

        nativeDistributions {
            // MSI for managed installs, EXE for the download-and-run path most
            // people take. Both bundle a JRE, so there is no "install Java first".
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "PrivaMesh"
            // Windows installer versions are numeric only: no "-beta", no build
            // metadata. MSI compares them to decide what is an upgrade.
            packageVersion = appVersion
            description = "Private messenger. No servers, no phone number."
            vendor = "PrivaMesh"
            copyright = "PrivaMesh"
            licenseFile.set(rootProject.file("LICENSE"))

            // Only what the app actually uses. jlink strips the rest, which keeps
            // the download near 60 MB instead of shipping a whole JDK.
            modules(
                "java.base",
                "java.desktop",      // Compose Desktop draws through AWT
                "java.logging",
                "java.naming",       // HTTPS to the Solana node
                "java.net.http",
                "java.sql",          // SQLite through JDBC
                "jdk.crypto.ec",     // TLS with EC certificates, which every node uses
                "jdk.unsupported",   // sun.misc.Unsafe, reached by SQLite and Netty-style pools
            )

            windows {
                iconFile.set(rootProject.file("packaging/PrivaMesh.ico"))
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

tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed") }
}
