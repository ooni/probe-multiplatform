package org.ooni.probe.core

import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NativeLibraryCacheTest {
    private val classpathDir = Files.createTempDirectory("core-native-classpath").toFile()
    private val cacheDir = Files.createTempDirectory("core-native-cache").toFile()

    @AfterTest
    fun cleanUp() {
        classpathDir.deleteRecursively()
        cacheDir.deleteRecursively()
    }

    private fun writeLibrary(content: String) {
        File(classpathDir, "natives/libfoo.so").apply { parentFile.mkdirs() }.writeText(content)
    }

    private fun cache(): File {
        val loader = URLClassLoader(arrayOf(classpathDir.toURI().toURL()), null)
        return loader.use { cachedNativeLibrary(it, "natives/libfoo.so", File(cacheDir, "foo/arch"))!! }
    }

    @Test
    fun extractsOnceAndReusesCachedCopy() {
        writeLibrary("v1")

        val first = cache()
        val firstModified = first.lastModified()
        Thread.sleep(20)
        val second = cache()

        assertEquals(first, second)
        assertEquals("v1", second.readText())
        assertEquals(firstModified, second.lastModified())
        // Only the library itself: no temp files or other entries left behind.
        assertEquals(listOf("libfoo.so"), first.parentFile.list()!!.toList())
    }

    @Test
    fun changedContentGetsNewDirectoryAndPrunesOldOne() {
        writeLibrary("v1")
        val old = cache()

        writeLibrary("v2")
        val new = cache()

        assertNotEquals(old.parentFile, new.parentFile)
        assertEquals("v2", new.readText())
        assertFalse(old.parentFile.exists())
        assertTrue(new.isFile)
    }

    @Test
    fun missingResourceReturnsNull() {
        val loader = URLClassLoader(arrayOf(classpathDir.toURI().toURL()), null)
        assertEquals(null, loader.use { cachedNativeLibrary(it, "natives/missing.so", File(cacheDir, "x")) })
    }
}
