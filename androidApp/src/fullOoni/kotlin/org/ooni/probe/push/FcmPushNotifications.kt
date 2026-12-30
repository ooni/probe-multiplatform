package org.ooni.probe.push

import android.app.Application
import co.touchlab.kermit.Logger
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.ooni.probe.BuildConfig
import org.ooni.probe.shared.push.PushNotifications
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Firebase Cloud Messaging implementation.
 *
 * Firebase is initialised manually (no google-services plugin) with options injected at build
 * time. Automatic token creation is disabled in the manifest, so the device only registers with
 * FCM after the user opts in, and the token is deleted when the user opts out. If that deletion
 * fails, it is retried on the next app start.
 */
internal class FcmPushNotifications(
    private val app: Application,
) : PushNotifications {
    private val firebaseApp: FirebaseApp? = initializeFirebase()

    override val isSupported: Boolean = firebaseApp != null

    private val messaging get() = FirebaseMessaging.getInstance()

    override suspend fun isEnabled(): Boolean = isSupported && messaging.isAutoInitEnabled

    override suspend fun setEnabled(enabled: Boolean) {
        if (!isSupported) return
        if (enabled) {
            messaging.isAutoInitEnabled = true
            return
        }
        // Not cancellable, so a quick opt-in waits for the deletion instead of racing with it
        withContext(NonCancellable) {
            messaging.deleteToken().awaitCompletion()
            // Only after the deletion succeeds: while this is true, [isEnabled] reports that there
            // is still something to disable, and the opt-out is retried on the next app start
            messaging.isAutoInitEnabled = false
        }
    }

    override suspend fun subscribe(topic: String) {
        if (!isSupported) return
        messaging.subscribeToTopic(topic).awaitCompletion()
        Logger.d { "Push notifications: subscribed to $topic" }
    }

    override suspend fun unsubscribe(topic: String) {
        if (!isSupported) return
        messaging.unsubscribeFromTopic(topic).awaitCompletion()
        Logger.d { "Push notifications: unsubscribed from $topic" }
    }

    private fun initializeFirebase(): FirebaseApp? {
        val appId = if (BuildConfig.DEBUG) BuildConfig.FIREBASE_APP_ID_DEBUG else BuildConfig.FIREBASE_APP_ID
        val options = listOf(
            BuildConfig.FIREBASE_API_KEY,
            appId,
            BuildConfig.FIREBASE_PROJECT_ID,
            BuildConfig.FIREBASE_SENDER_ID,
        )
        if (options.any { it.isBlank() }) {
            Logger.i { "Push notifications unavailable: Firebase options are not configured in this build" }
            return null
        }

        return try {
            FirebaseApp.getApps(app).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(
                    app,
                    FirebaseOptions
                        .Builder()
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setApplicationId(appId)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build(),
                )
        } catch (e: IllegalArgumentException) {
            Logger.e(e) { "Push notifications unavailable: invalid Firebase options" }
            null
        } catch (e: IllegalStateException) {
            Logger.e(e) { "Push notifications unavailable: Firebase failed to initialise" }
            null
        }
    }
}

private suspend fun Task<*>.awaitCompletion() {
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            val exception = task.exception
            when {
                task.isCanceled -> continuation.cancel()
                exception != null -> continuation.resumeWithException(exception)
                else -> continuation.resume(Unit)
            }
        }
    }
}
