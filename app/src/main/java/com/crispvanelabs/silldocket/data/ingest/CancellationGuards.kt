package com.crispvanelabs.silldocket.data.ingest

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Runs [block] to completion even if the calling coroutine is cancelled meanwhile, then
 * re-checks cancellation before returning.
 *
 * Use it around short operations that borrow a resource the caller releases in `finally`
 * (for example a Bitmap handed to an asynchronous recogniser): the resource is guaranteed to
 * stay valid for the whole operation, and cancellation is still delivered promptly afterwards.
 */
internal suspend fun <T> completeThenCheckCancellation(block: suspend () -> T): T {
    val result = withContext(NonCancellable) { block() }
    coroutineContext.ensureActive()
    return result
}
