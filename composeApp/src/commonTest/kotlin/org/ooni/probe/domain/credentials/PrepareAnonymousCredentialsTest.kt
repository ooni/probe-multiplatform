package org.ooni.probe.domain.credentials

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.ooni.probe.data.models.Credential
import org.ooni.testing.factories.ManifestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PrepareAnonymousCredentialsTest {
    @Test
    fun successful() =
        runTest {
            val manifest = ManifestFactory.build()
            val expectedCredential = Credential(credential = "test_credential_from_manifest", emissionDay = 42u)
            var registerUserParams: Pair<String, String>? = null
            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(manifest) },
                retrieveManifest = { null },
                getCredential = { null }, // No existing credentials
                registerUser = { publicParams, manifestVersion ->
                    registerUserParams = publicParams to manifestVersion
                    expectedCredential
                },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.0" },
            )

            val result = subject()

            assertEquals(expectedCredential, result)
            assertEquals(manifest.manifest.publicParameters to manifest.meta.version, registerUserParams)
        }

    @Test
    fun returnsExistingCredentials() =
        runTest {
            val existingCredential = Credential(
                credential = "existing_credential_123",
                emissionDay = 42u,
            )
            var retrieveManifestCalled = false
            var registerUserCalled = false
            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(null) },
                retrieveManifest = {
                    retrieveManifestCalled = true
                    null
                },
                getCredential = { existingCredential }, // Has existing credentials
                registerUser = { _, _ ->
                    registerUserCalled = true
                    null
                },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.0" },
            )

            val result = subject()

            assertEquals(existingCredential, result)
            assertEquals(false, retrieveManifestCalled) // Should skip manifest retrieval
            assertEquals(false, registerUserCalled) // Should skip registration
        }

    @Test
    fun migratesExistingCredentialWhenProtocolVersionLessThan020() =
        runTest {
            val manifest = ManifestFactory.build()
            val existingCredential = Credential(credential = "old_credential", emissionDay = 1u)
            val migratedCredential = Credential(credential = "migrated_credential", emissionDay = 1u)

            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(manifest) },
                retrieveManifest = { null },
                getCredential = { existingCredential },
                registerUser = { _, _ -> null },
                migrateCredential = { credential, publicParams ->
                    assertEquals(existingCredential, credential)
                    assertEquals(manifest.manifest.publicParameters, publicParams)
                    migratedCredential
                },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.9" },
            )

            val result = subject()

            assertEquals(migratedCredential, result)
        }

    @Test
    fun skipsMigrationWhenProtocolVersionIs020OrHigher() =
        runTest {
            val manifest = ManifestFactory.build()
            val existingCredential = Credential(credential = "existing_credential", emissionDay = 1u)
            var migrateCalled = false

            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(manifest) },
                retrieveManifest = { null },
                getCredential = { existingCredential },
                registerUser = { _, _ -> null },
                migrateCredential = { _, _ ->
                    migrateCalled = true
                    null
                },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.2.0" },
            )

            val result = subject()

            assertEquals(existingCredential, result)
            assertEquals(false, migrateCalled)
        }

    @Test
    fun registersNewCredentialWhenMigrationFails() =
        runTest {
            val manifest = ManifestFactory.build()
            val oldCredential = Credential(credential = "corrupted_old_credential", emissionDay = 1u)
            val newRegisteredCredential = Credential(credential = "new_fresh_credential", emissionDay = 42u)
            var registerUserCalled = false
            var clearCredentialCalled = false
            var clearManifestCalled = false

            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(manifest) },
                retrieveManifest = { null },
                getCredential = { oldCredential },
                registerUser = { publicParams, manifestVersion ->
                    registerUserCalled = true
                    assertEquals(manifest.manifest.publicParameters, publicParams)
                    assertEquals(manifest.meta.version, manifestVersion)
                    newRegisteredCredential
                },
                migrateCredential = { _, _ -> null }, // Migration fails
                clearCredential = { clearCredentialCalled = true },
                clearManifest = { clearManifestCalled = true },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.9" },
            )

            val result = subject()

            assertEquals(true, clearCredentialCalled)
            assertEquals(true, clearManifestCalled)
            assertEquals(true, registerUserCalled)
            assertEquals(newRegisteredCredential, result)
        }

    @Test
    fun noManifestAvailable() =
        runTest {
            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(null) },
                retrieveManifest = { null },
                getCredential = { null }, // No existing credentials
                registerUser = { _, _ -> null },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.0" },
            )

            val result = subject()

            assertNull(result)
        }

    @Test
    fun registerUserFails() =
        runTest {
            val testManifest = ManifestFactory.build()
            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(testManifest) },
                retrieveManifest = { null },
                getCredential = { null }, // No existing credentials
                registerUser = { _, _ -> null }, // Registration fails
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.0" },
            )

            val result = subject()

            assertNull(result)
        }

    /**
     * The reconnect collector in App.kt and the background run task can both ask for credentials
     * at once. Registering twice would burn a second anonymous credential for nothing.
     */
    @Test
    fun concurrentCallsRegisterOnlyOnce() =
        runTest {
            val release = CompletableDeferred<Unit>()
            var registrations = 0
            var stored: Credential? = null
            val subject = PrepareAnonymousCredentials(
                getManifest = { flowOf(ManifestFactory.build()) },
                retrieveManifest = { null },
                getCredential = { stored },
                registerUser = { _, _ ->
                    registrations++
                    release.await()
                    Credential(credential = "registered_once", emissionDay = 42u)
                        .also { stored = it }
                },
                backgroundContext = coroutineContext,
                getProtocolVersion = { "0.1.0" },
            )

            val first = async { subject() }
            val second = async { subject() }
            release.complete(Unit)

            val firstResult = first.await()
            val secondResult = second.await()

            assertEquals(1, registrations)
            assertNotNull(firstResult)
            // The second caller waits its turn, then finds the stored credential - not a null.
            assertEquals(firstResult, secondResult)
        }
}
