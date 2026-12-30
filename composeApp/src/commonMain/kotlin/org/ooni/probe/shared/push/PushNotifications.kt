package org.ooni.probe.shared.push

/**
 * Platform bridge to a push notification provider.
 *
 * Targeting works through provider topics (for example `cc_IT`, `lang_it`), so the device
 * never sends its token or country to OONI's back-end. See [org.ooni.probe.domain.push.PushTopics].
 */
interface PushNotifications {
    /** False when the build has no push provider, or the provider is not configured. */
    val isSupported: Boolean

    /** Provider-side state, kept by the provider itself (survives clearing app preferences). */
    suspend fun isEnabled(): Boolean

    /**
     * Enables or disables the provider for this installation. Disabling must also drop the
     * device registration (token), so no further messages reach the device. If disabling fails,
     * this throws and [isEnabled] must stay true, so it is retried on the next app start.
     */
    suspend fun setEnabled(enabled: Boolean)

    suspend fun subscribe(topic: String)

    suspend fun unsubscribe(topic: String)
}

/** Used on platforms and builds without a push provider (iOS, desktop, F-Droid, DW). */
object NoPushNotifications : PushNotifications {
    override val isSupported = false

    override suspend fun isEnabled() = false

    override suspend fun setEnabled(enabled: Boolean) = Unit

    override suspend fun subscribe(topic: String) = Unit

    override suspend fun unsubscribe(topic: String) = Unit
}
