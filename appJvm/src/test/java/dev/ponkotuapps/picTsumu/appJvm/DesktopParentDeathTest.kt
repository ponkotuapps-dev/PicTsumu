@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Child JVM represents the Desktop process; its renderer must stop if it is killed. */
object ParentDeathHarness {
    @JvmStatic
    fun main(args: Array<String>) = runBlocking(SwingDispatcherProvider().io) {
        testDesktopRender(Path.of(args[0])).use { renderer ->
            val request = Path.of(args[1])
            val job = if (args[2] == "thumbnail") renderer.startThumbnail(request) else renderer.start(request)
            withTimeout(15.seconds) {
                while (job.snapshot().progress == null && job.snapshot().exitCode == null)
                    delay(5.milliseconds)
            }
            check(job.snapshot().progress != null) { "renderer did not start" }
            println("CHILD ${job.process.pid()}")
            System.out.flush()
            delay(60.seconds)
        }
    }
}

/** Durable trace, including the PIDs and start times of the owned processes. */
private fun record(trace: Path, message: String) {
    val bytes = "${Instant.now()} $message\n".toByteArray()
    FileChannel.open(
        trace,
        StandardOpenOption.CREATE,
        StandardOpenOption.WRITE,
        StandardOpenOption.APPEND,
    ).use {
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) it.write(buffer)
        it.force(true)
    }
}

/** Prepare the input and request on the test's IO dispatcher. */
private fun prepareRequest(root: Path, renderer: Path, command: String): Path {
    val output = root.resolve("output.png")
    val input = root.resolve("input.png")
    val thumbnail = command == "thumbnail"
    val request = root.resolve("request.json")
    val spec = buildJsonObject {
        put("version", 1)
        put(
            "output",
            buildJsonObject {
                put("filePath", (if (thumbnail) input else output).toString())
                put("format", "png")
            },
        )
        put("workDir", root.toString())
        put(
            "drawCommands",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "rectFill")
                        put("left", 0)
                        put("top", 0)
                        put("right", 2048)
                        put("bottom", 8192)
                        put("color", "#FF008800")
                    },
                )
            },
        )
    }
    Files.writeString(request, spec.toString())
    if (thumbnail) {
        testDesktopRender(renderer).use { preparation ->
            preparation.start(request).await().exitCode shouldBe 0
        }
        Files.writeString(
            request,
            buildJsonObject {
                put("inFile", input.toString())
                put("outFile", output.toString())
                put("maxWidth", 2048)
                put("maxHeight", 8192)
            }.toString(),
        )
    }
    return request
}

/** Read the progress notification and test the renderer's parent-death contract. */
// Detekt 1.x does not resolve supervisorScope's suspend contract with this coroutines version.
@Suppress("RedundantSuspendModifier")
private suspend fun verifyParentDeath(
    dispatchers: DispatcherProvider,
    java: Path,
    renderer: Path,
    request: Path,
    command: String,
    trace: Path,
) = supervisorScope {
    val harness = ProcessBuilder(
        java.toString(),
        ParentDeathHarness::class.java.name,
        renderer.toString(),
        request.toString(),
        command,
    )
        .apply { environment()["CLASSPATH"] = System.getProperty("pictsumu.test.classpath") }
        .redirectErrorStream(true).start()
    val workers = mutableSetOf<ProcessHandle>()
    val reader = async(dispatchers.io) {
        harness.inputStream.bufferedReader().useLines { lines ->
            lines.firstOrNull { it.startsWith("CHILD ") } ?: error("harness exited before renderer progress")
        }
    }
    try {
        record(trace, "HARNESS pid=${harness.pid()} start=${harness.info().startInstant()}")
        val response = withTimeout(20.seconds) { reader.await() }
        val worker = ProcessHandle.of(response.removePrefix("CHILD ").toLong()).orElseThrow()
        check(harness.descendants().use { children -> children.anyMatch { it == worker } })
        workers.add(worker)
        worker.isAlive shouldBe true
        record(
            trace,
            "PROGRESS renderer=${worker.pid()} start=${worker.info().startInstant()}; " +
                "killing test JVM=${harness.pid()}",
        )
        harness.destroyForcibly()
        withTimeout(10.seconds) { harness.onExit().await() }
        record(trace, "PARENT_EXITED; waiting for renderer")
        withTimeout(15.seconds) { worker.onExit().await() }
        val root = request.parent
        Files.exists(root.resolve("output.png")) shouldBe false
        Files.list(root).use { entries ->
            entries.noneMatch {
                @Suppress("SpellCheckingInspection")
                it.fileName.toString().startsWith(".pictsumu-")
            } shouldBe true
        }
        record(trace, "PASS renderer exited; no published output or temporary files")
    } finally {
        withContext(NonCancellable + dispatchers.io) {
            // Terminate the process-side pipe before joining the blocking reader.
            try {
                harness.descendants().use { children -> workers.addAll(children.toList()) }
                if (harness.isAlive) harness.destroy()
                workers.forEach { if (it.isAlive) it.destroy() }
                if (withTimeoutOrNull(2.seconds) { harness.onExit().await() } == null) harness.destroyForcibly()
                workers.forEach { if (it.isAlive) it.destroyForcibly() }
                withTimeout(10.seconds) { harness.onExit().await() }
                for (worker in workers) withTimeout(10.seconds) { worker.onExit().await() }
            } finally {
                reader.cancelAndJoin()
            }
        }
    }
}

internal class DesktopParentDeathTest : FreeSpec(
    {
        for (command in listOf("render", "thumbnail")) {
            "$command: 強制終了した Desktop の子 renderer は未完成画像を公開せず終了する" {
                val dispatchers = SwingDispatcherProvider()
                withContext(dispatchers.io) {
                    val project = Path.of(System.getProperty("pictsumu.test.root"))
                    val parent = Files.createDirectories(project.resolve("test-reports"))
                    val root = Files.createTempDirectory(parent, "desktop-parent-death-")
                    val trace = parent.resolve("${root.fileName}.log")
                    try {
                        record(trace, "START command=$command work=$root; output bound=2048x8192")
                        val windows = System.getProperty("os.name").startsWith("Windows")
                        val renderer = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Path::of)
                            ?: project.resolve(
                                if (windows) {
                                    "renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe"
                                } else {
                                    "renderer/target/debug/pictsumu-renderer-cli"
                                },
                            )
                        val request = prepareRequest(root, renderer, command)
                        val java = Path.of(System.getProperty("java.home"), "bin", if (windows) "java.exe" else "java")
                        verifyParentDeath(dispatchers, java, renderer, request, command, trace)
                    } finally {
                        withContext(NonCancellable + dispatchers.io) {
                            root.toFile().deleteRecursively()
                            record(trace, "CLEANUP completed")
                        }
                    }
                }
            }
        }
    },
)
