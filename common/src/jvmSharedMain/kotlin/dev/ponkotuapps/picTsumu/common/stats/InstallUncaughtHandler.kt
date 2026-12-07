package dev.ponkotuapps.picTsumu.common.stats

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

internal fun uncaughtHandler(
    previous: Thread.UncaughtExceptionHandler?,
    save: (Throwable) -> Unit,
    terminate: () -> Unit,
    forceTerminate: () -> Unit,
): Thread.UncaughtExceptionHandler {
    val handling = AtomicBoolean(false)
    return Thread.UncaughtExceptionHandler { thread, exception ->
        if (!handling.compareAndSet(false, true)) {
            forceTerminate()
            return@UncaughtExceptionHandler
        }
        try {
            runCatching { save(exception) }
            when (previous) {
                null -> exception.printStackTrace(System.err)
                else -> previous.uncaughtException(thread, exception)
            }
        } finally {
            terminate()
        }
    }
}

/** Save uncaught exceptions, delegate to the original handler, and terminate the process. */
fun installUncaughtHandler(
    terminate: () -> Unit = { exitProcess(1) }
): AutoCloseable {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    val handler = uncaughtHandler(
        previous = previous,
        save = { telemetry.saveUncaught(it) },
        terminate = terminate,
        forceTerminate = { Runtime.getRuntime().halt(1) },
    )
    Thread.setDefaultUncaughtExceptionHandler(handler)
    return AutoCloseable {
        if (Thread.getDefaultUncaughtExceptionHandler() === handler) {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }
}
