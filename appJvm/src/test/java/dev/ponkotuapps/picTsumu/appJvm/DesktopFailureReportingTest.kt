package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlinx.coroutines.runBlocking

class DesktopFailureReportingTest : FreeSpec({
    "読込み失敗をログと例外計測へ送り計測側の失敗でも状態を更新する" {
        val root = Files.createTempDirectory("pictsumu-desktop-report-")
        Files.writeString(root.resolve("project.json"), "broken")
        val logged = AtomicInteger()
        val recorded = AtomicInteger()
        startKoin {
            modules(module {
                single<LogTag.Printer> {
                    object : LogTag.Printer {
                        override fun log(tag: String, category: String, lv: LogTag.LogLv, ex: Throwable?, message: String?) {
                            if (category == "DesktopController" && ex != null) logged.incrementAndGet()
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
            })
        }
        val controller = DesktopController(root, root.resolve("unused-cli"))
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!controller.loadFailed) {
                check(System.nanoTime() < deadline) { "load timed out" }
                Thread.sleep(10)
            }
            logged.get() shouldBe 1
            recorded.get() shouldBe 1
            controller.uiState.isBusy shouldBe false
        } finally {
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
})
