@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.cliJvm

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.parsers.CommandLineParser
import com.github.ajalt.clikt.parsers.flatten
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

private fun parseArgs(args: Array<String>): RenderCommand = RenderCommand().also {
    CommandLineParser.parse(it, args.toList()).invocation.flatten().use { invocation -> invocation.toList() }
}

private fun runArgs(args: Array<String>) = runCli(parseArgs(args))

/** 実 renderer を使い、ZIP とディレクトリ入力の出力と後始末を確認する。 */
internal class CliTest : FreeSpec({
    "ヘルプと不正なオプションを Clikt で解析する" {
        shouldThrow<CliktError> { runArgs(arrayOf("--help")) }.statusCode shouldBe 0
        shouldThrow<CliktError> { runArgs(arrayOf("--unknown")) }.statusCode shouldBe 1
        shouldThrow<CliktError> { runArgs(arrayOf("--quality", "abc", "output.jpg")) }.statusCode shouldBe 1
        shouldThrowAny { runArgs(arrayOf("--inDir", "a", "--inZip", "b", "output.png")) }
    }
    "描画前の検証エラーとオプトアウトを解析する" {
        val command = parseArgs(arrayOf("--optOut", "--inDir", "missing", "invalid.ext"))
        command.optOut shouldBe true
        shouldThrowAny { runCli(command) }
        parseArgs(arrayOf("--inDir", "missing", "invalid.ext")).optOut shouldBe false
    }
    "プロファイラーの引数はシェルを経由せず、他のファイルを上書きしない" {
        val root = Files.createTempDirectory("pictsumu-profile-test-")
        try {
            val out = root.resolve("preview.webp")
            val result = root.resolve("callgrind profile.out")
            val args = listOf("renderer path", "render", "request path")
            RendererProfile.fromOptions(null, null, out, null, null) shouldBe null
            RendererProfile.fromOptions("callgrind", result.toString(), out, null, null)!!.wrap(args) shouldBe
                listOf("valgrind", "--tool=callgrind", "--callgrind-out-file=$result") + args
            RendererProfile.fromOptions("perf", result.toString(), out, null, null)!!.wrap(args) shouldBe
                listOf("perf", "record", "--call-graph", "dwarf", "-o", result.toString(), "--") + args
            shouldThrowAny { RendererProfile.fromOptions("callgrind", null, out, null, null) }
            shouldThrowAny { RendererProfile.fromOptions("callgrind", out.toString(), out, null, null) }
            shouldThrowAny { RendererProfile.fromOptions("callgrind", result.toString(), out, root, null) }
            Files.writeString(result, "old")
            shouldThrowAny { RendererProfile.fromOptions("callgrind", result.toString(), out, null, null) }
            Files.readString(result) shouldBe "old"
        } finally { root.toFile().deleteRecursively() }
    }
    "ZIP とディレクトリから同じ PNG を作り入力を保持する" {
        val root = Files.createTempDirectory("pictsumu-cli-test-").toFile()
        try {
            val source = root.resolve("input.png")
            java.io.File("appAndroid/src/androidTest/assets/input.png").copyTo(source)
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        source.absolutePath,
                        sourceSize = ProjectTable.SourceSize(2, 2)
                    )
                ),
                emptyList()
            )
            val settings = ArchiveManifest.Settings(0, 0)
            val zip = root.resolve("export.zip")
            zip.outputStream().use { ArchiveIO.export(it, table, settings) }
            val dir = root.resolve("unpacked").apply { mkdir() }
            ArchiveIO.extract(zip, dir)
            val before = dir.walkTopDown().filter { it.isFile }.associate {
                it.relativeTo(dir).path to it.readBytes()
                    .toList()
            }
            val first = root.resolve("first.png")
            val second = root.resolve("second.png")
            val firstCommand = parseArgs(arrayOf("--optOut", "--inDir", dir.path, first.path))
            firstCommand.optOut shouldBe true
            runCli(firstCommand)
            val secondCommand = parseArgs(arrayOf("--inZip", zip.path, second.path))
            secondCommand.optOut shouldBe false
            runCli(secondCommand)
            first.readBytes().toList() shouldBe second.readBytes().toList()
            val missingSizeZip = root.resolve("missing-size.zip")
            val missingSizeTable = table.copy(cells = table.cells.map { it.copy(sourceSize = null) })
            missingSizeZip.outputStream().use { ArchiveIO.export(it, missingSizeTable, settings) }
            val withMeasuredSize = root.resolve("measured.png")
            runArgs(arrayOf("--inZip", missingSizeZip.path, withMeasuredSize.path))
            first.readBytes().toList() shouldBe withMeasuredSize.readBytes().toList()
            val jpeg = root.resolve("output.jpg")
            val webp = root.resolve("output.webp")
            runArgs(arrayOf("--inDir", dir.path, "--quality", "73", jpeg.path))
            runArgs(arrayOf("--inZip", zip.path, "--quality", "80", webp.path))
            val preview = root.resolve("preview.webp")
            runArgs(
                arrayOf(
                    "--inZip", zip.path, "--previewWidth", "3840", "--previewHeight", "2160", "--previewMaxPixels",
                    "1", preview.path
                )
            )
            // VP8キーフレームの寸法を確認する。
            val bytes = preview.readBytes()
            val chunk = bytes.toString(Charsets.ISO_8859_1).indexOf("VP8 ")
            check(chunk >= 0)
            val w = (bytes[chunk + 14].toInt() and 255) or ((bytes[chunk + 15].toInt() and 63) shl 8)
            val h = (bytes[chunk + 16].toInt() and 255) or ((bytes[chunk + 17].toInt() and 63) shl 8)
            w shouldBe 1
            h shouldBe 1
            shouldThrowAny { runArgs(arrayOf("--inZip", zip.path, "--previewWidth", "1", preview.path)) }
            shouldThrowAny {
                runArgs(
                    arrayOf(
                        "--inZip", zip.path, "--previewWidth", "1", "--previewHeight", "1", "--quality", "90",
                        preview.path
                    )
                )
            }
            shouldThrowAny {
                runArgs(
                    arrayOf(
                        "--inZip", zip.path, "--previewWidth", "7680", "--previewHeight", "4320",
                        "--previewMaxPixels", "16777217", preview.path
                    )
                )
            }
            jpeg.readBytes().take(2) shouldBe listOf(0xff.toByte(), 0xd8.toByte())
            webp.readBytes().slice(8..11).toByteArray().toString(Charsets.US_ASCII) shouldBe "WEBP"
            shouldThrowAny { runArgs(arrayOf("--inDir", dir.path, dir.resolve("modified.png").path)) }
            shouldThrowAny { runArgs(arrayOf("--inDir", dir.path, "--quality", "101", root.resolve("bad.jpg").path)) }
            dir.walkTopDown().filter { it.isFile }
                .associate { it.relativeTo(dir).path to it.readBytes().toList() } shouldBe
                before
            root.listFiles()!!.none { it.name.startsWith(".pictsumu-cli-") } shouldBe true
            shouldThrowAny { runArgs(arrayOf("--inZip", zip.path, root.resolve("invalid.unknown").path)) }
            shouldThrowAny {
                runArgs(
                    arrayOf(
                        "--inZip",
                        zip.path,
                        "--renderer",
                        root.resolve("missing-renderer").path,
                        root.resolve("failed.png").path
                    )
                )
            }
            root.listFiles()!!.none { it.name.startsWith(".pictsumu-cli-") } shouldBe true
        } finally { root.deleteRecursively() }
    }
})
