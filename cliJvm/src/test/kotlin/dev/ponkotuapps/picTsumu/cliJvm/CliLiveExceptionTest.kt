@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.cliJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path

/** CLI 本体の画像生成で合成した失敗を起こし、送信挙動を調べる。受信確認は別途行う。 */
internal class CliLiveExceptionTest : FreeSpec({
    "produce a renderer startup failure in the CLI process" {
        val runId = System.getenv("PICTSUMU_POSTHOG_EXCEPTION_PROBE")
        if (!runId.isNullOrBlank()) {
            val root = Files.createTempDirectory("pictsumu-cli-exception-").toFile()
            try {
                val input = root.resolve("image.png")
                java.io.File("appAndroid/src/androidTest/assets/input.png").copyTo(input)
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            input.absolutePath,
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
                val archive = root.resolve("input.zip")
                archive.outputStream().use { ArchiveIO.export(it, table, ArchiveManifest.Settings(0, 0)) }
                val home = System.getenv("PICTSUMU_POSTHOG_PROBE_HOME")?.takeIf { it.isNotBlank() }
                    ?.let { java.io.File(it) } ?: root.resolve("home")
                home.mkdirs()
                val missingRenderer = root.resolve("pictsumu_exception_probe_cliJvm_$runId")
                val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
                val jar = Path.of("cliJvm/build/libs/picTsumuCli-fat.jar").toAbsolutePath().toString()
                val process = ProcessBuilder(
                    java, "-Duser.home=${home.absolutePath}", "-Dpictsumu.debug=true", "-jar", jar,
                    "--inZip", archive.absolutePath, "--renderer", missingRenderer.absolutePath,
                    root.resolve("result.png").absolutePath
                ).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                process.waitFor() shouldBe 1
                check(output.contains("pictsumu_exception_probe_cliJvm_$runId"))
                println(output)
            } finally { root.deleteRecursively() }
        }
    }
})
