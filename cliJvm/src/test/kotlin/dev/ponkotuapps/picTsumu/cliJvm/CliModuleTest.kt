@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.cliJvm

import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.stats.PostHogSender
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class CliModuleTest : FreeSpec({
    "CLI classpath excludes Compose and Skiko" {
        val loader = CliModuleTest::class.java.classLoader
        loader.getResource("androidx/compose/runtime/Composer.class") shouldBe null
        loader.getResource("androidx/compose/ui/Modifier.class") shouldBe null
        loader.getResource("org/jetbrains/compose/resources/StringResource.class") shouldBe null
        loader.getResource("org/jetbrains/skiko/SkiaLayer.class") shouldBe null
    }

    "real sender starts and stops through the CLI module" {
        val directory = Files.createTempDirectory("pictsumu-cli-sender-")
        val app = startKoin { modules(cliModule({ true }, directory)) }
        try {
            val telemetry = app.koin.get<Telemetry>() as PostHogTelemetry
            telemetry.log("disabled")
            telemetry.close()
            withTimeout(5.seconds) { telemetry.sender.senderJob.join() }
            app.koin.get<TelemetryEventDao>().oldest(10).size shouldBe 0
        } finally {
            stopKoin()
            directory.toFile().deleteRecursively()
        }
    }
    "CLI DI supplies telemetry and follows the opt-out value" {
        val directory = Files.createTempDirectory("pictsumu-cli-di-")
        val disabled = AtomicBoolean(true)
        val channel = Channel<Unit>(Channel.CONFLATED)
        val sender = mockk<PostHogSender> {
            every { notifyChannel } returns channel
            every { senderJob } returns Job()
        }
        val app = startKoin {
            modules(cliModule({ disabled.get() }, directory), module { single<PostHogSender> { sender } })
        }
        try {
            app.koin.get<DispatcherProvider>()
            val telemetry = app.koin.get<Telemetry>()
            val dao = app.koin.get<TelemetryEventDao>()
            telemetry.log("disabled")
            telemetry.e(IllegalStateException("disabled"))
            delay(100.milliseconds)
            dao.oldest(10).size shouldBe 0
            disabled.set(false)
            telemetry.log("enabled")
            withTimeout(5.seconds) {
                while (dao.oldest(10).isEmpty()) delay(10.milliseconds)
            }
            dao.oldest(10).size shouldBe 1
            telemetry.close()
            Files.readString(directory.resolve("installation-id")).trim().isNotEmpty() shouldBe true
        } finally {
            channel.close()
            stopKoin()
            directory.toFile().deleteRecursively()
        }
    }
})
