@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.stats

import androidx.room.Room
import com.sun.net.httpserver.HttpServer
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class PostHogModuleTest : FreeSpec({
    "DI pipeline sends events and exceptions with the persistent installation ID" {
        val directory = Files.createTempDirectory("telemetry-module").toFile()
        val received = ConcurrentLinkedQueue<Pair<String, String>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val batch = Json.parseToJsonElement(request.requestBody.bufferedReader().readText())
                .jsonObject.getValue("batch").jsonArray
            val results = batch.associate { element ->
                val event = element.jsonObject
                received.add(
                    event.getValue("event").jsonPrimitive.content to event.getValue("distinct_id").jsonPrimitive.content
                )
                event.getValue("uuid").jsonPrimitive.content to mapOf("result" to "ok")
            }
            val bytes = Json.encodeToString(mapOf("results" to results)).toByteArray()
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        server.start()
        val disabled = AtomicBoolean(false)
        val app = startKoin {
            modules(
                module {
                    single<DispatcherProvider> {
                        object : DispatcherProvider by testDispatchers {
                            override val main = testDispatchers.io
                            override val mainImmediate = testDispatchers.io
                            override val io = testDispatchers.io
                        }
                    }
                },
                postHogModule(directory, {
                    buildTelemetryDatabase(
                        Room.databaseBuilder<TelemetryDatabase>(directory.resolve("events.db").absolutePath)
                    )
                }, { disabled.get() }),
                module {
                    single { PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}") }
                    single<PostHogSender> {
                        PostHogSenderJvm(
                            params = PostHogSenderParams(apiCallInterval = 0.seconds, lazyDuration = 0.seconds)
                        )
                    }
                },
            )
        }
        try {
            val telemetry = app.koin.get<Telemetry>() as PostHogTelemetry
            telemetry.log("integration_event")
            telemetry.e(IllegalStateException("integration_exception"))
            withTimeout(10.seconds) {
                while (received.size < 2) delay(10.milliseconds)
            }
            val id = directory.resolve("installation-id").readText().trim()
            received.toList().map { it.first }.toSet() shouldBe setOf("integration_event", "\$exception")
            received.all { it.second == id } shouldBe true
            disabled.set(true)
            telemetry.log("disabled")
            telemetry.e(IllegalStateException("disabled"))
            delay(100.milliseconds)
            received.size shouldBe 2
            telemetry.close()
            withTimeout(5.seconds) { telemetry.sender.senderJob.join() }
        } finally {
            stopKoin()
            server.stop(0)
            directory.deleteRecursively()
        }
    }
})
