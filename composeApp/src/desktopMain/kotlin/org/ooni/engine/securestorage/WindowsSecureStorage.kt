package org.ooni.engine.securestorage

import co.touchlab.kermit.Logger
import org.ooni.engine.DeleteAllResult
import org.ooni.engine.DeleteResult
import org.ooni.engine.WriteResult

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import org.ooni.engine.SecureStorage

/**
 * Windows implementation of [SecureStorage] using the Credential Manager API.
 *
 * Stores credentials via advapi32.dll (CredWriteW, CredReadW, CredDeleteW,
 * CredEnumerateW, CredFree). All target names are prefixed with [targetPrefix]
 * to namespace entries.
 */
class WindowsSecureStorage(
    baseSoftwareName: String,
) : SecureStorage {
    private val targetPrefix = "$baseSoftwareName/"

    companion object {
        private const val CRED_TYPE_GENERIC = 1
        private const val CRED_PERSIST_LOCAL_MACHINE = 2
        private const val ERROR_NOT_FOUND = 1168
    }

    @Structure.FieldOrder(
        "Flags",
        "Type",
        "TargetName",
        "Comment",
        "LastWritten",
        "CredentialBlobSize",
        "CredentialBlob",
        "Persist",
        "AttributeCount",
        "Attributes",
        "TargetAlias",
        "UserName",
    )
    @Suppress("ktlint:standard:property-naming")
    class CREDENTIAL : Structure() {
        @JvmField var Flags: Int = 0

        @JvmField var Type: Int = 0

        @JvmField var TargetName: WString? = null

        @JvmField var Comment: WString? = null

        @JvmField var LastWritten: WinBase.FILETIME = WinBase.FILETIME()

        @JvmField var CredentialBlobSize: Int = 0

        @JvmField var CredentialBlob: Pointer? = null

        @JvmField var Persist: Int = 0

        @JvmField var AttributeCount: Int = 0

        @JvmField var Attributes: Pointer? = null

        @JvmField var TargetAlias: WString? = null

        @JvmField var UserName: WString? = null
    }

    @Suppress("FunctionName")
    private interface Advapi32 : StdCallLibrary {
        fun CredWriteW(
            credential: CREDENTIAL,
            flags: Int,
        ): Boolean

        fun CredReadW(
            targetName: String,
            type: Int,
            flags: Int,
            credential: Array<Pointer?>,
        ): Boolean

        fun CredDeleteW(
            targetName: String,
            type: Int,
            flags: Int,
        ): Boolean

        fun CredEnumerateW(
            filter: String?,
            flags: Int,
            count: IntArray,
            credentials: Array<Pointer?>,
        ): Boolean

        fun CredFree(buffer: Pointer?)

        companion object {
            val INSTANCE: Advapi32 =
                Native.load("advapi32", Advapi32::class.java, W32APIOptions.UNICODE_OPTIONS)
        }
    }

    private val lib = Advapi32.INSTANCE

    private fun targetName(key: String): String = "$targetPrefix$key"

    override suspend fun read(key: String): String? {
        val pCredential = arrayOfNulls<Pointer>(1)
        val success = lib.CredReadW(targetName(key), CRED_TYPE_GENERIC, 0, pCredential)
        if (!success || pCredential[0] == null) return null

        try {
            val cred = Structure.newInstance(CREDENTIAL::class.java, pCredential[0]!!)
            cred.read()
            if (cred.CredentialBlob == null) return null
            if (cred.CredentialBlobSize == 0) return ""
            val bytes = cred.CredentialBlob!!.getByteArray(0, cred.CredentialBlobSize)
            return String(bytes, Charsets.UTF_16LE)
        } finally {
            lib.CredFree(pCredential[0])
        }
    }

    override suspend fun write(
        key: String,
        value: String,
    ): WriteResult {
        val bytes = value.toByteArray(Charsets.UTF_16LE)
        val blobMemory = Memory(bytes.size.toLong())
        blobMemory.write(0, bytes, 0, bytes.size)

        val cred = CREDENTIAL()
        cred.Flags = 0
        cred.Type = CRED_TYPE_GENERIC
        cred.TargetName = WString(targetName(key))
        cred.CredentialBlobSize = bytes.size
        cred.CredentialBlob = blobMemory
        cred.Persist = CRED_PERSIST_LOCAL_MACHINE
        cred.UserName = null

        return try {
            val existed = exists(key)
            val ok = lib.CredWriteW(cred, 0)
            if (!ok) {
                val errCode = Native.getLastError()
                Logger.w { "SecureStorage: failed to write key '$key' (win32err=$errCode)" }
                return WriteResult.Error(key, "write failed: win32err=$errCode")
            }
            if (existed) WriteResult.Updated(key) else WriteResult.Created(key)
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to write key '$key'" }
            WriteResult.Error(key, "write failed: ${e.message}", e)
        }
    }

    override suspend fun exists(key: String): Boolean = read(key) != null

    override suspend fun delete(key: String): DeleteResult =
        try {
            val ok = lib.CredDeleteW(targetName(key), CRED_TYPE_GENERIC, 0)
            if (ok) {
                DeleteResult.Deleted(key)
            } else {
                val errCode = Native.getLastError()
                if (errCode == ERROR_NOT_FOUND) {
                    DeleteResult.NotFound(key)
                } else {
                    Logger.w { "SecureStorage: failed to delete key '$key' (win32err=$errCode)" }
                    DeleteResult.Error(key, "delete failed: win32err=$errCode")
                }
            }
        } catch (e: Exception) {
            Logger.w(e) { "SecureStorage: failed to delete key '$key'" }
            DeleteResult.Error(key, "delete failed: ${e.message}", e)
        }

    override suspend fun list(): List<String> {
        val count = intArrayOf(0)
        val pCredentials = arrayOfNulls<Pointer>(1)
        val filter = "$targetPrefix*"

        val success = lib.CredEnumerateW(filter, 0, count, pCredentials)
        if (!success || pCredentials[0] == null || count[0] == 0) return emptyList()

        try {
            val credPointers = pCredentials[0]!!.getPointerArray(0, count[0])
            return credPointers.mapNotNull { ptr ->
                val cred = Structure.newInstance(CREDENTIAL::class.java, ptr)
                cred.read()
                cred.TargetName?.toString()?.removePrefix(targetPrefix)
            }
        } finally {
            lib.CredFree(pCredentials[0])
        }
    }

    override suspend fun deleteAll(): DeleteAllResult {
        val keys = list()
        var hadError = false
        for (key in keys) {
            val dr = delete(key)
            if (dr is DeleteResult.Error) hadError = true
        }
        return if (hadError) DeleteAllResult.Error("one or more deletions failed") else DeleteAllResult.DeletedCount(keys.size)
    }
}
