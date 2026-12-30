package org.ooni.probe.domain.push

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.ooni.probe.data.models.NetworkModel
import org.ooni.probe.shared.Platform
import org.ooni.probe.shared.push.PushNotifications
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ObserveAndConfigurePushNotificationsTest {
    private val dispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())

    private val enabled = MutableStateFlow(false)
    private val network = MutableStateFlow<NetworkModel?>(networkIn("IT"))
    private val language = MutableStateFlow<String?>("it")
    private var storedTopics = emptySet<String>()

    private val push = FakePushNotifications()

    private fun buildSubject(pushNotifications: PushNotifications = push) =
        ObserveAndConfigurePushNotifications(
            backgroundContext = dispatcher,
            pushNotifications = pushNotifications,
            platform = Platform.Android,
            observeEnabled = { enabled },
            observeLatestNetwork = { network },
            observeLanguageTag = { language },
            getSubscribedTopics = { storedTopics },
            setSubscribedTopics = { storedTopics = it },
        )

    private fun networkIn(countryCode: String) = NetworkModel(name = "Network", asn = "AS1", countryCode = countryCode, networkType = null)

    private val italianTopics = setOf("all", "platform_android", "cc_IT", "lang_it")

    @Test
    fun disabledByDefaultDoesNothing() =
        runTest(dispatcher) {
            buildSubject().invoke()
            advanceUntilIdle()

            assertTrue(push.calls.isEmpty())
            assertEquals(emptySet(), storedTopics)
        }

    @Test
    fun enablingSubscribesToTopics() =
        runTest(dispatcher) {
            buildSubject().invoke()
            enabled.value = true
            advanceUntilIdle()

            assertEquals(true, push.enabled)
            assertEquals(italianTopics, push.topics)
            assertEquals(italianTopics, storedTopics)
        }

    @Test
    fun countryChangeSwapsOnlyCountryTopic() =
        runTest(dispatcher) {
            buildSubject().invoke()
            enabled.value = true
            advanceUntilIdle()
            push.calls.clear()

            network.value = networkIn("BR")
            advanceUntilIdle()

            assertEquals(listOf("subscribe:cc_BR", "unsubscribe:cc_IT"), push.calls.filter { ":" in it })
            assertEquals(setOf("all", "platform_android", "cc_BR", "lang_it"), storedTopics)
        }

    @Test
    fun disablingUnsubscribesAndDisablesProvider() =
        runTest(dispatcher) {
            buildSubject().invoke()
            enabled.value = true
            advanceUntilIdle()

            enabled.value = false
            advanceUntilIdle()

            assertEquals(false, push.enabled)
            assertEquals(emptySet(), push.topics)
            assertEquals(emptySet(), storedTopics)
        }

    @Test
    fun failedSubscriptionIsRetriedOnNextChange() =
        runTest(dispatcher) {
            push.failingTopics += "cc_IT"
            buildSubject().invoke()
            enabled.value = true
            advanceUntilIdle()

            assertEquals(italianTopics - "cc_IT", storedTopics)

            push.failingTopics.clear()
            language.value = "en"
            advanceUntilIdle()

            assertEquals(setOf("all", "platform_android", "cc_IT", "lang_en"), storedTopics)
        }

    @Test
    fun clearedPreferencesStillDisableProvider() =
        runTest(dispatcher) {
            // Provider still enabled from before, but app storage (topics + opt-in) was cleared
            push.enabled = true
            buildSubject().invoke()
            advanceUntilIdle()

            assertEquals(false, push.enabled)
            assertTrue("setEnabled(false)" in push.calls)
        }

    @Test
    fun failedDisableIsRetriedOnNextStart() =
        runTest(dispatcher) {
            // No stored topics, so only the provider state tells there is something to disable
            push.enabled = true
            push.failDisable = true
            buildSubject().invoke()
            advanceUntilIdle()

            assertEquals(true, push.enabled)

            push.failDisable = false
            buildSubject().invoke()
            advanceUntilIdle()

            assertEquals(false, push.enabled)
        }

    @Test
    fun resyncSubscribesAgain() =
        runTest(dispatcher) {
            val subject = buildSubject()
            subject.invoke()
            enabled.value = true
            advanceUntilIdle()
            push.calls.clear()

            subject.resync()
            advanceUntilIdle()

            assertEquals(italianTopics.map { "subscribe:$it" }.toSet(), push.calls.filter { ":" in it }.toSet())
            assertEquals(italianTopics, storedTopics)
        }

    @Test
    fun invokingTwiceStartsOneObserver() =
        runTest(dispatcher) {
            val subject = buildSubject()
            subject.invoke()
            subject.invoke()
            enabled.value = true
            advanceUntilIdle()

            assertEquals(1, push.calls.count { it == "setEnabled(true)" })
            assertEquals(italianTopics.size, push.calls.count { it.startsWith("subscribe:") })
        }

    @Test
    fun unsupportedProviderIsIgnored() =
        runTest(dispatcher) {
            val unsupported = FakePushNotifications(isSupported = false)
            buildSubject(unsupported).invoke()
            enabled.value = true
            advanceUntilIdle()

            assertTrue(unsupported.calls.isEmpty())
        }

    private class FakePushNotifications(
        override val isSupported: Boolean = true,
    ) : PushNotifications {
        var enabled = false
        var failDisable = false
        val topics = mutableSetOf<String>()
        val failingTopics = mutableSetOf<String>()
        val calls = mutableListOf<String>()

        override suspend fun isEnabled() = enabled

        override suspend fun setEnabled(enabled: Boolean) {
            calls += "setEnabled($enabled)"
            if (!enabled && failDisable) error("Disabling failed")
            this.enabled = enabled
            if (!enabled) topics.clear()
        }

        override suspend fun subscribe(topic: String) {
            calls += "subscribe:$topic"
            if (topic in failingTopics) error("Subscription failed")
            topics += topic
        }

        override suspend fun unsubscribe(topic: String) {
            calls += "unsubscribe:$topic"
            topics -= topic
        }
    }
}
