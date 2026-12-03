package org.ooni.probe.domain.push

import co.touchlab.kermit.Logger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.ooni.probe.data.models.PushMessage
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Validates an incoming push payload and decides if it should be shown.
 * Returns null when the message must be dropped.
 */
class ReceivePushMessage(
    private val json: Json,
    private val isEnabled: suspend () -> Boolean,
    private val getSeenMessageIds: suspend () -> String?,
    private val setSeenMessageIds: suspend (String) -> Unit,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val mutex = Mutex()

    suspend operator fun invoke(data: Map<String, String>): PushMessage? {
        if (!isEnabled()) {
            Logger.i { "Push message dropped: push notifications are disabled" }
            return null
        }
        val message = PushMessage.fromData(data)
        if (message == null) {
            Logger.w { "Push message dropped: invalid payload (keys=${data.keys})" }
            return null
        }
        if (message.isExpired(now())) {
            Logger.i { "Push message ${message.id} dropped: expired" }
            return null
        }

        return mutex.withLock {
            val seenIds = readSeenIds()
            if (message.id in seenIds) {
                Logger.i { "Push message ${message.id} dropped: duplicate" }
                null
            } else {
                setSeenMessageIds(json.encodeToString((seenIds + message.id).takeLast(MAX_SEEN_IDS)))
                message
            }
        }
    }

    private suspend fun readSeenIds(): List<String> =
        getSeenMessageIds()
            ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
            .orEmpty()

    companion object {
        const val MAX_SEEN_IDS = 50
    }
}
