package org.ooni.probe.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking
import org.ooni.probe.AndroidApplication

/**
 * Receives Firebase Cloud Messaging events.
 *
 * Messages are data-only, so [onMessageReceived] runs both in foreground and background and the
 * app decides how to show them. FCM calls these methods on a background thread and gives them a
 * short time window, so blocking here is expected.
 */
class OoniMessagingService : FirebaseMessagingService() {
    private val dependencies get() = (application as AndroidApplication).dependencies

    override fun onMessageReceived(message: RemoteMessage) {
        runBlocking {
            val pushMessage = dependencies.receivePushMessage(message.toPushData()) ?: return@runBlocking
            PushNotificationPresenter(applicationContext).show(pushMessage)
        }
    }

    override fun onNewToken(token: String) {
        // Topic subscriptions belong to the token, so subscribe again with the new one
        runBlocking { dependencies.observeAndConfigurePushNotifications.resync() }
    }
}

/**
 * Our messages are data-only, but messages composed in the Firebase console carry their text in
 * the notification block and may have no custom data. Fill the missing fields from there, so
 * console messages also show while the app is in the foreground. Custom data always wins.
 */
private fun RemoteMessage.toPushData(): Map<String, String> =
    buildMap {
        messageId?.let { put("id", it) }
        notification?.title?.let { put("title", it) }
        notification?.body?.let { put("body", it) }
        putAll(data)
    }
