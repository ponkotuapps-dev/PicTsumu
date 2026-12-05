@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicInteger

internal class AndroidSaveFailureLoggingTest : FreeSpec({
    "作業領域の回収失敗はログと計測に渡し計測側の例外を無視する" {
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
                                if (category == "AndroidCleanup" && ex != null) logged.incrementAndGet()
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
        try {
            val absent = java.io.File(java.nio.file.Files.createTempDirectory("recovery-log").toFile(), "missing")
            try {
                recoverInterruptedWorkDirectories(absent).single().first shouldBe absent.path
                logged.get() shouldBe 1
                recorded.get() shouldBe 1
            } finally {
                requireNotNull(absent.parentFile).deleteRecursively()
            }
        } finally {
            stopKoin()
        }
    }
    "履歴書込み失敗をログと計測に渡し計測側の失敗でも元の失敗を返す" {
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
                                if (category == "AndroidSaveService" && ex != null) logged.incrementAndGet()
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
        try {
            val failure = IllegalStateException("save failed")
            val databaseFailure = IllegalStateException("database failed")
            saveFailureState(failure) { throw databaseFailure } shouldBe SaveState.Failed("save failed")
            failure.suppressedExceptions.toList() shouldBe listOf(databaseFailure)
            logged.get() shouldBe 1
            recorded.get() shouldBe 1
        } finally {
            stopKoin()
        }
    }
})
