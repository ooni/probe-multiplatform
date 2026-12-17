package org.ooni.probe.push

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.ooni.probe.AndroidApplication
import java.util.concurrent.TimeUnit

/**
 * Deletes the FCM token after the user opted out but the first attempt failed, for example
 * because the device was offline. Without it the token would stay registered with FCM, and
 * nothing else would delete it later.
 */
class DeletePushTokenWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val dependencies = (applicationContext as AndroidApplication).dependencies
        val push = dependencies.pushNotifications as? FcmPushNotifications ?: return Result.success()
        return if (push.deletePendingToken()) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "delete_push_token"

        fun enqueue(context: Context) {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<DeletePushTokenWorker>()
                        .setConstraints(
                            Constraints
                                .Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .build(),
                        ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                        .build(),
                )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
