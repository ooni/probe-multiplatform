package org.ooni.probe.domain.push

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.ooni.probe.data.models.NetworkModel
import org.ooni.probe.shared.Platform
import org.ooni.probe.shared.push.PushNotifications
import kotlin.coroutines.CoroutineContext

/**
 * Keeps the push provider state in sync with the user's opt-in settings, the country of the
 * last measured network, and the app language.
 *
 * Only topic subscriptions that succeed are stored, so failed ones (for example while offline)
 * are retried on the next change or app start.
 */
class ObserveAndConfigurePushNotifications(
    private val backgroundContext: CoroutineContext,
    private val pushNotifications: PushNotifications,
    private val platform: Platform,
    private val observeEnabled: () -> Flow<Boolean>,
    private val observeLatestNetwork: () -> Flow<NetworkModel?>,
    private val observeLanguageTag: () -> Flow<String?>,
    private val getSubscribedTopics: suspend () -> Set<String>,
    private val setSubscribedTopics: suspend (Set<String>) -> Unit,
) {
    private val resyncRequests = MutableStateFlow(0)
    private val started = MutableStateFlow(false)

    /** Starts observing. Calling it again does nothing, so only one observer ever runs. */
    operator fun invoke() {
        if (!pushNotifications.isSupported) return
        if (!started.compareAndSet(expect = false, update = true)) return

        CoroutineScope(backgroundContext).launch {
            combine(
                observeEnabled(),
                observeLatestNetwork().map { it?.countryCode },
                observeLanguageTag(),
                resyncRequests,
            ) { enabled, countryCode, languageTag, resync ->
                val topics = if (enabled) PushTopics.build(platform, countryCode, languageTag) else null
                topics to resync
            }.distinctUntilChanged()
                .collectLatest { (topics, _) -> apply(topics) }
        }
    }

    /**
     * The provider registration changed (new token), so previous topic subscriptions may be gone.
     * Forget them and subscribe again.
     */
    suspend fun resync() {
        setSubscribedTopics(emptySet())
        resyncRequests.update { it + 1 }
    }

    internal suspend fun apply(desiredTopics: Set<String>?) {
        val current = getSubscribedTopics()

        if (desiredTopics == null) {
            // Stored topics can be empty while the provider is still enabled, for example after
            // the user clears app storage, so also ask the provider before skipping
            if (current.isEmpty() && !safelyIsEnabled()) return
            current.forEach { unsubscribe(it) }
            // Disabling deletes the provider token, which drops every topic subscription even
            // if an unsubscribe call above failed. If disabling fails, keep the stored topics
            // so the next change or app start retries.
            if (safely("disable") { pushNotifications.setEnabled(false) }) {
                setSubscribedTopics(emptySet())
            }
            return
        }

        if (!safely("enable") { pushNotifications.setEnabled(true) }) return

        val subscribed = (desiredTopics - current).filter { subscribe(it) }.toSet()
        val stillSubscribed = (current - desiredTopics).filterNot { unsubscribe(it) }.toSet()
        setSubscribedTopics((current intersect desiredTopics) + subscribed + stillSubscribed)
    }

    private suspend fun subscribe(topic: String) = safely("subscribe to $topic") { pushNotifications.subscribe(topic) }

    private suspend fun unsubscribe(topic: String) = safely("unsubscribe from $topic") { pushNotifications.unsubscribe(topic) }

    private suspend fun safelyIsEnabled(): Boolean {
        var enabled = false
        safely("read provider state") { enabled = pushNotifications.isEnabled() }
        return enabled
    }

    private suspend fun safely(
        description: String,
        block: suspend () -> Unit,
    ): Boolean =
        try {
            block()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(e) { "Push notifications: failed to $description" }
            false
        }
}
