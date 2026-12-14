package org.ooni.probe.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class RunBackgroundStateManagerTest {
    @Test
    fun cancelCallsEachListenerOnce() {
        val manager = RunBackgroundStateManager()
        var calls = 0
        manager.addCancelListener { calls++ }
        manager.addCancelListener { calls++ }

        manager.cancel()
        manager.cancel()

        assertEquals(2, calls)
    }

    @Test
    fun listenerCanDismissDuringCancel() {
        val manager = RunBackgroundStateManager()
        var calls = 0
        lateinit var second: CancelListenerCallback
        manager.addCancelListener {
            calls++
            // Like the engine dismissing its listener while cancel() iterates
            second.dismiss()
        }
        second = manager.addCancelListener { calls++ }

        manager.cancel()

        assertEquals(2, calls)
    }

    @Test
    fun dismissedListenerIsNotCalled() {
        val manager = RunBackgroundStateManager()
        var calls = 0
        manager.addCancelListener { calls++ }.dismiss()

        manager.cancel()

        assertEquals(0, calls)
    }
}
