@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.LayoutSource
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO

internal class ExtremeOutputLimitTest : FreeSpec({
    "細長い画像を最低１ピクセルの短辺で CLI に描画する" {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-thin-output-")
        try {
            val source = dir.resolve("source.png")
            val bitmap = BufferedImage(10_000, 1, BufferedImage.TYPE_INT_ARGB)
            for (x in 0 until bitmap.width) bitmap.setRGB(x, 0, 0xffff0000u.toInt())
            ImageIO.write(bitmap, "png", source.toFile())
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                emptyList(),
                ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 10)),
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 10_000, 1)),
                output.toString(),
                dir.toString()
            )
            request.outputSize() shouldBe (10 to 1)
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { it.start(spec).await().exitCode shouldBe 0 }
            val result = ImageIO.read(output.toFile())
            result.width shouldBe 10
            result.height shouldBe 1
            for (x in 0 until result.width) result.getRGB(x, 0) shouldBe 0xffff0000u.toInt()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
})
