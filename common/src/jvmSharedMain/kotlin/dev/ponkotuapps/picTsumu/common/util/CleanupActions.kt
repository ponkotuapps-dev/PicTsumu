package dev.ponkotuapps.picTsumu.common.util

import java.io.IOException
import java.util.concurrent.CancellationException

/** 独立した回収を継続し、失敗をまとめて通知する。 */
fun runCleanupActions(actions: Iterable<() -> Unit>) {
    val failures = mutableListOf<Exception>()
    for (action in actions) {
        try {
            action()
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } catch (ex: CancellationException) {
            throw ex
        } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
            // Independent recovery actions report all failures and continue.
            failures.add(ex)
        }
    }
    throwCleanupFailures(failures)
}

/** Preserve the individual failures when reporting aggregate recovery errors. */
private fun throwCleanupFailures(failures: List<Exception>) {
    if (failures.isNotEmpty()) {
        throw IOException(failures.joinToString("\n") { it.message ?: it.toString() })
            .also { error -> failures.forEach(error::addSuppressed) }
    }
}
