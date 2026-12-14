package org.ooni.engine.securestorage

import co.touchlab.kermit.Logger
import org.ooni.engine.DeleteAllResult
import org.ooni.engine.DeleteResult
import org.ooni.engine.WriteResult

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference
import org.ooni.engine.SecureStorage

/**
 * Linux implementation of [org.ooni.engine.SecureStorage] using libsecret (Secret Service API).
 *
 * Stores credentials in GNOME Keyring / KDE Wallet via the freedesktop.org
 * Secret Service D-Bus interface, accessed through libsecret-1.
 *
 * Since libsecret does not provide a simple "list all passwords" function,
 * a key index entry is maintained to support [list] and [deleteAll].
 */
class LinuxSecureStorage(
    private val appId: String,
    baseSoftwareName: String,
) : SecureStorage {
    private val schemaName = "$appId.credentials"
    private val keyIndexKey = "__${baseSoftwareName}_key_index__"

    companion object {
        // Use newline as separator — null bytes are truncated by C string APIs
        private const val KEY_INDEX_SEPARATOR = "\n"
    }

    @Structure.FieldOrder("domain", "code", "message")
    class GError : Structure() {
        @JvmField var domain: Int = 0

        @JvmField var code: Int = 0

        @JvmField var message: String? = null
    }

    @Suppress("FunctionName")
    private interface LibSecret : Library {
        fun secret_schema_new(
            name: String,
            flags: Int,
            vararg attributes: Any?,
        ): Pointer

        fun secret_password_store_sync(
            schema: Pointer,
            collection: Pointer?,
            label: String,
            password: String,
            cancellable: Pointer?,
            error: PointerByReference?,
            vararg attributes: Any?,
        ): Boolean

        fun secret_password_lookup_sync(
            schema: Pointer,
            cancellable: Pointer?,
            error: PointerByReference?,
            vararg attributes: Any?,
        ): Pointer?

        fun secret_password_clear_sync(
            schema: Pointer,
            cancellable: Pointer?,
            error: PointerByReference?,
            vararg attributes: Any?,
        ): Boolean

        fun secret_password_free(password: Pointer?)

        fun secret_schema_unref(schema: Pointer)

        fun g_error_free(error: Pointer)

        companion object {
            val INSTANCE: LibSecret? =
                try {
                    Native.load("secret-1", LibSecret::class.java)
                } catch (_: UnsatisfiedLinkError) {
                    null
                } catch (_: Exception) {
                    null
                }

            const val SECRET_SCHEMA_ATTRIBUTE_STRING = 0
            const val SECRET_SCHEMA_NONE = 0
        }
    }

    private val lib: LibSecret? = LibSecret.INSTANCE

    private fun createSchema(lib: LibSecret): Pointer =
        lib.secret_schema_new(
            schemaName,
            LibSecret.SECRET_SCHEMA_NONE,
            "key",
            LibSecret.SECRET_SCHEMA_ATTRIBUTE_STRING,
            null,
        )

    override suspend fun read(key: String): String? {
        val lib = lib ?: return null
        val schema = createSchema(lib)
        try {
            val result = lib.secret_password_lookup_sync(schema, null, null, "key", key, null)
                ?: return null
            val value = result.getString(0)
            lib.secret_password_free(result)
            return value
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to read key '$key'" }
            return null
        } finally {
            lib.secret_schema_unref(schema)
        }
    }

    override suspend fun write(
        key: String,
        value: String,
    ): WriteResult {
        val lib = lib ?: return WriteResult.Error(key, "libsecret-1 is not available")
        val existed = read(key) != null
        val schema = createSchema(lib)
        val success: Boolean
        val errorRef = PointerByReference()
        try {
            success = lib.secret_password_store_sync(
                schema,
                null,
                "$appId: $key",
                value,
                null,
                errorRef,
                "key",
                key,
                null,
            )
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to write key '$key'" }
            return WriteResult.Error(key, "write failed: ${e.message}", e)
        } finally {
            lib.secret_schema_unref(schema)
        }

        return if (success) {
            updateIndex { add(key) }
            if (existed) WriteResult.Updated(key) else WriteResult.Created(key)
        } else {
            val errorMsg = errorRef.value?.let { ptr ->
                try {
                    val gerror = Structure.newInstance(GError::class.java, ptr)
                    gerror.read()
                    gerror.message
                } catch (_: Exception) {
                    null
                } finally {
                    try {
                        lib.g_error_free(ptr)
                    } catch (_: Exception) {
                    }
                }
            } ?: "write failed"
            Logger.w { "SecureStorage: failed to write key '$key': $errorMsg" }
            WriteResult.Error(key, errorMsg)
        }
    }

    override suspend fun exists(key: String): Boolean = read(key) != null

    override suspend fun delete(key: String): DeleteResult {
        val lib = lib ?: return DeleteResult.Error(key, "libsecret-1 is not available")
        val exists = read(key) != null
        if (!exists) {
            updateIndex { remove(key) }
            return DeleteResult.NotFound(key)
        }

        val schema = createSchema(lib)
        val cleared: Boolean
        val errorRef = PointerByReference()
        try {
            cleared = lib.secret_password_clear_sync(schema, null, null, "key", key, null)
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to delete key '$key'" }
            return DeleteResult.Error(key, e.message, e)
        } finally {
            lib.secret_schema_unref(schema)
        }

        return if (cleared) {
            updateIndex { remove(key) }
            DeleteResult.Deleted(key)
        } else {
            val errorMsg = errorRef.value?.let { ptr ->
                try {
                    val gerror = Structure.newInstance(GError::class.java, ptr)
                    gerror.read()
                    gerror.message
                } catch (_: Exception) {
                    null
                } finally {
                    try {
                        lib.g_error_free(ptr)
                    } catch (_: Exception) {
                    }
                }
            } ?: "delete failed"
            Logger.w { "SecureStorage: failed to delete key '$key': $errorMsg" }
            DeleteResult.Error(key, errorMsg)
        }
    }

    override suspend fun list(): List<String> = readIndex().toList()

    override suspend fun deleteAll(): DeleteAllResult {
        val lib = lib ?: return DeleteAllResult.Error("libsecret-1 is not available")
        val keys = readIndex()
        var hadError = false
        for (key in keys) {
            val dr = delete(key)
            if (dr is DeleteResult.Error) hadError = true
        }
        val indexSchema = createSchema(lib)
        try {
            lib.secret_password_clear_sync(indexSchema, null, null, "key", keyIndexKey, null)
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to clear index key" }
        } finally {
            lib.secret_schema_unref(indexSchema)
        }
        return if (hadError) {
            DeleteAllResult.Error("one or more deletions failed")
        } else {
            DeleteAllResult.DeletedCount(keys.size)
        }
    }

    private suspend fun readIndex(): Set<String> {
        val indexValue = read(keyIndexKey) ?: return emptySet()
        return indexValue.split(KEY_INDEX_SEPARATOR).filter { it.isNotEmpty() }.toSet()
    }

    private fun writeIndex(keys: Set<String>) {
        val lib = lib ?: return
        val schema = createSchema(lib)
        try {
            lib.secret_password_store_sync(
                schema,
                null,
                "$appId: $keyIndexKey",
                keys.joinToString(KEY_INDEX_SEPARATOR),
                null,
                null,
                "key",
                keyIndexKey,
                null,
            )
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to write index key" }
        } finally {
            lib.secret_schema_unref(schema)
        }
    }

    /** Reads the index, applies [block] to a mutable copy, and writes it back. */
    private suspend fun updateIndex(block: MutableSet<String>.() -> Unit) {
        val keys = readIndex().toMutableSet()
        keys.block()
        writeIndex(keys)
    }
}
