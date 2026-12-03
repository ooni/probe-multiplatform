package org.ooni.probe.domain.credentials

import co.touchlab.kermit.Logger
import kotlinx.coroutines.withContext
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Result
import org.ooni.engine.models.Success
import org.ooni.passport.models.PassportException
import org.ooni.probe.data.models.Credential
import kotlin.coroutines.CoroutineContext

class MigrateCredential(
    private val userAuthMigrateCredential: suspend (
        credential: String,
        publicParams: String,
    ) -> Result<String, PassportException>,
    private val setCredential: suspend (Credential) -> Boolean,
    private val backgroundContext: CoroutineContext,
) {
    suspend operator fun invoke(
        credential: Credential,
        publicParams: String,
    ): Credential? = withContext(backgroundContext) { migrate(credential, publicParams) }

    private suspend fun migrate(
        credential: Credential,
        publicParams: String,
    ): Credential? =
        when (val result = userAuthMigrateCredential(credential.credential, publicParams)) {
            is Success -> {
                val newCredential = credential.copy(credential = result.value)
                if (setCredential(newCredential)) {
                    Logger.i("Successfully migrated credential")
                    newCredential
                } else {
                    Logger.w("Migrated credential but failed to store it")
                    null
                }
            }

            is Failure -> {
                Logger.e("Failed to migrate credential", result.reason)
                null
            }
        }
}
