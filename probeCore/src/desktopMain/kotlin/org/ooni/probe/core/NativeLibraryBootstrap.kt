package org.ooni.probe.core

import co.touchlab.kermit.Logger
import java.io.File
import java.io.InputStream
import java.net.JarURLConnection
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

private data class BundledNativeLibrary(
    val dirName: String,
    // Location of the library inside the dependency jars, given a `<os>-<arch>` value
    // (`darwin`/`linux`/`win32` combined with `aarch64`/`x86-64`), e.g. `linux-x86-64`.
    // Returns null if this library isn't published for the given platform.
    val classpathResource: (arch: String) -> String?,
    val additionalFiles: List<String> = emptyList(),
    val staticProperties: Map<String, String> = emptyMap(),
    val onResolved: (dir: File, file: File) -> Unit,
)

// All four bundled libraries follow the same filename convention across platforms:
// `lib<name>.dylib` on macOS, `lib<name>.so` on Linux, and `<name>.dll` (no "lib" prefix) on
// Windows - verified against the real JNA, sqlite-jdbc, oonimkall, and passport jars.
private fun nativeLibFileName(
    name: String,
    arch: String,
) = when (arch.substringBefore('-')) {
    "darwin" -> "lib$name.dylib"
    "linux" -> "lib$name.so"
    "win32" -> "$name.dll"
    else -> error("Unsupported architecture: $arch")
}

private val bundledNativeLibraries = listOf(
    BundledNativeLibrary(
        dirName = "jna",
        staticProperties = mapOf("jna.nounpack" to "true", "jna.nosys" to "true"),
        classpathResource = { arch -> "com/sun/jna/$arch/${nativeLibFileName("jnidispatch", arch)}" },
        onResolved = { dir, _ -> System.setProperty("jna.boot.library.path", dir.absolutePath) },
    ),
    BundledNativeLibrary(
        dirName = "sqlite",
        classpathResource = { arch ->
            val (os, cpu) = arch.split("-", limit = 2)
            val sqliteOs = when (os) {
                "darwin" -> "Mac"
                "linux" -> "Linux"
                "win32" -> "Windows"
                else -> error("Unsupported architecture: $arch")
            }
            "org/sqlite/native/$sqliteOs/${cpu.replace("-", "_")}/${nativeLibFileName("sqlitejdbc", arch)}"
        },
        onResolved = { dir, file ->
            System.setProperty("org.sqlite.lib.path", dir.absolutePath)
            System.setProperty("org.sqlite.lib.name", file.name)
        },
    ),
    BundledNativeLibrary(
        dirName = "gojni",
        classpathResource = { arch ->
            val (os, cpu) = arch.split("-", limit = 2)
            val abi = if (cpu == "aarch64") "arm64" else "amd64"
            "jniLibs/$abi/${nativeLibFileName("gojni", arch)}"
        },
        onResolved = { dir, file ->
            System.setProperty("ooni.gojni.boot.library.path", dir.absolutePath)
            System.setProperty("ooni.gojni.boot.library.name", file.name)
        },
    ),
    BundledNativeLibrary(
        dirName = "passport",
        // Published per-OS: macOS ships one universal binary, Linux/Windows ship per-arch ones
        // (and Windows only ships x86-64).
        classpathResource = { arch ->
            when (arch.substringBefore('-')) {
                "darwin" -> "darwin-universal/${nativeLibFileName("uniffi_ooniprobe", arch)}"
                "linux" -> "$arch/${nativeLibFileName("uniffi_ooniprobe", arch)}"
                "win32" -> "win32-x86-64/${nativeLibFileName("uniffi_ooniprobe", arch)}"
                else -> null
            }
        },
        onResolved = { dir, _ -> prependPathProperty("jna.library.path", dir) },
    ),
)

/**
 * Points the native loaders (JNA, sqlite-jdbc, gojni, passport) at the bundled native libraries.
 *
 * With a [resourcesDirectory] (the packaged desktop app), the libraries are used in place. Without
 * one (e.g. the CLI distribution), they are copied out of the dependency jars into a persistent
 * per-user cache ([nativeCacheDirectory]) once, and reused by later runs.
 */
fun configureBundledNativeLibraries(
    resourcesDirectory: File? = System.getProperty("compose.application.resources.dir")?.let(::File),
    cacheDirectory: File = nativeCacheDirectory(),
): NativeRuntimeBootstrapResult {
    val architecture = hostArchitecture() ?: return NativeRuntimeBootstrapResult(emptyList())
    if (resourcesDirectory == null) {
        return configureFromClasspath(architecture, cacheDirectory)
    }
    val osFamily = architecture.substringBefore('-')
    val root = resourcesDirectory
    val applied = bundledNativeLibraries.mapNotNull { library ->
        val directory = sequenceOf(architecture, osFamily)
            .map { File(root, "${library.dirName}/$it") }
            .firstOrNull(File::isDirectory)
            ?: return@mapNotNull null
        val resource = library.classpathResource(architecture) ?: return@mapNotNull null
        val file = File(directory, resource.substringAfterLast('/')).takeIf(File::isFile) ?: return@mapNotNull null
        val missing = library.additionalFiles.filterNot { File(directory, it).isFile }
        if (missing.isNotEmpty()) Logger.w("configureBundledNativeLibraries: ${library.dirName} missing $missing")
        library.staticProperties.forEach(System::setProperty)
        library.onResolved(directory, file)
        library.dirName
    }
    Logger.i("configureBundledNativeLibraries: applied $applied")
    return NativeRuntimeBootstrapResult(applied)
}

private fun hostArchitecture(): String? {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val osFamily = when {
        osName.contains("mac") -> "darwin"
        osName.contains("linux") -> "linux"
        osName.contains("windows") -> "win32"
        else -> return null
    }
    return when (System.getProperty("os.arch").orEmpty().lowercase()) {
        "aarch64", "arm64" -> "$osFamily-aarch64"
        "x86_64", "amd64" -> "$osFamily-x86-64"
        else -> osFamily
    }
}

private var classpathApplied: NativeRuntimeBootstrapResult? = null

// No resources directory (e.g. the CLI distribution): use the libraries bundled inside the
// dependency jars, cached on disk as `<cache>/<dirName>/<arch>/<checksum>/<fileName>`.
private fun configureFromClasspath(
    architecture: String,
    cacheDirectory: File,
): NativeRuntimeBootstrapResult {
    classpathApplied?.let { return it }
    val classLoader = object {}.javaClass.classLoader
    val cacheRoot = cacheDirectory.takeIf { it.mkdirs() || it.isDirectory }?.takeIf(File::canWrite)
        ?: File(System.getProperty("java.io.tmpdir"), "ooniprobe-natives-${System.getProperty("user.name")}").also {
            Logger.w("configureBundledNativeLibraries: ${cacheDirectory.absolutePath} not writable, using $it")
        }
    val applied = bundledNativeLibraries.mapNotNull { library ->
        val resource = library.classpathResource(architecture) ?: return@mapNotNull null
        val file = try {
            cachedNativeLibrary(classLoader, resource, File(cacheRoot, "${library.dirName}/$architecture"))
        } catch (e: Exception) {
            Logger.w("configureBundledNativeLibraries: could not cache ${library.dirName}", e)
            null
        } ?: return@mapNotNull null
        library.staticProperties.forEach(System::setProperty)
        library.onResolved(file.parentFile, file)
        library.dirName
    }
    Logger.i("configureBundledNativeLibraries: applied $applied from ${cacheRoot.absolutePath}")
    return NativeRuntimeBootstrapResult(applied).also { classpathApplied = it }
}

/**
 * Returns the cached copy of classpath [resource] under [libraryCacheDir], extracting it first if
 * this exact content isn't cached yet. The copy lives in a sub-directory named after the content's
 * CRC-32, so a changed library gets a new directory and never overwrites one another process may
 * have loaded. Extraction writes a temp file and renames it, so concurrent runs are safe.
 */
internal fun cachedNativeLibrary(
    classLoader: ClassLoader,
    resource: String,
    libraryCacheDir: File,
): File? {
    val url = classLoader.getResource(resource) ?: return null
    val fileName = resource.substringAfterLast('/')
    // Jar entries store their CRC, so no decompression is needed to find the cache key.
    val checksum = (url.openConnection() as? JarURLConnection)?.jarEntry?.crc?.takeIf { it >= 0 }
        ?: url.openStream().use(::crc32)
    val key = checksum.toString(16).padStart(8, '0')
    val target = File(libraryCacheDir, "$key/$fileName")
    if (!target.isFile) {
        target.parentFile.mkdirs()
        val temp = Files.createTempFile(target.parentFile.toPath(), "$fileName.", ".tmp")
        try {
            url.openStream().use { Files.copy(it, temp, StandardCopyOption.REPLACE_EXISTING) }
            try {
                Files.move(temp, target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            Logger.i("configureBundledNativeLibraries: cached $fileName in ${target.parentFile}")
        } finally {
            Files.deleteIfExists(temp)
        }
    }
    pruneOtherVersions(libraryCacheDir, keep = key)
    return target
}

private fun crc32(input: InputStream): Long {
    val crc = CRC32()
    val buffer = ByteArray(1 shl 16)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) return crc.value
        crc.update(buffer, 0, read)
    }
}

// Best effort: drop cached copies of other versions of this library. Failures (e.g. a DLL still
// loaded by another process on Windows) are ignored; the next run retries.
private fun pruneOtherVersions(
    libraryCacheDir: File,
    keep: String,
) {
    libraryCacheDir.listFiles()?.filter { it.isDirectory && it.name != keep }?.forEach { it.deleteRecursively() }
}

/**
 * Per-user cache for native libraries extracted from the classpath. Override with the
 * `ooni.natives.cache.dir` system property.
 */
fun nativeCacheDirectory(): File {
    System.getProperty("ooni.natives.cache.dir")?.takeIf { it.isNotBlank() }?.let { return File(it) }
    val home = System.getProperty("user.home").orEmpty()
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val base = when {
        osName.contains("mac") -> File(home, "Library/Caches/org.ooni.probe")
        osName.contains("windows") ->
            File(System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Local", "ooniprobe")
        else -> File(System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.cache", "ooniprobe")
    }
    return File(base, "natives")
}

private fun prependPathProperty(
    name: String,
    directory: File,
) {
    val separator = File.pathSeparator
    val existing = System.getProperty(name).orEmpty()
    if (directory.absolutePath !in existing.split(separator)) {
        System.setProperty(name, if (existing.isEmpty()) directory.absolutePath else "${directory.absolutePath}$separator$existing")
    }
}
