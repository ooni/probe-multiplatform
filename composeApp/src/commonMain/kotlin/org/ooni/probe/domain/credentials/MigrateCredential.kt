package org.ooni.probe.domain.credentials

import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Result
import org.ooni.engine.models.Success
import org.ooni.passport.PassportGetProbeId
import org.ooni.passport.models.PassportException
import org.ooni.probe.data.models.Credential
import org.ooni.probe.data.models.Manifest
import kotlin.coroutines.CoroutineContext

/**
 * Migrates a stored credential to the passport library's current format.
 * Stores no version state, so future protocol bumps need no app changes.
 *
 * 1. Format check: if the credential decodes locally, it is current. Stop.
 * 2. Version check: skip if the library protocol is older than the manifest's `protocol_version`.
 * 3. Migrate with the manifest's public parameters.
 * 4. Confirm the result decodes as current, store it, and read it back.
 *
 * See `userauth_migrate_credential` in ooni/ooniprobe-rs `ooniprobe-passport/src/userauth.rs`.
 */
class MigrateCredential(
    private val userAuthMigrateCredential: suspend (
        credential: String,
        publicParams: String,
    ) -> Result<String, PassportException>,
    private val passportGetProbeId: PassportGetProbeId,
    private val getManifest: () -> Flow<Manifest?>,
    private val getCredential: suspend () -> Credential?,
    private val setCredential: suspend (Credential) -> Boolean,
    private val clearCredential: suspend () -> Unit,
    private val clearManifest: suspend () -> Unit,
    private val getProtocolVersion: () -> String,
    private val backgroundContext: CoroutineContext,
) {
    /** @return the credential to use, or null if it was unusable and got cleared. */
    suspend operator fun invoke(credential: Credential): Credential? = withContext(backgroundContext) { migrateIfNeeded(credential) }

    private suspend fun migrateIfNeeded(credential: Credential): Credential? {
        when (val format = checkFormat(credential.credential)) {
            Format.Current -> return credential
            Format.NotCurrent -> Unit
            is Format.Unknown -> {
                Logger.w("Could not check credential format, keeping credential", format.reason)
                return credential
            }
        }

        val manifest = getManifest().first()
        if (manifest == null) {
            Logger.i("Credential is not in the current format, but no manifest is cached yet; postponing migration")
            return credential
        }

        val libraryProtocol = getProtocolVersion()
        val serverProtocol = manifest.meta.protocolVersion
        if (libraryProtocol.isBlank()) {
            Logger.w("Passport library reported no protocol version; postponing migration")
            return credential
        }
        if (serverProtocol != null && isVersionLessThan(libraryProtocol, serverProtocol)) {
            Logger.w(
                "Passport library protocol ($libraryProtocol) is older than the server's ($serverProtocol); " +
                    "skipping migration until the app is updated",
            )
            return credential
        }

        Logger.i("Migrating credential to passport protocol $libraryProtocol (server: ${serverProtocol ?: "unknown"})")
        return when (val result = userAuthMigrateCredential(credential.credential, manifest.manifest.publicParameters)) {
            is Success -> confirmAndStore(credential, result.value)
            is Failure -> handleFailure(credential, result.reason)
        }
    }

    private suspend fun confirmAndStore(
        original: Credential,
        migratedValue: String,
    ): Credential? {
        if (migratedValue == original.credential) {
            // Unexpected: the input was not current. Leave storage alone.
            Logger.w("Migration returned the credential unchanged; keeping it")
            return original
        }
        if (checkFormat(migratedValue) != Format.Current) {
            Logger.e("Migrated credential does not decode in the current format; keeping the original")
            return original
        }

        val migrated = original.copy(credential = migratedValue)
        if (!setCredential(migrated)) {
            Logger.w("Migrated credential but failed to store it")
            return null
        }
        if (getCredential() != migrated) {
            // Use it for this run; the next start retries.
            Logger.w("Stored credential does not match the migrated one after writing")
        } else {
            Logger.i("Credential migrated and confirmed in storage")
        }
        return migrated
    }

    private suspend fun handleFailure(
        credential: Credential,
        reason: PassportException,
    ): Credential? =
        when (reason) {
            // Bad public parameters: refetch the manifest, keep the credential.
            is PassportException.BinaryDecodeError -> {
                Logger.e("Credential migration failed decoding manifest public parameters; clearing manifest", reason)
                clearManifest()
                credential
            }

            // Unusable credential: clear it so a new one is registered.
            is PassportException.InvalidCredential,
            is PassportException.Base64DecodeError,
            -> {
                Logger.e("Stored credential cannot be migrated; clearing it", reason)
                clearCredential()
                null
            }

            else -> {
                Logger.e("Credential migration failed; keeping credential and retrying next time", reason)
                credential
            }
        }

    /** `get_probe_id` decodes only the current format; the network values are unused. */
    private fun checkFormat(credentialValue: String): Format =
        when (val result = passportGetProbeId.getProbeId(credentialValue, FORMAT_CHECK_ASN, FORMAT_CHECK_CC)) {
            is Success -> Format.Current
            is Failure -> when (result.reason) {
                is PassportException.BinaryDecodeError,
                is PassportException.Base64DecodeError,
                -> Format.NotCurrent
                else -> Format.Unknown(result.reason)
            }
        }

    private sealed interface Format {
        data object Current : Format

        data object NotCurrent : Format

        data class Unknown(
            val reason: PassportException,
        ) : Format
    }

    private companion object {
        const val FORMAT_CHECK_ASN = "AS0"
        const val FORMAT_CHECK_CC = "ZZ"
    }
}

/** Numeric semver compare. Ignores pre-release suffixes; missing parts count as zero. */
internal fun isVersionLessThan(
    version: String,
    targetVersion: String,
): Boolean {
    val versionParts = version.substringBefore('-').split('.').map { it.trim().toIntOrNull() ?: 0 }
    val targetParts = targetVersion.substringBefore('-').split('.').map { it.trim().toIntOrNull() ?: 0 }

    val maxLength = maxOf(versionParts.size, targetParts.size)
    for (i in 0 until maxLength) {
        val vPart = versionParts.getOrElse(i) { 0 }
        val tPart = targetParts.getOrElse(i) { 0 }
        if (vPart < tPart) return true
        if (vPart > tPart) return false
    }
    return false
}
