@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeout
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicInteger

internal class QueueFailureReportingTest : FreeSpec({
    "キューの未捕捉例外をログと計測に渡し次の処理を継続する" {
        val logged = AtomicInteger()
        val recorded = AtomicInteger()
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
                                if (category == "PicTsumuUiState" && ex != null) logged.incrementAndGet()
                            }
                        }
                    }
                    single<Telemetry> {
                        object : Telemetry {
                            override fun saveUncaught(ex: Throwable) = Unit
                            override fun close() = Unit
                            override fun log(event: String, properties: kotlinx.serialization.json.JsonObject?) = Unit
                            override fun e(ex: Throwable) {
                                recorded.incrementAndGet()
                                error("reporting failed")
                            }
                        }
                    }
                }
            )
        }
        val state = PicTsumuUiState(queueScope = CoroutineScope(testDispatchers.default))
        try {
            val next = CompletableDeferred<Unit>()
            state.enqueue(QueueItemType.OTHER) { error("work failed") }
            state.enqueue(QueueItemType.OTHER) { next.complete(Unit) }
            withTimeout(5_000) { next.await() }
            logged.get() shouldBe 1
            recorded.get() shouldBe 1
        } finally {
            state.closeQueue()
            stopKoin()
        }
    }
})
