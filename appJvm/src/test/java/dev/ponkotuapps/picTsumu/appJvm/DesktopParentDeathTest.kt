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
            val job = renderer.start(Path.of(args[1]))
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
    "強制終了した Desktop の子 renderer は未完成画像を公開せず終了する" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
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
            record("START work=$root; output bound=2048x8192")
            val renderer = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Path::of)
                ?: project.resolve("renderer/target/debug/pictsumu-renderer-cli")
            val output = root.resolve("output.png")
            val request = root.resolve("request.json")
            val spec = buildJsonObject {
                put("version", 1)
                put("output", buildJsonObject { put("filePath", output.toString()); put("format", "png") })
                put("workDir", root.toString())
                put("drawCommands", buildJsonArray { add(buildJsonObject {
                    put("type", "rectFill"); put("left", 0); put("top", 0)
                    put("right", 2048); put("bottom", 8192); put("color", "#FF008800")
                }) })
            }
            Files.writeString(request, spec.toString())
            val java = Path.of(System.getProperty("java.home"), "bin", "java")
            val harness = ProcessBuilder(java.toString(), "-cp", System.getProperty("pictsumu.test.classpath"),
                ParentDeathHarness::class.java.name, renderer.toString(), request.toString())
                .redirectErrorStream(true).start()
            val reader = Executors.newSingleThreadExecutor()
            var worker: ProcessHandle? = null
            try {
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
                if (harness.isAlive) harness.destroyForcibly()
                if (worker?.isAlive == true) worker.destroyForcibly()
                harness.waitFor(10, TimeUnit.SECONDS)
                reader.shutdownNow()
                root.toFile().deleteRecursively()
                record("CLEANUP completed")
            }
        }
    }
})
