package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.channels.FileChannel
import java.nio.ByteBuffer
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Child JVM represents the Desktop process; its renderer must stop if it is killed. */
object ParentDeathHarness {
    @JvmStatic fun main(args: Array<String>) {
        DesktopRender(Path.of(args[0])).use { renderer ->
            val request = Path.of(args[1])
            val job = if (args[2] == "thumbnail") renderer.startThumbnail(request) else renderer.start(request)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (job.snapshot().progress == null && job.snapshot().exitCode == null && System.nanoTime() < deadline) Thread.sleep(5)
            check(job.snapshot().progress != null) { "renderer did not start" }
            println("CHILD ${job.process.pid()}")
            System.out.flush()
            Thread.sleep(60_000)
        }
    }
}

class DesktopParentDeathTest : FreeSpec({
    for (command in listOf("render", "thumbnail")) {
        "$command: 強制終了した Desktop の子 renderer は未完成画像を公開せず終了する" {
            val project = Path.of(System.getProperty("pictsumu.test.root"))
            val parent = Files.createDirectories(project.resolve("test-reports"))
            val root = Files.createTempDirectory(parent, "desktop-parent-death-")
            val trace = parent.resolve("${root.fileName}.log")
            fun record(message: String) {
                val bytes = "${Instant.now()} $message\n".toByteArray()
                FileChannel.open(trace, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND).use {
                    val buffer = ByteBuffer.wrap(bytes)
                    while (buffer.hasRemaining()) it.write(buffer)
                    it.force(true)
                }
            }
            record("START command=$command work=$root; output bound=2048x8192")
            val windows = System.getProperty("os.name").startsWith("Windows")
            val renderer = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Path::of)
                ?: project.resolve(if (windows) "renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe" else "renderer/target/debug/pictsumu-renderer-cli")
            val output = root.resolve("output.png")
            val input = root.resolve("input.png")
            val thumbnail = command == "thumbnail"
            val request = root.resolve("request.json")
            val spec = buildJsonObject {
                put("version", 1)
                put("output", buildJsonObject { put("filePath", (if (thumbnail) input else output).toString()); put("format", "png") })
                put("workDir", root.toString())
                put("drawCommands", buildJsonArray { add(buildJsonObject {
                    put("type", "rectFill"); put("left", 0); put("top", 0)
                    put("right", 2048); put("bottom", 8192); put("color", "#FF008800")
                }) })
            }
            Files.writeString(request, spec.toString())
            if (thumbnail) {
                DesktopRender(renderer).use { preparation ->
                    preparation.start(request).await().exitCode shouldBe 0
                }
                Files.writeString(request, buildJsonObject {
                    put("inFile", input.toString())
                    put("outFile", output.toString())
                    put("maxWidth", 2048)
                    put("maxHeight", 8192)
                }.toString())
            }
            val java = Path.of(System.getProperty("java.home"), "bin", if (windows) "java.exe" else "java")
            val harness = ProcessBuilder(java.toString(), ParentDeathHarness::class.java.name, renderer.toString(), request.toString(), command)
                .apply { environment()["CLASSPATH"] = System.getProperty("pictsumu.test.classpath") }
                .redirectErrorStream(true).start()
            val reader = Executors.newSingleThreadExecutor()
            var worker: ProcessHandle? = null
            try {
                record("HARNESS pid=${harness.pid()} start=${harness.info().startInstant()}")
                val response = reader.submit<String> {
                    harness.inputStream.bufferedReader().useLines { lines ->
                        lines.firstOrNull { it.startsWith("CHILD ") } ?: error("harness exited before renderer progress")
                    }
                }.get(20, TimeUnit.SECONDS)
                worker = ProcessHandle.of(response.removePrefix("CHILD ").toLong()).orElseThrow()
                worker.isAlive shouldBe true
                record("PROGRESS renderer=${worker.pid()}; killing test JVM=${harness.pid()}")
                harness.destroyForcibly()
                harness.waitFor(10, TimeUnit.SECONDS) shouldBe true
                record("PARENT_EXITED; waiting for renderer")
                worker.onExit().get(15, TimeUnit.SECONDS)
                Files.exists(output) shouldBe false
                Files.list(root).use { entries ->
                    entries.noneMatch { it.fileName.toString().startsWith(".pictsumu-") } shouldBe true
                }
                record("PASS renderer exited; no published output or temporary files")
            } finally {
                val descendants = harness.descendants().toList()
                if (harness.isAlive) harness.destroyForcibly()
                descendants.forEach { if (it.isAlive) it.destroyForcibly() }
                if (worker?.isAlive == true) worker.destroyForcibly()
                harness.waitFor(10, TimeUnit.SECONDS)
                reader.shutdownNow()
                root.toFile().deleteRecursively()
                record("CLEANUP completed")
            }
        }
    }
})
