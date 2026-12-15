@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.stats

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.nio.file.Files
import java.util.Properties
import kotlin.coroutines.cancellation.CancellationException

internal class PostHogTelemetryTest : FreeSpec({
    "exception frames use the PostHog Java raw stacktrace format" {
        val directory = Files.createTempDirectory("telemetry-frames").toFile()
        val notification = Channel<Unit>(Channel.CONFLATED)
        try {
            val queue =
                PostHogEventQueue(
                    "test",
                    mockk(),
                    notifyChannel = notification,
                    uncaughtErrorFile = directory.resolve("uncaught.json"),
                    symbols = Properties().apply {
                        setProperty("map_id", "test-map")
                        setProperty("target", "windows-cli")
                    },
                )
            val failure = IllegalStateException("test").apply {
                stackTrace = arrayOf(
                    StackTraceElement("dev.ponkotuapps.Example", "inner", "Example.kt", 12),
                    StackTraceElement("a.b", "outer", "Example.kt", 9),
                    StackTraceElement("java.lang.Thread", "run", "Thread.java", 10),
                )
            }
            val properties = with(queue) { failure.toProperties() }
            properties.getValue("pictsumu_target").jsonPrimitive.content shouldBe "windows-cli"
            val exception = properties.getValue("\$exception_list").jsonArray.single().jsonObject
            val stack = exception.getValue("stacktrace").jsonObject
            stack.getValue("type").jsonPrimitive.content shouldBe "raw"
            val frames = stack.getValue("frames").jsonArray.map { it.jsonObject }
            frames.map { it.getValue("function").jsonPrimitive.content } shouldBe listOf("run", "outer", "inner")
            frames.all { it.getValue("in_app") == JsonPrimitive(true) } shouldBe true
            frames.all { it.getValue("platform").jsonPrimitive.content == "java" } shouldBe true
            frames.all { it.getValue("map_id").jsonPrimitive.content == "test-map" } shouldBe true
            frames.last().getValue("module").jsonPrimitive.content shouldBe "dev.ponkotuapps.Example"
        } finally {
            notification.close()
            directory.deleteRecursively()
        }
    }
    "uncaught exception persistence follows opt out" {
        val directory = Files.createTempDirectory("telemetry-uncaught").toFile()
        val file = directory.resolve("uncaught.json")
        val notification = Channel<Unit>(Channel.CONFLATED)
        try {
            val queue = PostHogEventQueue("test", mockk(), notifyChannel = notification, uncaughtErrorFile = file)
            var disabled = true
            val telemetry = PostHogTelemetry(mockk(relaxed = true), queue) { disabled }
            telemetry.saveUncaught(IllegalStateException("not recorded"))
            file.exists() shouldBe false
            disabled = false
            telemetry.saveUncaught(IllegalStateException("recorded"))
            file.exists() shouldBe true
            file.readText().contains("recorded") shouldBe true
        } finally {
            notification.close()
            directory.deleteRecursively()
        }
    }
    "opt out is checked for every event and exception" {
        val queue = mockk<PostHogEventQueue>(relaxed = true)
        val sender = mockk<PostHogSender>(relaxed = true)
        var optOut = false
        val telemetry = PostHogTelemetry(sender, queue) { optOut }
        val failure = IllegalStateException("test")
        telemetry.e(failure)
        telemetry.e(IOException("io"))
        telemetry.e(CancellationException("cancel"))
        telemetry.log("first")
        optOut = true
        telemetry.e(IllegalStateException("disabled"))
        telemetry.log("disabled")
        optOut = false
        telemetry.log("second")
        verify(exactly = 1) { queue.ex(failure, null, true) }
        verify(exactly = 1) { queue.ex(any(), any(), any()) }
        verify(exactly = 1) { queue.log("first", null, null) }
        verify(exactly = 1) { queue.log("second", null, null) }
        verify(exactly = 0) { queue.log("disabled", any(), any()) }
        telemetry.close()
        verify(exactly = 1) { queue.close() }
    }
})
