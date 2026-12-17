package org.ooni.probe.push

import android.app.Application
import co.touchlab.kermit.Logger
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * fails, [DeletePushTokenWorker] retries it once the device is online.
 */
internal class FcmPushNotifications(
    private val app: Application,
) : PushNotifications {
    private val firebaseApp: FirebaseApp? = initializeFirebase()

    override val isSupported: Boolean = firebaseApp != null

    private val messaging get() = FirebaseMessaging.getInstance()

    override suspend fun isEnabled(): Boolean = isSupported && messaging.isAutoInitEnabled

    // Serializes opt-in, opt-out and the background deletion, so a deletion that already started
    // cannot remove the token of a later opt-in. Enabling auto-init after it creates a new token.
    private val tokenMutex = Mutex()

    override suspend fun setEnabled(enabled: Boolean) {
        if (!isSupported) return
        tokenMutex.withLock {
            messaging.isAutoInitEnabled = enabled
            if (enabled) {
                DeletePushTokenWorker.cancel(app)
                return
            }
            // Schedule the deletion before trying it, so it still happens if this attempt fails,
            // is cancelled, or the process dies while it runs
            DeletePushTokenWorker.enqueue(app)
            messaging.deleteToken().awaitCompletion()
            DeletePushTokenWorker.cancel(app)
        }
    }

    /**
     * Deletes the token left behind by an opt-out that did not finish. Returns false when it
     * should be retried.
     */
    internal suspend fun deletePendingToken(): Boolean {
        // Firebase options are set at build time, so an unsupported build stays unsupported
        if (!isSupported) return true
        return try {
            tokenMutex.withLock {
                // The user opted in again in the meantime, so the token is wanted
                if (messaging.isAutoInitEnabled) return true
                messaging.deleteToken().awaitCompletion()
            }
            Logger.i { "Push notifications: deleted pending token" }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(e) { "Push notifications: failed to delete pending token" }
            false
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
