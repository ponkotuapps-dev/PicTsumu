package dev.ponkotuapps.picTsumu.cliJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.parsers.CommandLineParser
import com.github.ajalt.clikt.parsers.flatten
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
class CliTest : FreeSpec({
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
    "ZIP とディレクトリから同じ PNG を作り入力を保持する" {
        val root = Files.createTempDirectory("pictsumu-cli-test-").toFile()
        try {
            val source = root.resolve("input.png")
            java.io.File("appAndroid/src/androidTest/assets/input.png").copyTo(source)
            val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, source.absolutePath,
                sourceSize = ProjectTable.SourceSize(2, 2))), emptyList())
            val settings = ArchiveManifest.Settings(0, 0)
            val zip = root.resolve("export.zip")
            zip.outputStream().use { ArchiveIO.export(it, table, settings) }
            val dir = root.resolve("unpacked").apply { mkdir() }
            ArchiveIO.extract(zip, dir)
            val before = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to it.readBytes().toList() }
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
            jpeg.readBytes().take(2) shouldBe listOf(0xff.toByte(), 0xd8.toByte())
            webp.readBytes().slice(8..11).toByteArray().toString(Charsets.US_ASCII) shouldBe "WEBP"
            shouldThrowAny { runArgs(arrayOf("--inDir", dir.path, dir.resolve("modified.png").path)) }
            shouldThrowAny { runArgs(arrayOf("--inDir", dir.path, "--quality", "101", root.resolve("bad.jpg").path)) }
            dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir).path to it.readBytes().toList() } shouldBe before
            root.listFiles()!!.none { it.name.startsWith(".pictsumu-cli-") } shouldBe true
            shouldThrowAny { runArgs(arrayOf("--inZip", zip.path, root.resolve("invalid.unknown").path)) }
            shouldThrowAny { runArgs(arrayOf("--inZip", zip.path, "--renderer", root.resolve("missing-renderer").path, root.resolve("failed.png").path)) }
            root.listFiles()!!.none { it.name.startsWith(".pictsumu-cli-") } shouldBe true
        } finally { root.deleteRecursively() }
    }
})
