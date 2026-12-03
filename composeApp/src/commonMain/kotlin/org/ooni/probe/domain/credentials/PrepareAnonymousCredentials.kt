package org.ooni.probe.domain.credentials

import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.ooni.probe.data.models.Credential
import org.ooni.probe.data.models.Manifest
import kotlin.coroutines.CoroutineContext

class PrepareAnonymousCredentials(
    private val getManifest: () -> Flow<Manifest?>,
    private val retrieveManifest: suspend () -> Manifest?,
    private val getCredential: suspend () -> Credential?,
    private val registerUser: suspend (String, String) -> Credential?,
    private val migrateCredential: suspend (Credential, String) -> Credential? = { credential, _ -> credential },
    private val clearCredential: suspend () -> Unit = {},
    private val clearManifest: suspend () -> Unit = {},
    private val backgroundContext: CoroutineContext,
    private val getProtocolVersion: () -> String,
) {
    /**
     * Serialises registration. Reconnect triggers and the background run task can both ask for
     * credentials at once; without this, two callers would each see "no credential" and register
     * twice. Waiting rather than dropping the second caller is deliberate - once the first
     * finishes, the second finds the stored credential and returns it instead of a spurious null.
     */
    private val mutex = Mutex()

    suspend operator fun invoke(): Credential? =
        withContext(backgroundContext) {
            mutex.withLock { register() }
        }

    private suspend fun register(): Credential? {
        return try {
            val existingCredential = getCredential()
            if (existingCredential != null) {
                val migratedCredential = migrateIfNeeded(existingCredential)
                if (migratedCredential != null) {
                    return migratedCredential
                }
                Logger.w("Migration failed for existing credential, proceeding to register new credential")
            }

            Logger.i("No existing credential found, proceeding with registration")

            val manifest = getOrRetrieveManifest()
            if (manifest == null) {
                Logger.i("No manifest available for user registration")
                return null
            }

            val publicParameters = manifest.manifest.publicParameters
            val manifestVersion = manifest.meta.version

            Logger.i("Registering user with manifest version: $manifestVersion")

            val credential = registerUser(publicParameters, manifestVersion)
            if (credential == null) {
                Logger.i("User registration failed: registerUser returned null credential")
            } else {
                Logger.i("User registered successfully: credential obtained")
            }
            credential
        } catch (e: Exception) {
            Logger.e("Failed to register user with manifest", e)
            null
        }
    }

    private suspend fun migrateIfNeeded(existingCredential: Credential): Credential? {
        Logger.i("User already has credential, checking if migration is needed")
        val protocolVersion = getProtocolVersion()
        if (!isVersionLessThan(protocolVersion, MIGRATION_TARGET_VERSION)) return existingCredential

        Logger.i("Protocol version ($protocolVersion) is less than $MIGRATION_TARGET_VERSION, checking manifest for migration")
        val cachedManifest = getManifest().first() ?: return existingCredential

        val migrated = migrateCredential(existingCredential, cachedManifest.manifest.publicParameters)
        if (migrated != null) {
            Logger.i("Credential successfully migrated")
            return migrated
        }

        Logger.w("Failed to migrate credential with manifest public parameters, clearing cached manifest and credential")
        clearCredential()
        clearManifest()
        return null
    }

    private fun isVersionLessThan(
        version: String,
        targetVersion: String,
    ): Boolean {
        val versionParts = version.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val targetParts = targetVersion.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }

        val maxLength = maxOf(versionParts.size, targetParts.size)
        for (i in 0 until maxLength) {
            val vPart = versionParts.getOrElse(i) { 0 }
            val tPart = targetParts.getOrElse(i) { 0 }
            if (vPart < tPart) return true
            if (vPart > tPart) return false
        }
        return false
    }

    private companion object {
        const val MIGRATION_TARGET_VERSION = "0.2.0"
    }

    private suspend fun getOrRetrieveManifest(): Manifest? {
        val cached = getManifest().first()
        if (cached != null) {
            Logger.d("Using cached manifest")
            return cached
        }
        Logger.i("No cached manifest found, retrieving manifest from API")
        val retrieved = retrieveManifest()
        if (retrieved == null) {
            Logger.i("Failed to retrieve manifest from API")
        } else {
            Logger.i("Successfully retrieved manifest from API")
        }
        return retrieved
    }
}
