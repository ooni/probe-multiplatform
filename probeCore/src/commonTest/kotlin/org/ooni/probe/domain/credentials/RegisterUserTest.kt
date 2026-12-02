package org.ooni.probe.domain.credentials

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Success
import org.ooni.passport.models.CredentialResponse
import org.ooni.passport.models.PassportException
import org.ooni.passport.models.PassportHttpResponse
import org.ooni.probe.data.models.Credential
import org.ooni.testing.factories.ManifestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RegisterUserTest {
    companion object {
        const val TEST_PUBLIC_PARAMS =
            "ASAAAAAAAAAAaBoSmSenkROffQvFETMO6MDD5LwxxxD7hfvFrlPv7XIBIAAAAAAAAAAWEktR78DA11bL4SgGPQV3VxeMqbcgE6oX" +
                "F1CSL4A/JQMAAAAAAAAAIAAAAAAAAACap5+DGII+KNQB7vWB8Cttav7ADisKeRdktfYjXISeSiAAAAAAAAAAhBEiHB7s8COTd4hn" +
                "oNx1Ouhzu8NFMzA5lS8Lp7wKIiggAAAAAAAAAMJnquClIeYM+Vm7uPq5vVAmkzQOVfG7OoeUFB7QjMtV"
        const val TEST_MANIFEST_VERSION = "3vwveZ4amAz05jqz34w5MQdkOwD03tO8"
        const val TEST_BODY_TEXT = """{"credential_sign_response":"base64_encoded_credential_string","emission_day":42}"""
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun successful() =
        runTest {
            var storedCredential: Credential? = null
            val expectedCredential = "base64_encoded_credential_string"

            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 200,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = TEST_BODY_TEXT,
                            ),
                            credential = expectedCredential,
                        ),
                    )
                },
                setCredential = {
                    storedCredential = it
                    true
                },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertEquals(expectedCredential, result?.credential)
            assertEquals(
                Credential(credential = expectedCredential, emissionDay = 42u),
                storedCredential,
            )
        }

    @Test
    fun httpError() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 400,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = "Bad Request",
                            ),
                            credential = null,
                        ),
                    )
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertNull(result)
        }

    @Test
    fun invalidBody() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 200,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = "not valid json",
                            ),
                            credential = "test_credential",
                        ),
                    )
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertNull(result)
        }

    @Test
    fun emptyBody() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 200,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = null,
                            ),
                            credential = "test_credential",
                        ),
                    )
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertNull(result)
        }

    @Test
    fun networkError() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Failure(PassportException.Other("Network error"))
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertNull(result)
        }

    @Test
    fun storageError() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 200,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = TEST_BODY_TEXT,
                            ),
                            credential = "test_credential",
                        ),
                    )
                },
                setCredential = { false },
                backgroundContext = coroutineContext,
                json = json,
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(
                publicParams = TEST_PUBLIC_PARAMS,
                manifestVersion = TEST_MANIFEST_VERSION,
            )

            assertNull(result)
        }

    @Test
    fun staleManifestIsRefreshedAndRetriedOnce() =
        runTest {
            val refreshedManifest = ManifestFactory.build().let { manifest ->
                manifest.copy(meta = manifest.meta.copy(version = "fresh-manifest"))
            }
            val registrations = mutableListOf<Pair<String, String>>()
            val registerUser = RegisterUser(
                userAuthRegister = { _, publicParams, manifestVersion ->
                    registrations += publicParams to manifestVersion
                    if (manifestVersion == TEST_MANIFEST_VERSION) {
                        Success(
                            CredentialResponse(
                                response = PassportHttpResponse(
                                    statusCode = 404,
                                    version = "",
                                    headersListText = emptyList(),
                                    bodyText = "manifest not found",
                                ),
                                credential = null,
                            ),
                        )
                    } else {
                        Success(
                            CredentialResponse(
                                response = PassportHttpResponse(
                                    statusCode = 200,
                                    version = "",
                                    headersListText = emptyList(),
                                    bodyText = TEST_BODY_TEXT,
                                ),
                                credential = "fresh_credential",
                            ),
                        )
                    }
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                retrieveManifest = { refreshedManifest },
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            val result = registerUser(TEST_PUBLIC_PARAMS, TEST_MANIFEST_VERSION)

            assertEquals("fresh_credential", result?.credential)
            assertEquals(
                listOf(
                    TEST_PUBLIC_PARAMS to TEST_MANIFEST_VERSION,
                    refreshedManifest.manifest.publicParameters to refreshedManifest.meta.version,
                ),
                registrations,
            )
        }

    @Test
    fun manifestRefreshFailureDoesNotEscapeRegistration() =
        runTest {
            val registerUser = RegisterUser(
                userAuthRegister = { _, _, _ ->
                    Success(
                        CredentialResponse(
                            response = PassportHttpResponse(
                                statusCode = 404,
                                version = "",
                                headersListText = emptyList(),
                                bodyText = "manifest not found",
                            ),
                            credential = null,
                        ),
                    )
                },
                setCredential = { true },
                backgroundContext = coroutineContext,
                json = json,
                retrieveManifest = { error("manifest refresh unavailable") },
                ooniApiBaseUrl = "https://api.ooni.io",
            )

            assertNull(registerUser(TEST_PUBLIC_PARAMS, TEST_MANIFEST_VERSION))
        }
}
