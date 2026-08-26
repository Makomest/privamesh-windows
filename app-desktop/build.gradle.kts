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

/**
 * A portable Windows build, produced from a machine that is not Windows.
 *
 * jpackage cannot cross-compile, so the MSI and EXE have to be built on Windows
 * (see packaging/README.md). jlink can: pointing it at a Windows JDK's jmods
 * produces a Windows runtime image anywhere. That is enough for a folder someone
 * can unzip and run, which is what this task makes.
 *
 *   ./gradlew portableWindowsZip -PwinJdk=/path/to/windows-jdk-21
 *
 * The result is not signed and is not an installer. It exists to get a real
 * Windows machine running the app - above all to prove DPAPI works there, which
 * cannot be tested anywhere else.
 */
val windowsRuntimeClasspath: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    // Spelled out because this configuration is not one Gradle already knows the
    // shape of, and Skiko publishes both an awt and an android variant.
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, Category.LIBRARY))
        attribute(
            LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
            objects.named(LibraryElements::class.java, LibraryElements.JAR),
        )
        attribute(
            org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute,
            org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm,
        )
    }
}

dependencies {
    // The same dependencies, but with the Windows Skiko binary rather than this
    // machine's. Compose draws through Skiko, and it is a native library.
    windowsRuntimeClasspath(compose.desktop.windows_x64)
    windowsRuntimeClasspath("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    windowsRuntimeClasspath(compose.material3)
    windowsRuntimeClasspath(project(":core-desktop-data"))
    windowsRuntimeClasspath("org.privamesh:core-crypto")
    windowsRuntimeClasspath("org.privamesh:core-chain")
    windowsRuntimeClasspath("org.privamesh:core-messaging")
}

val portableWindows by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Lay out a runnable Windows folder (needs -PwinJdk=<windows jdk>)"

    dependsOn(tasks.jar)
    val stage = layout.buildDirectory.dir("portable-windows/PrivaMesh")
    into(stage)

    // The installer scripts and the icon are copied in doLast, which Gradle cannot
    // see. Without declaring them, editing an install script left the task
    // up-to-date and the build kept shipping the previous one.
    inputs.dir(rootProject.file("packaging")).withPropertyName("packaging")
    inputs.property("appVersion", appVersion)
    inputs.property("launch4j", project.findProperty("launch4j")?.toString() ?: "")

    from(tasks.jar) { into("app") }
    from(windowsRuntimeClasspath) { into("app") }
    from(rootProject.file("packaging/PrivaMesh.ico"))
    from(rootProject.file("LICENSE"))

    doLast {
        val jdk = (project.findProperty("winJdk") as String?)
            ?: error("-PwinJdk=<path to an unpacked Windows JDK 21> is required")
        val jmods = File(jdk, "jmods")
        require(jmods.isDirectory) { "no jmods in $jdk: that is not a full JDK" }

        val runtime = stage.get().file("runtime").asFile
        runtime.deleteRecursively()

        // The module list is the one the installers use. Kept in step by hand is
        // not good enough: a module missing here fails at the moment the code
        // first runs, which is after onboarding.
        exec {
            commandLine(
                "${System.getProperty("java.home")}/bin/jlink",
                "--module-path", jmods.absolutePath,
                "--add-modules", windowsModules.joinToString(","),
                "--output", runtime.absolutePath,
                "--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-6",
            )
        }

        // Real executables, not .bat files. A .bat has no icon, shows a console
        // flash, and gives the taskbar nothing to identify - which is most of
        // what "it does not look like an installed app" comes down to.
        val launch4j = (project.findProperty("launch4j") as String?)
        if (launch4j == null) {
            logger.lifecycle("No -Plaunch4j=<launch4j dir>: writing .bat launchers instead of .exe")
            writeBatchLaunchers(stage.get().asFile, appVersion)
        } else {
            buildLauncher(
                launch4j = File(launch4j),
                outFile = File(stage.get().asFile, "PrivaMesh.exe"),
                headerType = "gui",
                description = "PrivaMesh",
                version = appVersion,
            )
            buildLauncher(
                launch4j = File(launch4j),
                outFile = File(stage.get().asFile, "PrivaMesh-self-check.exe"),
                headerType = "console",
                description = "PrivaMesh self-check",
                version = appVersion,
                stayAlive = true,
                cmdLine = "--self-check",
            )
        }

        copyInstallScripts(stage.get().asFile, appVersion)
    }
}

/**
 * Wrap the app image in a Windows executable.
 *
 * launch4j ships its own windres and ld, so this works from a machine that is not
 * Windows. The result is an ordinary PE binary: icon, version resource, and the
 * bundled runtime next to it.
 */
fun Task.buildLauncher(
    launch4j: File,
    outFile: File,
    headerType: String,
    description: String,
    version: String,
    stayAlive: Boolean = false,
    /** Fixed arguments the launcher always passes, before the user's own. */
    cmdLine: String = "",
) {
    val template = rootProject.file("packaging/launcher.xml.template").readText()
    val config = File(temporaryDir, "${outFile.nameWithoutExtension}.xml")
    config.writeText(
        template
            .replace("@@OUTFILE@@", outFile.absolutePath)
            .replace("@@HEADER@@", headerType)
            .replace("@@STAY_ALIVE@@", stayAlive.toString())
            .replace("@@ICON@@", rootProject.file("packaging/PrivaMesh.ico").absolutePath)
            .replace("@@VERSION@@", version)
            .replace("@@DESCRIPTION@@", description)
            .replace("@@FILENAME@@", outFile.name)
            .replace("@@CMDLINE@@", cmdLine),
    )

    val jar = File(launch4j, "launch4j.jar")
    require(jar.isFile) { "no launch4j.jar in $launch4j" }
    project.exec {
        workingDir = launch4j
        commandLine("${System.getProperty("java.home")}/bin/java", "-jar", jar.absolutePath, config.absolutePath)
    }
}

/** Fallback when launch4j is not available: works, but has no icon. */
fun writeBatchLaunchers(stage: File, version: String) {
    val classpath = "%~dp0app\\*"
    File(stage, "PrivaMesh.bat").writeText(
        """
        @echo off
        start "" "%~dp0runtime\bin\javaw.exe" -Dprivamesh.version=$version -cp "$classpath" org.privamesh.desktop.MainKt %*
        """.trimIndent() + "\r\n",
    )
    File(stage, "PrivaMesh-self-check.bat").writeText(
        """
        @echo off
        "%~dp0runtime\bin\java.exe" -Dprivamesh.version=$version -cp "$classpath" org.privamesh.desktop.MainKt --self-check
        pause
        """.trimIndent() + "\r\n",
    )
}

/** The installer and its uninstaller, both plain scripts. See packaging/README.md. */
fun Project.copyInstallScripts(stage: File, version: String) {
    listOf("Install.cmd", "install.ps1", "uninstall.ps1", "READ-ME-FIRST.txt").forEach { name ->
        val source = rootProject.file("packaging/$name")
        require(source.isFile) { "missing packaging/$name" }
        File(stage, name).writeText(source.readText().replace("@@VERSION@@", version))
    }
}

/** Kept in one place so the portable build and the installers cannot drift. */
val windowsModules = listOf(
    "java.base",
    "java.desktop",
    "java.logging",
    "java.naming",
    "java.net.http",
    "java.sql",
    "jdk.crypto.ec",
    "jdk.unsupported",
)

/**
 * One self-extracting installer, for people who download it from a web page.
 *
 * A zip full of files with a .cmd inside is fine for someone who was told what
 * to run. It is not what a person expects from a download link: they expect one
 * file, and they expect double-clicking it to install the thing.
 *
 * The 7-Zip SFX stub does exactly that and nothing else: it unpacks to a temp
 * folder and runs the installer script, which is the same per-user script the
 * zip carries. No elevation, no service, no registry beyond the uninstall entry
 * the script writes for the current user.
 *
 * jpackage would produce a nicer MSI, but it cannot cross-compile, and this
 * build runs on macOS. See packaging/README.md.
 */
val windowsInstaller by tasks.registering {
    group = "distribution"
    description = "Build PrivaMesh-Setup-<version>.exe (needs -Psevenzip=<7zz>)"
    dependsOn(portableWindows)

    val outFile = layout.buildDirectory.file("distributions/PrivaMesh-Setup-$appVersion.exe")
    outputs.file(outFile)

    doLast {
        val sevenZip = (project.findProperty("sevenzip") as String?)
            ?: error("-Psevenzip=<path to 7zz> is required to build the installer")
        val stub = rootProject.file("packaging/sfx/7z.sfx")
        require(stub.isFile) { "missing ${stub.path}" }

        val staged = layout.buildDirectory.dir("portable-windows").get().asFile
        val archive = File(temporaryDir, "payload.7z")
        archive.delete()

        // Solid LZMA2: the runtime is mostly text and class files, and this takes
        // the download from ~127 MB to well under half of it.
        project.exec {
            workingDir = staged
            commandLine(sevenZip, "a", "-t7z", "-m0=lzma2", "-mx=9", "-ms=on", archive.absolutePath, "PrivaMesh")
        }

        // The config the stub reads. RunProgram is what makes this an installer
        // rather than an unpacker. Built line by line because the value needs
        // literal quotes and backslashes, and a Kotlin raw string fighting with
        // 7-Zip's escaping is how this ends up shipping a broken config.
        val quote = "\""
        // A path relative to where the stub unpacked, not an absolute one.
        //
        // The temp path contains the user's name, which contains a space often
        // enough to matter, and quoting it inside this config is a guess about
        // the stub's escaping that cannot be tested from here. A relative path
        // has nothing to quote. Install.cmd finds its own folder through %~dp0.
        //
        // Not hidcon either: the installer asks where to put the app and whether
        // to make a Desktop shortcut, then prints the self-check. A hidden
        // console leaves a person staring at nothing while a prompt they cannot
        // see waits for an answer.
        val runProgram = "RunProgram=" + quote + "PrivaMesh\\Install.cmd" + quote

        val config = File(temporaryDir, "config.txt").apply {
            writeText(
                listOf(
                    ";!@Install@!UTF-8!",
                    "Title=" + quote + "PrivaMesh " + appVersion + quote,
                    "BeginPrompt=" + quote + "Install PrivaMesh " + appVersion + "?" + quote,
                    runProgram,
                    ";!@InstallEnd@!",
                ).joinToString("\r\n") + "\r\n",
            )
        }

        val out = outFile.get().asFile
        out.parentFile.mkdirs()
        out.outputStream().use { sink ->
            listOf(stub, config, archive).forEach { part -> part.inputStream().use { it.copyTo(sink) } }
        }

        logger.lifecycle("installer: ${out.path} (${out.length() / 1024 / 1024} MB)")
    }
}

val portableWindowsZip by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Zip the portable Windows folder"
    dependsOn(portableWindows)
    from(layout.buildDirectory.dir("portable-windows"))
    archiveFileName.set("PrivaMesh-$appVersion-windows-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
}
