@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopRender
import dev.ponkotuapps.picTsumu.appJvm.RendererTestDispatcherProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class DesktopRenderTest {
    @Test fun realCliReportsProgressAndRenders() = runTest {
        val dispatchers = RendererTestDispatcherProvider(testScheduler)
        withContext(dispatchers.io) {
            val root = Paths.get(System.getProperty("pictsumu.test.root"))
            val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
                ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
            val dir = Files.createTempDirectory("pictsumu-client-")
            try {
                val output = dir.resolve("out.png")
                val request = dir.resolve("request.json")
                val json = kotlinx.serialization.json.buildJsonObject {
                    put("version", kotlinx.serialization.json.JsonPrimitive(1))
                    put(
                        "output",
                        kotlinx.serialization.json.buildJsonObject {
                            put("filePath", kotlinx.serialization.json.JsonPrimitive(output.toString()))
                            put("format", kotlinx.serialization.json.JsonPrimitive("png"))
                        }
                    )
                    put("workDir", kotlinx.serialization.json.JsonPrimitive(dir.toString()))
                    put(
                        "drawCommands",
                        kotlinx.serialization.json.buildJsonArray {
                            add(
                                kotlinx.serialization.json.buildJsonObject {
                                    put("type", kotlinx.serialization.json.JsonPrimitive("rectFill"))
                                    put("left", kotlinx.serialization.json.JsonPrimitive(0))
                                    put("top", kotlinx.serialization.json.JsonPrimitive(0))
                                    put("right", kotlinx.serialization.json.JsonPrimitive(3))
                                    put("bottom", kotlinx.serialization.json.JsonPrimitive(2))
                                    put("color", kotlinx.serialization.json.JsonPrimitive("#FFFF0000"))
                                }
                            )
                        }
                    )
                }
                Files.writeString(request, json.toString())
                DesktopRender(cli, dispatchers).use { client ->
                    val result = client.start(request).await()
                    assertEquals(0, result.exitCode)
                    assertEquals(DesktopRender.Progress(2, 2), result.progress)
                    assertTrue(result.log.contains("Render completed"))
                    assertFalse(result.cancelled)
                    assertTrue(Files.exists(output))
                }
            } finally { dir.toFile().deleteRecursively() }
        }
    }

    @Test fun cancellationStopsChildAndForbidsParallelJobs() = runTest {
        if (System.getProperty("os.name").startsWith("Windows")) return@runTest
        val dispatchers = RendererTestDispatcherProvider(testScheduler)
        withContext(dispatchers.io) {
            val dir = Files.createTempDirectory("pictsumu-client-cancel-")
            try {
                val fake = dir.resolve("fake")
                Files.writeString(
                    fake,
                    "#!/bin/sh\nprintf 'PROGRESS 1 9\\nWARNING caution\\nworking\\n'\nexec sleep 60\n",
                )
                assertTrue(fake.toFile().setExecutable(true))
                DesktopRender(fake, dispatchers).use { client ->
                    val job = client.start(dir.resolve("request"))
                    kotlin.test.assertFailsWith<IllegalStateException> { client.start(dir.resolve("second")) }
                    val deadline = System.nanoTime() + 5_000_000_000L
                    while (job.snapshot().warnings.isEmpty() && System.nanoTime() < deadline) delay(10.milliseconds)
                    job.cancel()
                    val result = job.await()
                    assertTrue(result.cancelled)
                    assertEquals(DesktopRender.Progress(1, 9), result.progress)
                    assertEquals(listOf("caution"), result.warnings)
                    assertTrue(result.log.contains("working"))
                }
            } finally { dir.toFile().deleteRecursively() }
        }
    }
}
