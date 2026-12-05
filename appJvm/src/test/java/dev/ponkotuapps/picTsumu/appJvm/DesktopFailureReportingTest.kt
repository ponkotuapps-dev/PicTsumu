@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities

internal class DesktopFailureReportingTest : FreeSpec({
    "読込み失敗をログと例外計測へ送り計測側の失敗でも状態を更新する" {
        val root = Files.createTempDirectory("pictsumu-desktop-report-")
        Files.writeString(root.resolve("project.json"), "broken")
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
                                if (category == "OperationFailure" && ex != null) logged.incrementAndGet()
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
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!controller.loadFailed) {
                check(System.nanoTime() < deadline) { "load timed out" }
                delay(10)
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
    "ダイアログ操作の未捕捉例外はログ・計測・画面通知へ伝え、所有者終了で待機を取消する" {
        val root = Files.createTempDirectory("pictsumu-dialog-report-")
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
                                if (category == "DialogScope" && ex != null) logged.incrementAndGet()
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
                                error("test reporting failure")
                            }
                        }
                    }
                }
            )
        }
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        val closed = CountDownLatch(1)
        try {
            withTimeout(5_000) { controller.picTsumuController.dialogScope.launch { error("dialog failed") }.join() }
            SwingUtilities.invokeAndWait {
                check(controller.error != null)
                controller.picTsumuController.dialogController.onDismissError()
                controller.error shouldBe null
            }
            logged.get() shouldBe 1
            recorded.get() shouldBe 1
            val pending = controller.picTsumuController.dialogScope.launch { awaitCancellation() }
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            withTimeout(5_000) { pending.join() }
            pending.isCancelled shouldBe true
            logged.get() shouldBe 1
            recorded.get() shouldBe 1
        } finally {
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
})
