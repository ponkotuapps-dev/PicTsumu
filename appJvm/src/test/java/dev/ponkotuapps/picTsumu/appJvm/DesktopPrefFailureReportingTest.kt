@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal class DesktopPrefFailureReportingTest : FreeSpec({
    "設定の書込み失敗はログと計測に渡し元の失敗を呼出し元へ返す" {
        val root = Files.createTempDirectory("pictsumu-pref-report-")
        val logged = AtomicInteger()
        val recorded = CountDownLatch(1)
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
                                if (category == "JvmPrefStore" && ex != null) logged.incrementAndGet()
                            }
                        }
                    }
                    single<Telemetry> {
                        object : Telemetry {
                            override fun saveUncaught(ex: Throwable) = Unit
                            override fun close() = Unit
                            override fun log(event: String, properties: kotlinx.serialization.json.JsonObject?) = Unit
                            override fun e(ex: Throwable) {
                                recorded.countDown()
                                error("reporting failed")
                            }
                        }
                    }
                }
            )
        }
        try {
            val obstruction = Files.writeString(root.resolve("not-a-directory"), "x")
            val store = JvmPrefStore(obstruction.resolve("prefs.json"), SwingDispatcherProvider())
            shouldThrow<IOException> { store.updateDurably { set("key", "value") } }
            check(recorded.await(10, TimeUnit.SECONDS))
            logged.get() shouldBe 1
            store.all().value shouldBe emptyMap()
        } finally {
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
})
