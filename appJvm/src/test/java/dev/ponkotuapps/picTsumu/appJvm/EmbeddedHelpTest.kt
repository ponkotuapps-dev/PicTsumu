package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.net.URI
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class EmbeddedHelpTest : FreeSpec({
    "展開されたリソースから相対パスを維持してヘルプをコピーする" {
        val root = Files.createTempDirectory("pictsumu-help-")
        try {
            val source = root.resolve("resources/help")
            Files.createDirectories(source.resolve("images"))
            Files.writeString(source.resolve("index.html"), "example")
            Files.writeString(source.resolve("images/icon.png"), "image")
            val output = root.resolve("output")
            extractEmbeddedHelp(output, source.resolve("index.html").toUri().toURL()) shouldBe
                output.resolve("index.html")
            Files.readString(output.resolve("index.html")) shouldBe "example"
            Files.readString(output.resolve("images/icon.png")) shouldBe "image"
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    "JARからhelp以下の全資源だけを抽出する" {
        val root = Files.createTempDirectory("pictsumu-help-jar-")
        try {
            val archive = root.resolve("help.jar")
            ZipOutputStream(Files.newOutputStream(archive)).use { zip ->
                mapOf(
                    "help/index.html" to "index",
                    "help/images/icon.png" to "picture",
                    "help/help.js" to "script",
                    "other.txt" to "not help",
                ).forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray())
                    zip.closeEntry()
                }
            }
            val index = URI.create("jar:${archive.toUri()}!/help/index.html").toURL()
            val output = root.resolve("output")
            extractEmbeddedHelp(output, index) shouldBe output.resolve("index.html")
            Files.readString(output.resolve("index.html")) shouldBe "index"
            Files.readString(output.resolve("images/icon.png")) shouldBe "picture"
            Files.readString(output.resolve("help.js")) shouldBe "script"
            Files.exists(output.resolve("other.txt")) shouldBe false
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    "実際に組み込まれたヘルプも既定のclasspathから展開できる" {
        val root = Files.createTempDirectory("pictsumu-help-actual-")
        try {
            val index = extractEmbeddedHelp(root)
            Files.isRegularFile(index) shouldBe true
            Files.isRegularFile(root.resolve("usage.html")) shouldBe true
            Files.isRegularFile(root.resolve("images/output-layout.png")) shouldBe true
        } finally {
            root.toFile().deleteRecursively()
        }
    }
})
