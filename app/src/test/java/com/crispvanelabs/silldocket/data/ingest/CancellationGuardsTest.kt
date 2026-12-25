package com.crispvanelabs.silldocket.data.ingest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Audit regression: the OCR pipeline recycles its Bitmap in `finally`. The recognition pass that
 * borrows the Bitmap must therefore finish before cancellation is delivered.
 */
class CancellationGuardsTest {

    @Test
    fun borrowedResourceIsReleasedOnlyAfterTheGuardedOperationFinished() = runBlocking {
        val operationStarted = CompletableDeferred<Unit>()
        val operationFinished = AtomicBoolean(false)
        val releasedWhileRunning = AtomicBoolean(false)

        val job = async(Dispatchers.Default) {
            try {
                completeThenCheckCancellation {
                    operationStarted.complete(Unit)
                    delay(300) // stands in for the asynchronous recogniser still reading pixels
                    operationFinished.set(true)
                    "text"
                }
            } finally {
                // stands in for bitmap.recycle()
                if (!operationFinished.get()) releasedWhileRunning.set(true)
            }
        }

        operationStarted.await()
        job.cancel()
        try {
            job.await()
            fail("Cancellation must still be delivered after the guarded operation")
        } catch (_: CancellationException) {
            // expected
        }
        assertTrue(operationFinished.get())
        assertEquals(false, releasedWhileRunning.get())
    }

    @Test
    fun returnsTheResultWhenNotCancelled() = runBlocking {
        assertEquals(42, completeThenCheckCancellation { 42 })
    }
}
