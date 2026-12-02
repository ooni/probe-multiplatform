import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.testing.Test
import org.gradle.internal.os.OperatingSystem
import java.io.File
import java.util.Properties

/**
 * Describes the desktop distribution channel. Replaces the old boolean
 * "is this an app store build" with a typed value so capability checks can
 * live on the enum and new channels can slot in without more booleans.
 *
 * Selected at configuration time via `-PdesktopDistribution=<cliValue>`.
 */
enum class Distribution(val cliValue: String) {
    Direct("direct"),
    MacAppStore("mac-appstore"),
    MicrosoftStore("ms-store"),
    ;

    val supportsSelfUpdate: Boolean get() = this == Direct
    val requiresSandbox: Boolean get() = this == MacAppStore
    val bundlesSparkle: Boolean get() = this == Direct
    val bundlesWinSparkle: Boolean get() = this == Direct
    val isAppStore: Boolean get() = this != Direct

    /**
     * Whether this distribution ships the embedded JavaFX [WebView]. The Mac
     * App Store enforces hardened-runtime library validation that JavaFX's
     * native libraries can't satisfy (they're unpacked unsigned at runtime,
     * and even pre-signing them is rejected), so [MacAppStore] builds drop
     * JavaFX entirely and open in-app links in the system browser instead.
     * Direct and Microsoft Store builds keep the embedded WebView — Windows
     * has no equivalent library-validation gate.
     */
    val bundlesJavaFx: Boolean get() = this != MacAppStore

    /**
     * Codesign identity used for distributions whose signing is driven by
     * the Compose Desktop DSL (not by the `compose.desktop.mac.signing.*`
     * project properties). Returned as the Common Name portion of the
     * certificate so `codesign -s <identity>` resolves it against the
     * keychain. `null` for distributions whose identity comes from project
     * properties or isn't code-signed at all.
     */
    val macSigningIdentity: String?
        get() = when (this) {
            MacAppStore -> "Open Observatory of Network Interference (OONI) ETS"
            else -> null
        }
}

/**
 * Resolve the active distribution from the `-PdesktopDistribution` property.
 *
 * Defaults to [Distribution.Direct]. Accepts the legacy value `appstore`
 * as a deprecated alias: it resolves to [Distribution.MacAppStore] on macOS
 * hosts and [Distribution.MicrosoftStore] on Windows hosts, mirroring how
 * Compose Desktop picks the current-OS package format.
 */
fun Project.distribution(): Distribution {
    val raw = findProperty("desktopDistribution")?.toString()?.trim()?.lowercase()
        ?: return Distribution.Direct

    Distribution.entries.firstOrNull { it.cliValue == raw }?.let { return it }

    if (raw == "appstore") {
        val os = OperatingSystem.current()
        logger.warn(
            "-PdesktopDistribution=appstore is deprecated. Use 'mac-appstore' or 'ms-store'.",
        )
        return when {
            os.isMacOsX -> Distribution.MacAppStore
            os.isWindows -> Distribution.MicrosoftStore
            else -> error(
                "-PdesktopDistribution=appstore is ambiguous on this host; " +
                    "pass mac-appstore or ms-store explicitly.",
            )
        }
    }

    error(
        "Unknown desktopDistribution=$raw; expected one of " +
            Distribution.entries.joinToString { it.cliValue } + " (or legacy 'appstore').",
    )
}

/**
 * Relative glob patterns for every desktop resource bundled solely to drive
 * self-updates (Sparkle/WinSparkle and the `updatebridge` JNI glue). Paths
 * are relative to `composeApp/src/desktopMain/resources/`.
 *
 * The same list is consumed twice: once by the resource-prep Sync to exclude
 * these files from store builds, and once by the `verifyStoreBundle` task to
 * confirm nothing matching them ended up inside a produced `.pkg` / `.exe`.
 * Adding a new update-related resource only requires extending this list.
 */
val desktopUpdateResourcePatterns: List<String> = listOf(
    "windows/WinSparkle.*",
    "windows/libwinpthread-1.dll",
    "windows/updatebridge.*",
    "windows/include/**",
    "macos/libupdatebridge.dylib",
)

/**
 * Filename fragments that must not appear in a store-distributed bundle.
 * Matched case-insensitively by [verifyStoreBundle] against the list of
 * files inside `.pkg` / `.exe` payloads. Kept separate from
 * [desktopUpdateResourcePatterns] because those are build-time glob paths
 * while these are substring markers we expect inside packaged archives
 * (framework dirs, signed helper tools, etc.).
 */
val forbiddenStoreBundleMarkers: List<String> = listOf(
    "Sparkle",
    "WinSparkle",
    "updatebridge",
    "libwinpthread",
)

/**
 * Substring markers that must not appear inside a Mac App Store bundle once
 * JavaFX is dropped from that channel (see [Distribution.bundlesJavaFx]).
 * Matched case-insensitively by `verifyStoreBundle`, in addition to
 * [forbiddenStoreBundleMarkers], only when the active distribution is
 * [Distribution.MacAppStore] — the Microsoft Store `.exe` still bundles
 * JavaFX, so these can't live in the shared list. Catches both the module
 * jars (`javafx-*.jar`) and the staged darwin natives
 * (`libprism_*`, `libglass`, `libjfxwebkit`, …).
 */
val forbiddenMacAppStoreJavaFxMarkers: List<String> = listOf(
    "javafx",
    "libprism",
    "libglass",
    "libjfxwebkit",
    "libjfxmedia",
)

/**
 * Check if F-Droid build task is requested.
 */
fun Project.isFdroidTaskRequested(): Boolean =
    gradle.startParameter.taskRequests
        .flatMap { it.args }
        .any { it.contains("Fdroid") }

/**
 * Check if the Xperimental build task is requested.
 */
fun Project.isXperimentalTaskRequested(): Boolean =
    gradle.startParameter.taskRequests
        .flatMap { it.args }
        .any { it.contains("Xperimental") }

/**
 * The Android flavor-specific source directory selected for the current
 * invocation. The new `com.android.kotlin.multiplatform.library` DSL doesn't
 * support Android product flavors, so the flavor-specific Android code (which
 * includes the `Instrumentation` expect/actual) lives in the KMP library and
 * is selected by task name — mirroring the existing `commonFullMain` /
 * `commonFdroidMain` selection. Only one license flavor may be assembled per
 * Gradle invocation.
 */
fun Project.selectedAndroidFlavorDir(): String =
    when {
        isFdroidTaskRequested() -> "androidFdroid"
        isXperimentalTaskRequested() -> "androidXperimental"
        else -> "androidFull"
    }

/**
 * Check if Debug build task is requested.
 *
 * Also treats the desktop screenshot capture tasks (`desktopCaptureScreens*`) as debug: they
 * reuse the `desktopTest` source set/classpath and seeded fixture, so they need the same debug
 * configuration as the tests they piggyback on.
 */
fun Project.isDebugTaskRequested(): Boolean {
    val isTaskDebug = gradle.startParameter.taskRequests
        .flatMap { it.args }
        .any {
            it.contains("Debug") ||
                it.contains("test", ignoreCase = true) ||
                it.contains("CaptureScreens", ignoreCase = true) ||
                (it.contains("run", ignoreCase = true) && !it.contains("Release", ignoreCase = true))
        }
    logger.info("isTaskDebug=$isTaskDebug")

    if (isTaskDebug) return true

    return try {
        val properties = Properties()
        properties.load(project.rootProject.file("local.properties").inputStream())
        logger.info("forceDebug=${properties["forceDebug"]}")
        properties["forceDebug"] == true || properties["forceDebug"] == "true"
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}

/**
 * Get the appropriate JavaFX suffix for the current OS and architecture.
 */
fun getJavaFxSuffix(): String {
    val os = OperatingSystem.current()
    val arch = System.getProperty("os.arch")
    return when {
        os.isMacOsX -> if (arch == "aarch64") "mac-aarch64" else "mac"
        os.isWindows -> "win"
        os.isLinux -> if (arch == "aarch64") "linux-aarch64" else "linux"
        else -> throw IllegalStateException("Unknown OS: $os")
    }
}

/**
 * Add a line to .gitignore if it doesn't already exist.
 */
fun ignoreCopiedFileIfNotIgnored(
    gitignorePath: String,
    lineToAdd: String,
) {
    val file = File(gitignorePath)
    if (!file.exists()) {
        file.createNewFile()
    }

    if (file.readLines().none { it == lineToAdd }) {
        file.appendText("\n$lineToAdd")
    }
}

/**
 * Copy files from one directory to another recursively.
 *
 * @param from The source directory.
 * @param to The destination directory.
 */
fun copyRecursive(
    from: File,
    to: File,
) {
    if (!from.exists()) {
        println("Source directory does not exist: $from")
        return
    }
    // Sorted so the generated .gitignore files have a stable order across filesystems.
    from.listFiles()?.sortedBy { it.name }?.forEach { file ->
        if (file.name != ".DS_Store") {
            if (file.isDirectory) {
                val newDir = File(to, file.name)
                newDir.mkdir()
                copyRecursive(file, newDir)
            } else {
                val destinationFile = File(to, file.name)
                if (destinationFile.exists()) {
                    destinationFile.delete()
                }
                if (!destinationFile.parentFile.exists()) {
                    destinationFile.parentFile.mkdirs()
                }
                file.copyTo(destinationFile).also {
                    ignoreCopiedFileIfNotIgnored(
                        to.absolutePath + "/.gitignore",
                        it.name,
                    )
                }
            }
        }
    }
}

/**
 * The per-OS desktop artifact of a native library from the version catalog: `<prefix>-macos`,
 * `<prefix>-windows` or `<prefix>-linux` for the OS running the build (e.g. `oonimkall-desktop`,
 * `passport`).
 */
fun Project.desktopNativeLibrary(prefix: String): Provider<MinimalExternalModuleDependency> {
    val os = OperatingSystem.current()
    val suffix = when {
        os.isMacOsX -> "macos"
        os.isWindows -> "windows"
        os.isLinux -> "linux"
        else -> error("Unsupported OS for $prefix desktop: $os")
    }
    return extensions
        .getByType(VersionCatalogsExtension::class.java)
        .named("libs")
        .findLibrary("$prefix-$suffix")
        .get()
}

/**
 * Opt-ins shared by every source set of the Kotlin Multiplatform modules (`:probeCore`,
 * `:probeCoreTesting`, `:composeApp`). Use as
 * `sourceSets.all { languageSettings { sharedOptIns.forEach(::optIn) } }`.
 */
val sharedOptIns: List<String> = listOf(
    "kotlin.ExperimentalStdlibApi",
    "kotlin.io.encoding.ExperimentalEncodingApi",
    "kotlin.time.ExperimentalTime",
    "kotlin.uuid.ExperimentalUuidApi",
    "kotlinx.cinterop.ExperimentalForeignApi",
    "kotlinx.coroutines.DelicateCoroutinesApi",
    "kotlinx.coroutines.ExperimentalCoroutinesApi",
    "kotlinx.coroutines.FlowPreview",
)

/**
 * Test task setup shared by the Kotlin Multiplatform modules: only `*Test` classes run, so
 * commonTest/desktopTest helpers (factories, file-facade `*Kt` classes, `$Companion`) are not
 * reported by JUnit as InvalidTestClassError, and test stdout is printed.
 */
fun Project.configureTestTasks() {
    tasks.withType(Test::class.java).configureEach {
        filter {
            includeTestsMatching("*Test")
            isFailOnNoMatchingTests = false
        }
        testLogging {
            showStandardStreams = true
        }
    }
}
