@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicInteger

internal class DialogCoroutineScopeTest : FreeSpec({
    "ダイアログの未捕捉例外を一度だけ計測し、計測失敗や通常のキャンセルで他の操作を止めない" {
        val logged = AtomicInteger()
        val recorded = AtomicInteger()
        val notifications = AtomicInteger()
        val failure = IllegalStateException("test dialog failure")
        val notified = CompletableDeferred<Throwable>()
        startKoin {
            modules(
                module {
                    single<LogTag.Printer> {
                        object : LogTag.Printer {
                            override fun log(
                                tag: String,
                                category: String,
                                lv: LogTag.LogLv,
                                ex: Throwable?,
                                message: String?
                            ) {
                                if (category == "DialogScope" && ex != null) logged.incrementAndGet()
                            }
                        }
                    }
                    single<Telemetry> {
                        object : Telemetry {
                            override fun saveUncaught(ex: Throwable) = Unit
                            override fun close() = Unit
                            override fun log(event: String, properties: JsonObject?) = Unit
                            override fun e(ex: Throwable) {
                                recorded.incrementAndGet()
                                error("test telemetry failure")
                            }
                        }
                    }
                }
            )
        }
        val owner = CoroutineScope(SupervisorJob() + testDispatchers.default)
        val dialogScope = createDialogScope(owner.coroutineContext) {
            notifications.incrementAndGet()
            notified.complete(it)
        }
        try {
            withTimeout(5_000) {
                val siblingStarted = CompletableDeferred<Unit>()
                val sibling = dialogScope.launch {
                    siblingStarted.complete(Unit)
                    awaitCancellation()
                }
                siblingStarted.await()
                dialogScope.launch { throw failure }.join()
                notified.await() shouldBe failure
                sibling.isActive shouldBe true
                val next = CompletableDeferred<Unit>()
                dialogScope.launch { next.complete(Unit) }.join()
                next.await()
                sibling.cancel()
                sibling.join()
                logged.get() shouldBe 1
                recorded.get() shouldBe 1
                notifications.get() shouldBe 1

                val waiting = dialogScope.launch { awaitCancellation() }
                owner.cancel()
                waiting.join()
                dialogScope.coroutineContext[Job]!!.join()
                waiting.isCancelled shouldBe true
                logged.get() shouldBe 1
                recorded.get() shouldBe 1
                notifications.get() shouldBe 1
            }
        } finally {
            owner.cancel()
            dialogScope.coroutineContext[Job]!!.join()
            stopKoin()
        }
    }
})
