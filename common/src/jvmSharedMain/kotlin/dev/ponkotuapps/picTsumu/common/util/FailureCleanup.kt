package dev.ponkotuapps.picTsumu.common.util

/** Run cleanup after a failed operation without replacing the primary exception. */
fun Throwable.addCleanupFailure(cleanup: () -> Unit) {
    try {
        cleanup()
    } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
        // Even a failing cleanup callback must not hide the original exception.
        if (failure !== this) addSuppressed(failure)
    }
}

/** Run cleanup exactly once; on success, a cleanup failure is the operation's failure. */
fun <T> withCleanup(block: () -> T, cleanup: () -> Unit): T {
    val result = try {
        block()
    } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
        // Resource release is required for every failure, including cancellation.
        failure.addCleanupFailure(cleanup)
        throw failure
    }
    cleanup()
    return result
}
