package org.ooni.probe.background

import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.ooni.probe.domain.BackgroundWorkLimit

// Calls [onStopped] as soon as the system stops the worker, without waiting for [work] to unwind
suspend fun <T> CoroutineWorker.runStoppable(
    onStopped: () -> Unit,
    work: suspend () -> T,
): T =
    coroutineScope {
        val stopWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                // A throw here would replace the CancellationException that callers catch
                if (isStopped) {
                    try {
                        onStopped()
                    } catch (e: Exception) {
                        Logger.w("Worker stop handler failed", e)
                    }
                }
            }
        }
        try {
            work()
        } finally {
            stopWatcher.cancel()
        }
    }

fun CoroutineWorker.stopReasonOrNull(): Int? =
    if (Build.VERSION.SDK_INT >= 31) stopReason else null

// Runs [interrupt] before the blocking DataStore write: after onTimeout the service only has
// a few seconds to stop. The in-memory flag is set first, so a restarted worker sees the limit.
fun BackgroundWorkLimit.markReachedIfNeeded(
    workerName: String,
    stopReason: Int?,
    interrupt: () -> Unit = {},
) {
    val reachedAt = if (stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT) {
        markReachedInMemory()
    } else {
        null
    }
    try {
        interrupt()
    } finally {
        if (reachedAt != null) {
            // Block so a worker in a new process also sees the limit
            runBlocking { persistReached(reachedAt) }
            Logger.i("$workerName: background work limit reached")
        }
    }
}
