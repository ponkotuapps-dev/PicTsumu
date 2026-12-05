@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

internal class InstallUncaughtHandlerTest : FreeSpec({
    "an uncaught coroutine exception is saved, delegated, and terminates" {
        val implementation = mockk<Telemetry>(relaxed = true)
        val original = Thread.getDefaultUncaughtExceptionHandler()
        val forwarded = CompletableDeferred<Throwable>()
        val terminated = CompletableDeferred<Unit>()
        val previous = Thread.UncaughtExceptionHandler { _, ex -> forwarded.complete(ex) }
        val handler = uncaughtHandler(previous, implementation::saveUncaught, {
            terminated.complete(Unit)
        }, { error("unexpected reentry") })
        Thread.setDefaultUncaughtExceptionHandler(handler)
        try {
            val failure = IllegalStateException("uncaught coroutine")
            // Forward explicitly to the JVM handler so kotlinx-coroutines-test's
            // process-wide collector does not report this intentional exception to the next test.
            val forwardToJvm = CoroutineExceptionHandler { _, ex ->
                val thread = Thread.currentThread()
                thread.uncaughtExceptionHandler.uncaughtException(thread, ex)
            }
            val job = CoroutineScope(testDispatchers.io + forwardToJvm).launch { throw failure }
            withTimeout(5.seconds) {
                job.join()
                forwarded.await()
            } shouldBe failure
            withTimeout(5.seconds) { terminated.await() }
            verify(exactly = 1) { implementation.saveUncaught(failure) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }
    "reentry terminates immediately without saving or delegating again" {
        val failure = IllegalStateException("first")
        var saved = 0
        var delegated = 0
        var terminated = 0
        var forced = 0
        lateinit var handler: Thread.UncaughtExceptionHandler
        val previous = Thread.UncaughtExceptionHandler { thread, _ ->
            delegated++
            handler.uncaughtException(thread, IllegalStateException("recursive"))
        }
        handler = uncaughtHandler(previous, { saved++ }, { terminated++ }, { forced++ })
        handler.uncaughtException(Thread.currentThread(), failure)
        saved shouldBe 1
        delegated shouldBe 1
        terminated shouldBe 1
        forced shouldBe 1
    }
    "failure while saving still delegates and terminates" {
        val failure = IllegalStateException("original")
        var forwarded: Throwable? = null
        var terminated = 0
        val previous = Thread.UncaughtExceptionHandler { _, ex -> forwarded = ex }
        val handler =
            uncaughtHandler(previous, { error("storage failure") }, { terminated++ }, { error("unexpected reentry") })
        handler.uncaughtException(Thread.currentThread(), failure)
        forwarded shouldBe failure
        terminated shouldBe 1
    }
})
