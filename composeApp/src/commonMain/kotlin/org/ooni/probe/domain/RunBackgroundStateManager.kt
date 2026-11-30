package org.ooni.probe.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.ooni.probe.data.models.RunBackgroundState
import org.ooni.probe.data.models.TestRunError

class RunBackgroundStateManager {
    private val state = MutableStateFlow<RunBackgroundState>(RunBackgroundState.Idle)
    private val errors = MutableSharedFlow<TestRunError>(extraBufferCapacity = 1)

    // Immutable list in a StateFlow: thread-safe updates in common code
    private val cancelListeners = MutableStateFlow<List<() -> Unit>>(emptyList())

    // State

    // Warning: this flow can update often and likely needs to be sampled
    fun observeState() = state.asStateFlow()

    fun observeIsRunning(): Flow<Boolean> =
        state
            .map { it !is RunBackgroundState.Idle }
            .distinctUntilChanged()

    fun updateState(update: (RunBackgroundState) -> RunBackgroundState) {
        state.update(update)
    }

    // Errors

    fun observeErrors() = errors.asSharedFlow()

    fun reportError(error: TestRunError) {
        errors.tryEmit(error)
    }

    // Cancels

    fun addCancelListener(listener: () -> Unit): CancelListenerCallback {
        cancelListeners.update { it + listener }
        return CancelListenerCallback { cancelListeners.update { it - listener } }
    }

    fun cancel() {
        // Take a snapshot: listeners dismiss themselves from other threads while we iterate
        cancelListeners.getAndUpdate { emptyList() }.forEach { it() }
    }
}

fun interface CancelListenerCallback {
    fun dismiss()
}
