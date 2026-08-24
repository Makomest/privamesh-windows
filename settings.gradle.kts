pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}

rootProject.name = "privamesh-windows"

include(":app-desktop")
include(":core-desktop-data")

// The protocol layers are NOT copied here. They are the same Kotlin modules the
// Android client uses - plain JVM, no Android dependencies - pulled in as a
// composite build so they cannot drift. A copied crypto module is a client that
// eventually cannot talk to the phones.
includeBuild("../privamesh-android") {
    dependencySubstitution {
        substitute(module("org.privamesh:core-crypto")).using(project(":core-crypto"))
        substitute(module("org.privamesh:core-chain")).using(project(":core-chain"))
        substitute(module("org.privamesh:core-messaging")).using(project(":core-messaging"))
    }
}
