import ooni.appimage.PackageAppImageTask
import ooni.desktop.configureDmgUdbzConversion
import ooni.desktop.configureDmgVolumeIcon
import ooni.desktop.configurePkgProductDef
import ooni.desktop.excludeScreenshotTestsFromDesktopTest
import ooni.desktop.registerDesktopCaptureMacAppStoreTask
import ooni.desktop.registerDesktopCaptureMicrosoftStoreTask
import ooni.desktop.registerDesktopCaptureScreensTask
import ooni.desktop.registerPrepareDesktopResourcesTask
import ooni.ios.UpdateIosSwiftPackageTask
import ooni.jna.ExtractMacOsNativeLibrariesTask
import ooni.sparkle.GenerateSparkleAppCastTask
import ooni.sparkle.SetupSparkleTask
import ooni.sparkle.WinSparkleSetupTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.JavaExec
import org.gradle.internal.os.OperatingSystem
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import java.io.File

/**
 * Registers the shared-library / desktop-resource tasks on :composeApp.
 *
 * The desktop *packaging* (compose.desktop) and its post-processing live on
 * :desktopApp — see [registerDesktopAppTasks]. The tasks here either operate on
 * :composeApp's own sources/resources (native libs, branding, WinSparkle staged
 * into composeApp resources, screenshot capture reusing desktopTest) or feed the
 * packaging via [registerPrepareDesktopResourcesTask], whose output :desktopApp
 * consumes as its appResourcesRootDir.
 */
fun Project.registerTasks(config: AppConfig) {
    registerAndroidTasks(config)
    registerResourceTasks(config)
    registerIosTasks()
    configureLibraryTaskDependencies()
}

/**
 * Registers the tasks that refresh the local Swift packages in iosApp/Packages from the files
 * published with upstream GitHub releases (see [UpdateIosSwiftPackageTask]):
 *
 * - `updateIosOonimkallPackage`: Package.swift from ooni/probe-cli;
 * - `updateIosPassportPackage`: Package.swift and the UniFFI bindings from ooni/ooniprobe-rs.
 *
 * By default each task uses the release for the version in gradle/libs.versions.toml
 * (`v<oonimkall>`, `v<passport>`); `--tag=<tag>` picks another one, e.g. `--tag=rolling`.
 * Only :composeApp declares these packages (swiftPMDependencies), so only it gets the tasks.
 */
private fun Project.registerIosTasks() {
    if (path != ":composeApp") return
    val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
    fun version(name: String) = libs.findVersion(name).get().requiredVersion
    val packages = rootProject.layout.projectDirectory.dir("iosApp/Packages")

    tasks.register("updateIosOonimkallPackage", UpdateIosSwiftPackageTask::class) {
        description = "Updates iosApp/Packages/Oonimkall from an ooni/probe-cli release."
        repository.set("ooni/probe-cli")
        releaseVersion.set(version("oonimkall"))
        files.put("Package.swift", "Package.swift")
        packageDir.set(packages.dir("Oonimkall"))
    }
    tasks.register("updateIosPassportPackage", UpdateIosSwiftPackageTask::class) {
        description = "Updates iosApp/Packages/Passport from an ooni/ooniprobe-rs release."
        repository.set("ooni/ooniprobe-rs")
        releaseVersion.set(version("passport"))
        files.put("Package.swift", "Package.swift")
        files.put("ooniprobe.swift", "Sources/Passport/ooniprobe.swift")
        packageDir.set(packages.dir("Passport"))
    }
}

/**
 * Registers the desktop packaging tasks on :desktopApp, which hosts
 * compose.desktop.application. Sparkle is set up here too so its downloaded
 * framework lands in :desktopApp's build dir alongside the compose binaries the
 * packaging post-processing operates on.
 */
fun Project.registerDesktopAppTasks(config: AppConfig) {
    registerBuildConfigTasks(config.supportedLanguages)
    excludeScreenshotTestsFromDesktopTest()

    if (path == ":composeApp") {
        registerDesktopCaptureScreensTask()
        registerDesktopCaptureMacAppStoreTask()
        registerDesktopCaptureMicrosoftStoreTask()
    }

    if (path != ":desktopApp") return

    registerDesktopTasks()
    registerWinSparkleTask()
    registerExtractMacOsNativeLibrariesTask()
    registerPrepareDesktopResourcesTask()

    registerSparkleTask()
    registerOONIDistributableTask()
    registerRemoveQuarantineTask()
    registerAppImageTask()
    registerVerifyStoreBundleTask()
    configureDmgVolumeIcon(rootProject.file("icons/app.icns").absolutePath)
    configureDmgUdbzConversion()
    configurePkgProductDef(project.file("macos/appstore/pkg-resources"))
    configureDesktopAppTaskDependencies()
    configureDesktopAppJavaExecTasks()
}

/**
 * The `run` task (compose.desktop) is a JavaExec on :desktopApp, and the desktop
 * native libraries (gojni, sqlite-jdbc, JNA, JavaFX) now live in this module's own
 * resources (src/main/resources). Point java.library.path at them so
 * `./gradlew :desktopApp:run` resolves them in dev. The packaged app gets the same
 * libraries via appResourcesRootDir.
 */
private fun Project.configureDesktopAppJavaExecTasks() {
    tasks.withType<JavaExec>().configureEach {
        systemProperty(
            "java.library.path",
            layout.buildDirectory.dir("resources/main/macos").get().asFile.absolutePath +
                File.pathSeparator +
                layout.buildDirectory.dir("tmp/desktop/main/macos").get().asFile.absolutePath +
                File.pathSeparator +
                "$projectDir/src/main/resources/windows" +
                File.pathSeparator +
                "$projectDir/src/main/resources/macos" +
                File.pathSeparator +
                "$projectDir/src/main/resources/linux" +
                File.pathSeparator +
                System.getProperty("java.library.path"),
        )

        project.findProperty("desktopUpdatesPublicKey")?.let { key ->
            systemProperty("desktopUpdatesPublicKey", key)
        }
    }
}

private fun Project.registerAndroidTasks(config: AppConfig) {
    tasks.register("runDebug", Exec::class) {
        group = "ooni"
        description = "Clean, install and run the debug variant"
        dependsOn("clean", ":androidApp:installFullDebug")
        commandLine(
            "adb",
            "shell",
            "am",
            "start",
            "-n",
            "${config.appId}.dev/org.ooni.probe.MainActivity",
        )
    }
}

/**
 * Registers the build-config generation tasks that bake build/version info into compiled
 * code (replacing System.getProperty which requires JVM args). Both read straight from the
 * `libs` version catalog; the caller wires each output into the right source set:
 *
 * - `generateSharedBuildConfig` -> `SharedBuildConfig`: values needed by common
 *   (all-platform) code. Wired into :composeApp's `commonMain` so Android, iOS and desktop
 *   all compile it:
 *   ```
 *   kotlin.sourceSets.commonMain { kotlin.srcDir(tasks.named("generateSharedBuildConfig")) }
 *   ```
 * - `generateDesktopBuildConfig` -> `DesktopBuildConfig`: desktop-only values. Wired into
 *   `desktopMain` so it is NOT compiled into the Android/iOS artifacts; :desktopApp reaches
 *   it through `implementation(project(":composeApp"))` (the desktop jvm jar):
 *   ```
 *   kotlin.sourceSets.desktopMain { kotlin.srcDir(tasks.named("generateDesktopBuildConfig")) }
 *   ```
 */
fun Project.registerBuildConfigTasks(supportedLanguages: List<String>) {
    val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
    val versionName = libs.findVersion("app-versionName").get().requiredVersion
    val versionCode = libs.findVersion("app-versionCode").get().requiredVersion.toInt()
    val passportVersion = libs.findVersion("passport").get().requiredVersion
    val engineVersion = libs.findVersion("oonimkall").get().requiredVersion
    val isDebug = isDebugTaskRequested()
    val dist = distribution()
    val buildDirPath = layout.buildDirectory.get().asFile.absolutePath
    val languageTags = supportedLanguages.map {
        it.removePrefix("b+")
            .replace("+", "-")
            .replace(Regex("-r([A-Z]{2})"), "-$1")
    }

    // Shared across all platforms -> commonMain.
    tasks.register("generateSharedBuildConfig") {
        val outputDir = layout.buildDirectory.dir("generated/sharedBuildConfig/kotlin")
        inputs.property("versionName", versionName)
        inputs.property("versionCode", versionCode)
        inputs.property("passportVersion", passportVersion)
        inputs.property("engineVersion", engineVersion)
        inputs.property("supportedLanguages", languageTags)
        outputs.dir(outputDir)
        doLast {
            val dir = outputDir.get().asFile.resolve("org/ooni/probe")
            dir.mkdirs()
            val supportedLanguagesLiteral = languageTags.joinToString(", ") { "\"$it\"" }
            dir.resolve("SharedBuildConfig.kt").writeText(
                """
                |package org.ooni.probe
                |
                |object SharedBuildConfig {
                |    const val VERSION_NAME = "$versionName"
                |    const val VERSION_CODE = $versionCode
                |    const val PASSPORT_VERSION = "$passportVersion"
                |    const val ENGINE_VERSION = "$engineVersion"
                |    val SUPPORTED_LANGUAGES = listOf($supportedLanguagesLiteral)
                |}
                """.trimMargin(),
            )
        }
    }

    // Desktop-only -> desktopMain.
    tasks.register("generateDesktopBuildConfig") {
        val outputDir = layout.buildDirectory.dir("generated/desktopBuildConfig/kotlin")
        inputs.property("isDebug", isDebug)
        inputs.property("distribution", dist.name)
        inputs.property("buildDir", buildDirPath)
        outputs.dir(outputDir)
        doLast {
            val dir = outputDir.get().asFile.resolve("org/ooni/probe")
            dir.mkdirs()
            // BUILD_DIR is an absolute path baked in at build time; only consumed by debug builds
            // to place data/cache under composeApp/build/. Triple-quoted to survive Windows backslashes.
            dir.resolve("DesktopBuildConfig.kt").writeText(
                """
                |package org.ooni.probe
                |
                |object DesktopBuildConfig {
                |    const val IS_DEBUG = $isDebug
                |    const val DISTRIBUTION = "${dist.name}"
                |    const val BUILD_DIR = ${"\"\"\""}$buildDirPath${"\"\"\""}
                |}
                """.trimMargin(),
            )
        }
    }
}

private fun Project.registerDesktopTasks() {

    if (!file("src/main/Makefile").exists()) return

    val bundlesUpdater = distribution().bundlesSparkle || distribution().bundlesWinSparkle

    tasks.register("makeLibrary", Exec::class) {
        group = "ooni"
        description = "Build native libraries (NetworkTypeFinder and UpdateBridge)"
        if (bundlesUpdater) {
            dependsOn("setupSparkle")
        }
        workingDir = file("src/main")
        commandLine = if (bundlesUpdater) {
            listOf("make", "all")
        } else {
            listOf("make", "desktop-only")
        }

        inputs.files(fileTree("src/main/c") {
            include("*.m", "*.c")
        })
    }

    tasks.register("cleanLibrary", Exec::class) {
        group = "ooni"
        description = "Clean native library build artifacts"
        workingDir = file("src/main")
        commandLine = listOf("make", "clean")
    }
}

private fun Project.registerSparkleTask() {
    tasks.register("setupSparkle", SetupSparkleTask::class) {
        group = "setup"
        description =
            "Downloads Sparkle and extracts Sparkle.framework to the destination directory"
        onlyIf { distribution().bundlesSparkle }
        sparkleVersion.set(providers.gradleProperty("sparkleVersion").orElse("2.8.0"))
        destDir.set(
            providers.gradleProperty("sparkleExtractDir")
                .map { layout.projectDirectory.dir(it) }
                .orElse(layout.buildDirectory.dir("tmp/desktop/main/macos/")),
        )
    }

    tasks.register("generateSparkleAppCast", GenerateSparkleAppCastTask::class) {
        group = "setup"
        description = "Generates Sparkle appcast using the specified DMG file."
        onlyIf {
            if (!distribution().bundlesSparkle) {
                logger.info("Skipping generateSparkleAppCast: distribution=${distribution().name}")
                return@onlyIf false
            }
            val privateKeyFile = rootProject.file("certificates/sparkle_eddsa_private.pem")
            if (!privateKeyFile.exists()) {
                logger.error("Cannot generate Sparkle appcast: Private key file not found at ${privateKeyFile.absolutePath}")
                return@onlyIf false
            }
            true
        }
        if (distribution().bundlesSparkle) {
            dependsOn("setupSparkle")
        }

        sparkleVersion.set(providers.gradleProperty("sparkleVersion").orElse("2.8.0"))
        edKeyFile.set(rootProject.file("certificates/sparkle_eddsa_private.pem"))
        appCastFile.set("macos-appcast.xml")
        downloadUrlPrefix.set("https://distribution.ooni.org")

    }
}

private fun Project.registerWinSparkleTask() {
    tasks.register("setupWinSparkle", WinSparkleSetupTask::class) {
        group = "setup"
        description =
            "Downloads WinSparkle and extracts WinSparkle.dll to the destination directory"
        winSparkleVersion.set(providers.gradleProperty("winSparkleVersion").orElse("0.9.1"))
        destDir.set(
            providers.gradleProperty("winSparkleExtractDir")
                .map { layout.projectDirectory.dir(it) }
                .orElse(layout.projectDirectory.dir("src/main/resources/windows/")),
        )
    }
}

private fun Project.registerExtractMacOsNativeLibrariesTask() {
    tasks.register("extractMacOsNativeLibraries", ExtractMacOsNativeLibrariesTask::class) {
        group = "ooni"
        description = "Extracts darwin native libs (JNA, sqlite-jdbc, gojni, JavaFX) from runtime jars."

        configurations.findByName("runtimeClasspath")?.let { runtimeClasspath.from(it) }
        outputDir.set(layout.buildDirectory.dir("tmp/macos-native-libs"))
    }
}

private fun Project.registerVerifyStoreBundleTask() {
    tasks.register("verifyStoreBundle") {
        group = "verification"
        description = "Asserts store-distributed .pkg/.exe bundles contain no self-updater artifacts."
        onlyIf {
            if (!distribution().isAppStore) {
                logger.info("Skipping verifyStoreBundle: distribution=${distribution().name}")
                return@onlyIf false
            }
            true
        }
        val markers = forbiddenStoreBundleMarkers +
            if (distribution() == Distribution.MacAppStore) forbiddenMacAppStoreJavaFxMarkers else emptyList()
        val pkgDir = layout.buildDirectory.dir("compose/binaries/main/pkg")
        val exeDir = layout.buildDirectory.dir("compose/binaries/main/exe")
        doLast {
            val violations = mutableListOf<String>()
            var verifiedCount = 0

            pkgDir.orNull?.asFile?.listFiles { _, n -> n.endsWith(".pkg") }?.forEach { pkg ->
                verifiedCount++
                val entries = listPkgPayloadFiles(pkg)
                markers.forEach { marker ->
                    entries.filter { it.contains(marker, ignoreCase = true) }.forEach { entry ->
                        violations += "${pkg.name}: payload '$entry' matches forbidden marker '$marker'"
                    }
                }
            }

            exeDir.orNull?.asFile?.listFiles { _, n -> n.endsWith(".exe") }?.forEach { exe ->
                verifiedCount++
                val entries = listExeEntries(exe)
                markers.forEach { marker ->
                    entries.filter { it.contains(marker, ignoreCase = true) }.forEach { entry ->
                        violations += "${exe.name}: entry '$entry' matches forbidden marker '$marker'"
                    }
                }
            }

            if (verifiedCount == 0) {
                throw GradleException(
                    "verifyStoreBundle: no .pkg or .exe artifact found under " +
                        "${pkgDir.get().asFile} or ${exeDir.get().asFile}. " +
                        "Run packagePkg or packageExe first.",
                )
            }

            if (violations.isNotEmpty()) {
                throw GradleException(
                    "verifyStoreBundle failed (distribution=${distribution().name}):\n  - " +
                        violations.joinToString("\n  - "),
                )
            }
            logger.lifecycle("verifyStoreBundle: $verifiedCount artifact(s) clean (distribution=${distribution().name})")
        }
    }
}

/**
 * Lists payload file paths inside a macOS `.pkg` using `pkgutil`.
 * `pkgutil --payload-files` is a standard macOS tool.
 */
private fun Project.listPkgPayloadFiles(pkg: File): List<String> {
    val execOutput = providers.exec {
        commandLine("pkgutil", "--payload-files", pkg.absolutePath)
        isIgnoreExitValue = true
    }
    val exit = execOutput.result.get().exitValue
    val stdout = execOutput.standardOutput.asText.get()
    val stderr = execOutput.standardError.asText.get()
    if (exit != 0) {
        throw GradleException(
            "pkgutil --payload-files failed for ${pkg.name} (exit $exit). " +
                "Ensure the command is available (it ships with macOS).\n$stderr",
        )
    }
    return stdout.split("\n").filter { it.isNotBlank() }
}

/**
 * Lists archive entries inside a Windows `.exe` installer via 7-Zip's
 * `7z l -ba`. jpackage produces a WiX Burn bundle .exe; 7-Zip reads its
 * embedded payload so the caller can grep for forbidden markers.
 * 7-Zip is pre-installed on GitHub's windows-latest and ubuntu-latest runners.
 */
private fun Project.listExeEntries(exe: File): List<String> {
    val execOutput = providers.exec {
        commandLine("7z", "l", "-ba", exe.absolutePath)
        isIgnoreExitValue = true
    }
    val exit = execOutput.result.get().exitValue
    val stdout = execOutput.standardOutput.asText.get()
    val stderr = execOutput.standardError.asText.get()
    if (exit != 0) {
        throw GradleException(
            "7z l failed for ${exe.name} (exit $exit). " +
                "Install 7-Zip and ensure `7z` is on PATH.\n$stderr",
        )
    }
    // `7z l -ba` output: "DATE TIME ATTR SIZE COMPRESSED NAME"
    // Split on whitespace with a limit so the name field (which may contain spaces)
    // is kept intact.
    return stdout.split("\n").mapNotNull { line ->
        val parts = line.trim().split(Regex("\\s+"), limit = 6)
        parts.getOrNull(5)?.takeIf { it.isNotBlank() }
    }
}

private fun Project.registerAppImageTask() {
    tasks.register("packageAppImage", PackageAppImageTask::class) {
        group = "distribution"
        description = "Creates an AppImage for OONI Probe desktop application on Linux"

        // Depend on createDistributable
        dependsOn("createDistributable")


        // Set script location relative to root project
        scriptFile.set(rootProject.layout.projectDirectory.file("scripts/create-appimage.sh"))

        // Set project directory to root project
        projectDir.set(rootProject.layout.projectDirectory)

        // Set default output location - the actual version will be determined at execution time
        outputDir.set(
            rootProject.layout.projectDirectory.dir(
                "desktopApp/build/compose/binaries/main/appimage-workspace/"
            )
        )
    }
}

private fun Project.registerOONIDistributableTask() {
    tasks.register("createOONIDistributable") {
        group = "build"
        description = "Processes the createDistributable output (e.g., zip it or sign it)"
        dependsOn("createDistributable")
        onlyIf { OperatingSystem.current().isMacOsX }
        doLast {
            val distributableTask = tasks.named("createDistributable").get()


            // Access the output directory path
            val outputDir: File = distributableTask.outputs.files.singleFile

            // find a .app in output dir
            val appDirs = outputDir.listFiles { file ->
                file.isDirectory && file.name.endsWith(".app")
            } ?: emptyArray()

            if (appDirs.isNotEmpty()) {
                project.logger.lifecycle("Found .app: ${appDirs.joinToString { it.absolutePath }}")
            } else {
                project.logger.error("No .app found in ${outputDir.absolutePath}")
                // end task
                return@doLast
            }

            if (distribution().bundlesSparkle) {
                val sparkleFramework =
                    layout.buildDirectory.dir("tmp/desktop/main/macos/Sparkle.framework").get().asFile
                val appSparkleLocation = appDirs.first().resolve("Contents/app/resources")

                project.logger.lifecycle("Sparkle.framework location: ${sparkleFramework.absolutePath}")
                project.logger.lifecycle("Desired Sparkle.framework location: ${appSparkleLocation.absolutePath}")

                // Sign the Sparkle framework
                fun signSparkle(path: String) {
                    macOsCodeSign(sparkleFramework.resolve(path).absolutePath)
                }
                signSparkle("Versions/B/XPCServices/Installer.xpc")
                signSparkle("Versions/B/XPCServices/Downloader.xpc")
                signSparkle("Versions/B/Autoupdate")
                signSparkle("Versions/B/Updater.app")
                signSparkle("") // root folder

                // Remove existing Sparkle.framework in destination
                project.providers.exec {
                    commandLine(
                        "rm",
                        "-R",
                        appSparkleLocation.resolve("Sparkle.framework").absolutePath
                    )
                    isIgnoreExitValue = true // We don't care if the folder is not there
                }.result.get()
                // Copy to destination
                project.providers.exec {
                    commandLine(
                        "cp",
                        "-a",
                        sparkleFramework.absolutePath,
                        appSparkleLocation.absolutePath
                    )
                }.result.get()
            } else {
                project.logger.lifecycle("distribution=${distribution().name}: skipping Sparkle.framework bundling")
            }

            signBundledMacOsNativeLibraries(appDirs.first())

            // Sign the .app file
            macOsCodeSign(appDirs.first().absolutePath)
            reSignAppBundleForAppStore(appDirs.first())

            project.logger.lifecycle("Distributable output directory: ${outputDir.absolutePath}")
        }
    }
}

private fun Project.registerRemoveQuarantineTask() {
    tasks.register("removeProvisionProfileQuarantine") {
        group = "ooni"
        description = "Strips com.apple.quarantine xattr from embedded provision " +
            "profiles inside the packaged .app so App Store / TestFlight uploads " +
            "aren't rejected with error 91109."
        onlyIf { OperatingSystem.current().isMacOsX }
        doLast {
            val candidates = listOf(
                layout.buildDirectory.dir("compose/binaries/main/app"),
                layout.buildDirectory.dir("compose/binaries/main-release/app"),
            )
            val relativeTargets = listOf(
                "Contents/embedded.provisionprofile",
                "Contents/runtime/Contents/embedded.provisionprofile",
            )
            val appDirs = candidates.mapNotNull { it.orNull?.asFile }
                .flatMap { root ->
                    root.listFiles { f -> f.isDirectory && f.name.endsWith(".app") }
                        ?.toList() ?: emptyList()
                }
            if (appDirs.isEmpty()) {
                logger.info("removeProvisionProfileQuarantine: no .app bundle found; skipping")
                return@doLast
            }
            appDirs.forEach { app ->
                relativeTargets.forEach { rel ->
                    val file = app.resolve(rel)
                    if (!file.exists()) {
                        logger.info("removeProvisionProfileQuarantine: ${file.absolutePath} not found; skipping")
                        return@forEach
                    }
                    logger.lifecycle("removeProvisionProfileQuarantine: stripping xattr on ${file.absolutePath}")
                    providers.exec {
                        commandLine("xattr", "-d", "com.apple.quarantine", app.absolutePath)
                        isIgnoreExitValue = true
                    }.result.get()
                    providers.exec {
                        commandLine("xattr", "-cr", file.absolutePath)
                        isIgnoreExitValue = true
                    }.result.get()
                }
                signBundledMacOsNativeLibraries(app)
                macOsCodeSign(app.absolutePath)
                reSignAppBundleForAppStore(app)
            }
        }
    }
}

/**
 * jpackage's `codesign --deep` pass misses arbitrary dylibs under
 * `Contents/app/resources/`, so the native libraries bundled by
 * `prepareDesktopResources` (JNA dispatcher, sqlite-jdbc, gojni) arrive
 * either unsigned or signed by upstream rather than our Team ID. This
 * helper re-signs each copy with the app's identity so App Store Connect
 * validation and the sandbox library-validation pass accept them. Call
 * before the root `.app` is (re-)signed.
 */
private fun Project.signBundledMacOsNativeLibraries(appDir: File) {
    val resourcesRoot = appDir.resolve("Contents/app/resources")
    if (!resourcesRoot.isDirectory) return
    val libRoots = listOf("jna", "sqlite", "gojni", "javafx", "passport").map { resourcesRoot.resolve(it) }
        .filter { it.isDirectory }
    if (libRoots.isEmpty()) return
    val libraries = libRoots.flatMap { root ->
        root.walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".dylib") || it.name.endsWith(".jnilib")) }
            .toList()
    }
    if (libraries.isEmpty()) return
    val identity = resolveMacSigningIdentity() ?: run {
        logger.warn(
            "signBundledMacOsNativeLibraries: no mac signing identity available " +
                "(distribution=${distribution().name}); skipping ${libraries.size} libraries",
        )
        return
    }
    libraries.forEach { library ->
        logger.lifecycle("Signing bundled native library: ${library.absolutePath}")
        providers.exec {
            commandLine(
                "codesign",
                "-f",
                "-s",
                identity,
                "-o",
                "runtime",
                "--timestamp",
                library.absolutePath,
            )
        }.result.get().assertNormalExitValue()
    }
}

/**
 * Resolves the macOS codesign identity for the active distribution. App
 * Store builds configure the identity through the Compose Desktop DSL, so
 * `findProperty("compose.desktop.mac.signing.identity")` is null for them
 * — fall back to the distribution-specific constant. Direct builds still
 * use the project property so CI can inject an ad-hoc identity.
 */
private fun Project.resolveMacSigningIdentity(): String? {
    (project.findProperty("compose.desktop.mac.signing.identity") as? String)
        ?.takeIf { it.isNotBlank() }
        ?.let { return it }
    return distribution().macSigningIdentity
}

/**
 * Re-signs the outer `.app` with the App Store entitlements after nested
 * binaries (JNA dispatchers) have been re-signed. Necessary because:
 *
 * 1. jpackage signed the bundle, then we replaced the dispatchers' inner
 *    signatures, invalidating the bundle's resource hash tree.
 * 2. `macOsCodeSign` is a no-op for App Store builds (their identity comes
 *    from the Compose DSL, not from `compose.desktop.mac.*` properties),
 *    so App Store Connect sees a stale envelope that fails validation —
 *    the symptom is Apple reporting `app-sandbox` as missing from the
 *    main binary even though the plist has it.
 *
 * No `--deep` here: dispatchers and the nested JDK runtime are already
 * correctly signed, we only need to refresh the outer bundle binary.
 */
private fun Project.reSignAppBundleForAppStore(appDir: File) {
    val dist = distribution()
    if (!dist.requiresSandbox) return
    val identity = resolveMacSigningIdentity() ?: run {
        logger.warn(
            "reSignAppBundleForAppStore: no signing identity resolved for " +
                "distribution=${dist.name}; skipping ${appDir.name}",
        )
        return
    }
    val entitlements = project.file("macos/appstore/entitlements.plist")
    if (!entitlements.isFile) {
        logger.warn(
            "reSignAppBundleForAppStore: entitlements file missing at " +
                "${entitlements.absolutePath}; skipping re-sign",
        )
        return
    }
    logger.lifecycle("Re-signing App Store bundle with entitlements: ${appDir.absolutePath}")
    providers.exec {
        commandLine(
            "codesign",
            "-f",
            "-s",
            identity,
            "-o",
            "runtime",
            "--timestamp",
            "--entitlements",
            entitlements.absolutePath,
            appDir.absolutePath,
        )
    }.result.get().assertNormalExitValue()
}

private fun Project.macOsCodeSign(path: String) {
    val sign = project.findProperty("compose.desktop.mac.sign")
    if (sign != true && sign != "true") return
    val identity = project.findProperty("compose.desktop.mac.signing.identity") ?: run {
        project.logger.warn("Missing signing identity")
        return
    }

    project.logger.debug("Signing $path")
    project.providers.exec {
        commandLine(
            "codesign",
            "-f",
            "-s",
            identity,
            "-o",
            "runtime",
            "--timestamp",
            "--deep",
            "--preserve-metadata=entitlements",
            path
        )
    }.result.get()
}

private fun Project.registerResourceTasks(config: AppConfig) {
    tasks.register("copyBrandingToCommonResources") {
        group = "ooni"
        description = "Copy branding resources to common resources directory"
        doLast {
            val projectDir = project.projectDir.absolutePath
            copyRecursive(
                from = File(projectDir, "src/${config.folder}/res"),
                to = File(projectDir, "src/commonMain/res"),
            )
            copyRecursive(
                from = File(projectDir, "src/${config.folder}/composeResources"),
                to = File(projectDir, "src/commonMain/composeResources"),
            )
        }
    }

    tasks.register("cleanCopiedCommonResourcesToFlavor") {
        group = "ooni"
        description = "Clean copied common resources from flavor directories"
        doLast {
            val projectDir = project.projectDir.absolutePath

            deleteFilesFromGitIgnore("$projectDir/src/commonMain/res")
            deleteFilesFromGitIgnore("$projectDir/src/commonMain/resources")
            deleteFilesFromGitIgnore("$projectDir/src/commonMain/composeResources")
        }
    }
}

private fun Project.configureLibraryTaskDependencies() {
    afterEvaluate {
        tasks.findByName("preBuild")?.dependsOn("copyBrandingToCommonResources")

        // AGP 9 split this into a KMP library, which has no `preBuild` task. Hook the
        // branding copy ahead of the Android pre-build and the Compose/JVM resource
        // tasks so src/commonMain/res and src/commonMain/composeResources are populated
        // (with the active organization's branding) before anything consumes them.
        tasks.matching { task ->
            task.name == "androidPreBuild" ||
                task.name.contains("ComposeResources") ||
                task.name.startsWith("generateResourceAccessorsFor") ||
                task.name.startsWith("generateComposeResClass") ||
                (task.name.startsWith("merge") && task.name.endsWith("Resources")) ||
                task.name.endsWith("ProcessResources")
        }.configureEach {
            dependsOn("copyBrandingToCommonResources")
        }

        tasks.findByName("clean")
            ?.dependsOn("copyBrandingToCommonResources", "cleanCopiedCommonResourcesToFlavor")
    }
}

private fun Project.configureDesktopAppTaskDependencies() {
    // Wires compose.desktop packaging tasks (all created on :desktopApp) to Sparkle
    // setup and the OONI post-processing tasks. Everything referenced here lives on
    // :desktopApp, so no cross-project task wiring is needed; the only cross-project
    // link is appResourcesRootDir <- :composeApp:prepareDesktopResources, declared in
    // desktopApp/build.gradle.kts.
    afterEvaluate {
        if (distribution().bundlesWinSparkle) {
            // WinSparkle extracts to src/main/resources/windows/, consumed by
            // processResources and prepareDesktopResources (both on :desktopApp).
            tasks.findByName("processResources")?.dependsOn("setupWinSparkle")
            tasks.findByName("prepareDesktopResources")?.dependsOn("setupWinSparkle")
        }

        if (distribution().bundlesSparkle) {
            val sparkleConsumers = setOf(
                "runDistributable",
                "createDistributable",
                "packageDistributionForCurrentOS",
                "packageDmg",
            )
            tasks.matching { it.name in sparkleConsumers }.configureEach {
                dependsOn("setupSparkle")
            }

            tasks.findByName("setupSparkle")?.let { setup ->
                setup.mustRunAfter(tasks.matching { it.name == "processResources" })
            }
        }

        // Ensure createOONIDistributable runs after createDistributable and before any other task that depends on it
        val ooniDistributableTask = tasks.named("createOONIDistributable")
        tasks.findByName("packageDmg")?.dependsOn(ooniDistributableTask)
        tasks.findByName("packagePkg")?.dependsOn(ooniDistributableTask)
        tasks.findByName("packageDistributionForCurrentOS")?.dependsOn(ooniDistributableTask)
        tasks.findByName("runDistributable")?.dependsOn(ooniDistributableTask)

        // Finalize store-build packaging with an automatic audit of the produced
        // artifact. The verifier short-circuits on Direct distributions, so this
        // is safe to wire unconditionally.
        tasks.findByName("verifyStoreBundle")?.let { verify ->
            listOf("packagePkg", "packageExe").forEach { name ->
                tasks.findByName(name)?.finalizedBy(verify)
            }
        }

        tasks.findByName("removeProvisionProfileQuarantine")?.let { strip ->
            listOf("createDistributable", "createReleaseDistributable").forEach { name ->
                tasks.findByName(name)?.finalizedBy(strip)
            }
        }
    }
}

/**
 * Configures existing tasks with OONI-specific settings
 */
fun Project.configureTasks() {
    configureJavaExecTasks()
}

private fun Project.configureJavaExecTasks() {
    tasks.withType<JavaExec> {
        systemProperty(
            "java.library.path",
            layout.buildDirectory.dir("processedResources/desktop/main/macos")
                .get().asFile.absolutePath +
                layout.buildDirectory.dir("tmp/desktop/main/macos")
                    .get().asFile.absolutePath +
                File.pathSeparator +
                "$projectDir/src/desktopMain/resources/windows" +
                File.pathSeparator +
                "$projectDir/src/desktopMain/resources/macos" +
                File.pathSeparator +
                "$projectDir/src/desktopMain/resources/linux" +
                File.pathSeparator +
                System.getProperty("java.library.path"),
        )

        // Get desktop updates public key from project properties
        project.findProperty("desktopUpdatesPublicKey")?.let { key ->
            systemProperty("desktopUpdatesPublicKey", key)
        }
    }
}


/**
 * Configure tasks to delete files from .gitignore.
 * This version matches the original implementation from the build script.
 */
fun deleteFilesFromGitIgnore(folderPath: String) {
    val destinationFile = File(folderPath)
    destinationFile.listFiles()?.forEach { folder ->
        folder.listFiles()?.forEach { file ->
            if (file.name == ".gitignore") {
                file
                    .readText()
                    .lines()
                    .forEach { line ->
                        if (line.isNotEmpty()) {
                            println("Removing $line")
                            File(folder, line).deleteRecursively()
                        }
                    }.also {
                        file.delete()
                    }
            }
        }
    }
}
