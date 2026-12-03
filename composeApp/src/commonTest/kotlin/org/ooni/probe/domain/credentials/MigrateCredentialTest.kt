package org.ooni.probe.domain.credentials

import kotlinx.coroutines.test.runTest
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Success
import org.ooni.passport.models.PassportException
import org.ooni.probe.data.models.Credential
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MigrateCredentialTest {
    @Test
    fun successfulMigration() =
        runTest {
            val oldCredential = Credential(credential = "old_credential", emissionDay = 10u)
            val newCredentialString = "migrated_credential_string"
            var storedCredential: Credential? = null

            val migrateCredential = MigrateCredential(
                userAuthMigrateCredential = { credential, publicParams ->
                    assertEquals("old_credential", credential)
                    assertEquals("public_params", publicParams)
                    Success(newCredentialString)
                },
                setCredential = {
                    storedCredential = it
                    true
                },
                backgroundContext = coroutineContext,
            )

            val result = migrateCredential(oldCredential, "public_params")

            assertEquals(Credential(credential = newCredentialString, emissionDay = 10u), result)
            assertEquals(Credential(credential = newCredentialString, emissionDay = 10u), storedCredential)
        }

    @Test
    fun migrationFails() =
        runTest {
            val oldCredential = Credential(credential = "old_credential", emissionDay = 10u)

            val migrateCredential = MigrateCredential(
                userAuthMigrateCredential = { _, _ ->
                    Failure(PassportException.Other("migration failed"))
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
            )

            val result = migrateCredential(oldCredential, "public_params")

            assertNull(result)
        }

    @Test
    fun setCredentialFails() =
        runTest {
            val oldCredential = Credential(credential = "old_credential", emissionDay = 10u)

            val migrateCredential = MigrateCredential(
                userAuthMigrateCredential = { _, _ ->
                    Success("new_credential")
                },
                setCredential = { false },
                backgroundContext = coroutineContext,
            )

            val result = migrateCredential(oldCredential, "public_params")

            assertNull(result)
        }
}
