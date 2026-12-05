@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.RendererTestDispatcherProvider
import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import io.kotest.core.spec.style.FreeSpec
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Paths

internal class DesktopCancellationTest : FreeSpec({
    coroutineTestScope = true
    "CLI を協調中止し未完成の出力を回収する" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            run {
                val root = Paths.get(System.getProperty("pictsumu.test.root"))
                val executable = if (System.getProperty(
                        "os.name"
                    ).startsWith("Windows")
                ) {
                    "pictsumu-renderer-cli.exe"
                } else {
                    "pictsumu-renderer-cli"
                }
                val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
                    ?: root.resolve("renderer/target/debug/$executable")
                val dir = Files.createTempDirectory("pictsumu-desktop-cancel-")
                try {
                    val output = dir.resolve("output.png")
                    val request = dir.resolve("request.json")
                    fun jsonPath(path: java.nio.file.Path) = path.toString().replace("\\", "\\\\").replace("\"", "\\\"")
                    Files.writeString(
                        request,
                        """{"version":1,"output":{"filePath":"${jsonPath(
                            output
                        )}","format":"png"},"workDir":"${jsonPath(
                            dir
                        )}","drawCommands":[{"type":"rectFill","left":0,"top":0,""" +
                            """"right":8192,"bottom":8192,"color":"#FF008800"}]}"""
                    )
                    testDesktopRender(cli, scheduler = testScheduler).use { client ->
                        val job = client.start(request)
                        val deadline = System.nanoTime() + 10_000_000_000L
                        while (job.snapshot().progress == null && job.snapshot().exitCode == null &&
                            System.nanoTime() < deadline
                            ) delay(
                                5
                            )
                        (job.snapshot().progress != null) shouldBe true
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                        result.log.contains("cancelled") shouldBe true
                    }
                    Files.exists(output) shouldBe false
                    Files.list(
                        dir
                    ).use { paths -> paths.noneMatch { it.fileName.toString().startsWith(".pictsumu-") } shouldBe true }
                } finally {
                    dir.toFile().deleteRecursively()
                }
            }
        }
    }
    "終了シグナルを無視する子プロセスは時間切れで停止する" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-unresponsive-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(fake, "#!/bin/sh\ntrap '' TERM\nprintf 'PROGRESS 1 2\\n'\nexec sleep 60\n")
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, scheduler = testScheduler).use { client ->
                        val job = client.start(dir.resolve("request"))
                        val deadline = System.nanoTime() + 5_000_000_000L
                        while (job.snapshot().progress == null && job.snapshot().exitCode == null &&
                            System.nanoTime() < deadline
                            ) delay(
                                5
                            )
                        (job.snapshot().progress != null) shouldBe true
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                    }
                } finally {
                    dir.toFile().deleteRecursively()
                }
            }
        }
    }

    "要求を読まない renderer も中止できる" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-unread-request-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(fake, "#!/bin/sh\nexec sleep 60\n")
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, scheduler = testScheduler).use { client ->
                        val job = client.startJson("x".repeat(1024 * 1024))
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                    }
                } finally { dir.toFile().deleteRecursively() }
            }
        }
    }

    "進捗コールバック失敗時も子プロセスを回収する" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-progress-failure-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(fake, "#!/bin/sh\nprintf 'PROGRESS 1 2\\n'\nexec sleep 60\n")
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, scheduler = testScheduler).use { client ->
                        val job = client.startJson("{}") { error("progress callback failed") }
                        val result = job.await()
                        (result.exitCode != 0) shouldBe true
                        result.log.contains("progress callback failed") shouldBe true
                        job.process.isAlive shouldBe false
                    }
                } finally {
                    dir.toFile().deleteRecursively()
                }
            }
        }
    }

    "Windows 制御は準備前の中止を準備完了まで待つ" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-early-cancel-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(
                        fake,
                        """#!/bin/sh
    if [ "${'$'}1" = "__desktop-cancel" ]; then
        [ -n "${'$'}3" ] || exit 2
        kill -TERM "${'$'}2"
        exit ${'$'}?
    fi
    trap 'echo cancelled >&2; exit 1' TERM
    sleep 0.3
    printf 'CONTROL READY\nPROGRESS 1 2\n'
    while :; do sleep 0.05; done
    """
                    )
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, true, scheduler = testScheduler).use { client ->
                        val job = client.start(dir.resolve("request"))
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                        result.log.contains("cancelled") shouldBe true
                        result.log.contains("CONTROL READY") shouldBe false
                        result.log.contains("terminating it") shouldBe false
                    }
                } finally { dir.toFile().deleteRecursively() }
            }
        }
    }

    "Windows 制御の補助プロセスが失敗した場合は記録して終了する" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-helper-failure-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(
                        fake,
                        """#!/bin/sh
    if [ "${'$'}1" = "__desktop-cancel" ]; then exit 2; fi
    trap '' TERM
    printf 'CONTROL READY\nPROGRESS 1 2\n'
    exec sleep 60
    """
                    )
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, true, scheduler = testScheduler).use { client ->
                        val job = client.start(dir.resolve("request"))
                        val deadline = System.nanoTime() + 5_000_000_000L
                        while (job.snapshot().progress == null && job.snapshot().exitCode == null &&
                            System.nanoTime() < deadline
                            ) delay(
                                5
                            )
                        (job.snapshot().progress != null) shouldBe true
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                        result.log.contains("Windows cancellation helper failed") shouldBe true
                        result.log.contains("Windows renderer did not stop") shouldBe true
                    }
                } finally { dir.toFile().deleteRecursively() }
            }
        }
    }

    "Windows 制御の準備通知が届かない子は時間切れで終了する" {
        withContext(RendererTestDispatcherProvider(testScheduler).io) {
            if (!System.getProperty("os.name").startsWith("Windows")) {
                val dir = Files.createTempDirectory("pictsumu-desktop-no-ready-")
                try {
                    val fake = dir.resolve("fake")
                    Files.writeString(fake, "#!/bin/sh\nexec sleep 60\n")
                    fake.toFile().setExecutable(true) shouldBe true
                    testDesktopRender(fake, true, scheduler = testScheduler).use { client ->
                        val job = client.start(dir.resolve("request"))
                        job.cancel()
                        val result = job.await()
                        result.cancelled shouldBe true
                        (result.exitCode != 0) shouldBe true
                        result.log.contains("Windows renderer did not stop") shouldBe true
                        result.log.contains("Windows cancellation helper failed") shouldBe false
                    }
                } finally { dir.toFile().deleteRecursively() }
            }
        }
    }
})
