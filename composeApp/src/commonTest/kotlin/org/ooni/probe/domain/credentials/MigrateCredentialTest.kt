package org.ooni.probe.domain.credentials

import kotlinx.coroutines.test.runTest
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Result
import org.ooni.engine.models.Success
import org.ooni.passport.models.PassportException
import org.ooni.probe.data.models.Credential
import org.ooni.probe.data.models.Manifest
import org.ooni.testing.factories.ManifestFactory
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrateCredentialTest {
    private val legacyCredential = Credential(credential = "legacy_credential", emissionDay = 10u)
    private val currentCredential = Credential(credential = "current_credential", emissionDay = 10u)

    @Test
    fun currentFormatSkipsMigrationAndStorage() =
        runTest {
            var bridgeCalled = false
            var stored = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalled = true
                    Success("unexpected")
                },
                setCredential = {
                    stored = true
                    true
                },
            )

            val result = subject(currentCredential)

            assertEquals(currentCredential, result)
            assertFalse(bridgeCalled)
            assertFalse(stored)
        }

    @Test
    fun migratesLegacyCredentialAndConfirmsStorage() =
        runTest {
            var storage: Credential? = legacyCredential
            val manifest = ManifestFactory.build()

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                manifest = manifest,
                userAuthMigrateCredential = { credential, publicParams ->
                    assertEquals("legacy_credential", credential)
                    assertEquals(manifest.manifest.publicParameters, publicParams)
                    Success("current_migrated")
                },
                getCredential = { storage },
                setCredential = {
                    storage = it
                    true
                },
            )

            val result = subject(legacyCredential)

            val expected = Credential(credential = "current_migrated", emissionDay = 10u)
            assertEquals(expected, result)
            assertEquals(expected, storage)
        }

    @Test
    fun secondRunAfterMigrationDoesNothing() =
        runTest {
            var storage: Credential? = legacyCredential
            var bridgeCalls = 0

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalls++
                    Success("current_migrated")
                },
                getCredential = { storage },
                setCredential = {
                    storage = it
                    true
                },
            )

            subject(storage!!)
            subject(storage!!)

            assertEquals(1, bridgeCalls)
        }

    @Test
    fun noCachedManifestPostponesMigration() =
        runTest {
            var bridgeCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                manifest = null,
                retrieveManifest = { null },
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalled = true
                    Success("unexpected")
                },
            )

            assertEquals(legacyCredential, subject(legacyCredential))
            assertFalse(bridgeCalled)
        }

    @Test
    fun retrievesManifestWhenMigratingCredential() =
        runTest {
            var retrieveManifestCalled = false
            val freshManifest = ManifestFactory.build()

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                manifest = null,
                retrieveManifest = {
                    retrieveManifestCalled = true
                    freshManifest
                },
                userAuthMigrateCredential = { _, publicParams ->
                    assertEquals(freshManifest.manifest.publicParameters, publicParams)
                    Success("current_migrated")
                },
            )

            val result = subject(legacyCredential)

            assertTrue(retrieveManifestCalled)
            assertEquals("current_migrated", result?.credential)
        }

    @Test
    fun libraryOlderThanServerProtocolSkipsMigration() =
        runTest {
            var bridgeCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                manifest = manifestWithProtocol("0.3.0"),
                libraryProtocol = "0.2.0",
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalled = true
                    Success("unexpected")
                },
            )

            assertEquals(legacyCredential, subject(legacyCredential))
            assertFalse(bridgeCalled)
        }

    @Test
    fun libraryMatchingServerProtocolMigrates() =
        runTest {
            val subject = buildSubject(
                backgroundContext = coroutineContext,
                manifest = manifestWithProtocol("0.2.0"),
                libraryProtocol = "0.2.0",
                userAuthMigrateCredential = { _, _ -> Success("current_migrated") },
            )

            assertEquals("current_migrated", subject(legacyCredential)?.credential)
        }

    @Test
    fun blankLibraryProtocolPostponesMigration() =
        runTest {
            var bridgeCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                libraryProtocol = "",
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalled = true
                    Success("unexpected")
                },
            )

            assertEquals(legacyCredential, subject(legacyCredential))
            assertFalse(bridgeCalled)
        }

    @Test
    fun migratedValueNotInCurrentFormatClearsCredential() =
        runTest {
            var clearCredentialCalled = false
            var stored = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Success("still_legacy") },
                clearCredential = { clearCredentialCalled = true },
                setCredential = {
                    stored = true
                    true
                },
            )

            assertNull(subject(legacyCredential))
            assertTrue(clearCredentialCalled)
            assertFalse(stored)
        }

    @Test
    fun unchangedMigrationResultClearsCredential() =
        runTest {
            var clearCredentialCalled = false
            var stored = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { credential, _ -> Success(credential) },
                clearCredential = { clearCredentialCalled = true },
                setCredential = {
                    stored = true
                    true
                },
            )

            assertNull(subject(legacyCredential))
            assertTrue(clearCredentialCalled)
            assertFalse(stored)
        }

    @Test
    fun setCredentialFailureReturnsNull() =
        runTest {
            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Success("current_migrated") },
                setCredential = { false },
            )

            assertNull(subject(legacyCredential))
        }

    @Test
    fun readBackMismatchStillReturnsMigratedCredential() =
        runTest {
            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Success("current_migrated") },
                getCredential = { legacyCredential },
            )

            assertEquals("current_migrated", subject(legacyCredential)?.credential)
        }

    @Test
    fun invalidCredentialClearsCredentialOnly() =
        runTest {
            var clearCredentialCalled = false
            var clearManifestCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Failure(PassportException.InvalidCredential("mismatch")) },
                clearCredential = { clearCredentialCalled = true },
                clearManifest = { clearManifestCalled = true },
            )

            assertNull(subject(legacyCredential))
            assertTrue(clearCredentialCalled)
            assertFalse(clearManifestCalled)
        }

    @Test
    fun undecodablePublicParamsClearsManifestAndCredential() =
        runTest {
            var clearCredentialCalled = false
            var clearManifestCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Failure(PassportException.BinaryDecodeError("bad params")) },
                clearCredential = { clearCredentialCalled = true },
                clearManifest = { clearManifestCalled = true },
            )

            assertNull(subject(legacyCredential))
            assertTrue(clearCredentialCalled)
            assertTrue(clearManifestCalled)
        }

    @Test
    fun otherFailureClearsCredentialToRegisterNewOne() =
        runTest {
            var cleared = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                userAuthMigrateCredential = { _, _ -> Failure(PassportException.Other("boom")) },
                clearCredential = { cleared = true },
            )

            assertNull(subject(legacyCredential))
            assertTrue(cleared)
        }

    @Test
    fun unknownFormatCheckFailureKeepsCredential() =
        runTest {
            var bridgeCalled = false

            val subject = buildSubject(
                backgroundContext = coroutineContext,
                getProbeId = { Failure(PassportException.Other("unexpected")) },
                userAuthMigrateCredential = { _, _ ->
                    bridgeCalled = true
                    Success("unexpected")
                },
            )

            assertEquals(legacyCredential, subject(legacyCredential))
            assertFalse(bridgeCalled)
        }

    @Test
    fun versionComparison() {
        assertTrue(isVersionLessThan("0.1.9", "0.2.0"))
        assertTrue(isVersionLessThan("0.2.0", "0.3.0"))
        assertTrue(isVersionLessThan("0.2", "0.2.1"))
        assertFalse(isVersionLessThan("0.2.0", "0.2.0"))
        assertFalse(isVersionLessThan("0.2.0-alpha", "0.2.0"))
        assertFalse(isVersionLessThan("0.10.0", "0.2.0"))
        assertFalse(isVersionLessThan("1.0", "0.2.0"))
    }

    private fun manifestWithProtocol(protocolVersion: String): Manifest {
        val manifest = ManifestFactory.build()
        return manifest.copy(meta = manifest.meta.copy(protocolVersion = protocolVersion))
    }

    /** Fake decoder: values starting with "current" decode in the current format. */
    private val currentFormatProbe: (String) -> Result<String, PassportException> = { value ->
        if (value.startsWith("current")) Success("probe_id") else Failure(PassportException.BinaryDecodeError("legacy"))
    }

    private fun buildSubject(
        backgroundContext: CoroutineContext,
        userAuthMigrateCredential: suspend (String, String) -> Result<String, PassportException>,
        manifest: Manifest? = ManifestFactory.build(),
        retrieveManifest: suspend () -> Manifest? = { manifest },
        libraryProtocol: String = "0.2.0",
        getProbeId: (String) -> Result<String, PassportException> = currentFormatProbe,
        getCredential: suspend () -> Credential? = { Credential(credential = "current_migrated", emissionDay = 10u) },
        setCredential: suspend (Credential) -> Boolean = { true },
        clearCredential: suspend () -> Unit = {},
        clearManifest: suspend () -> Unit = {},
    ) = MigrateCredential(
        userAuthMigrateCredential = userAuthMigrateCredential,
        passportGetProbeId = { credential, _, _ -> getProbeId(credential) },
        retrieveManifest = retrieveManifest,
        getCredential = getCredential,
        setCredential = setCredential,
        clearCredential = clearCredential,
        clearManifest = clearManifest,
        getProtocolVersion = { libraryProtocol },
        backgroundContext = backgroundContext,
    )
}
