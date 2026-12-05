@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopProjectRepository
import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.ImageFileFormat
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO

internal class ImportDefaultsTest : FreeSpec({
    "サムネイルは固定256pxではなく現在のプレビュー画素数上限で生成する" {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val directory = Files.createTempDirectory("pictsumu-thumbnail-limit-")
        try {
            val png = ByteArrayOutputStream().also {
                ImageIO.write(BufferedImage(512, 256, BufferedImage.TYPE_INT_ARGB), "png", it)
            }.toByteArray()
            val preferences = AppPref(PrefStoreMock())
            testDesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(directory, renderer, preferences)
                fun dimensions(cell: ProjectTable.Cell): Pair<Int, Int> {
                    val image = checkNotNull(dev.ponkotuapps.picTsumu.appJvm.loadThumbnail(cell.imageFile))
                    return image.width to image.height
                }
                val first = repository.importAt(ByteArrayInputStream(png), 0, 0).cells.single()
                dimensions(first) shouldBe (512 to 256)
                preferences.previewMaxPixels.set(8192)
                val second = repository.importAt(ByteArrayInputStream(png), 1, 0).cells.last()
                dimensions(second) shouldBe (128 to 64)
                second.sourceSize shouldBe ProjectTable.SourceSize(512, 256)
                preferences.previewMaxPixels.set(16_777_216)
                for ((index, size) in listOf(8192 to 128, 128 to 8192).withIndex()) {
                    val large = ByteArrayOutputStream().also {
                        ImageIO.write(BufferedImage(size.first, size.second, BufferedImage.TYPE_INT_ARGB), "png", it)
                    }.toByteArray()
                    val cell = repository.importAt(ByteArrayInputStream(large), index + 2, 0).cells.last()
                    dimensions(cell) shouldBe (size.first / 2 to size.second / 2)
                    cell.sourceSize shouldBe ProjectTable.SourceSize(size.first.toLong(), size.second.toLong())
                }
            }
        } finally { directory.toFile().deleteRecursively() }
    }
    "画像追加時の設定を保存し、その後の既定値変更から独立させる" {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val directory = Files.createTempDirectory("pictsumu-import-defaults-")
        try {
            val png = ByteArrayOutputStream().also {
                ImageIO.write(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", it)
            }.toByteArray()
            val preferences = AppPref(PrefStoreMock())
            preferences.cellPaddingLeft.set(7)
            preferences.outImageFormat.set(ImageFileFormat.WebP)
            preferences.outWebpQuality.set(100)
            preferences.cellSizeLimitMode.set(ProjectTable.LimitMode.LONG_WITHIN)
            preferences.cellSizeLimitValue.set(123)
            testDesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(directory, renderer, preferences)
                val imported = repository.importAt(ByteArrayInputStream(png), 0, 0)
                imported.cells.single().settings.padding.left shouldBe 7L
                imported.output.format shouldBe ProjectTable.OutputFormat.WEBP
                imported.output.webpQuality shouldBe 100
                imported.cells.single().settings.sizeLimit shouldBe
                    ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 123)
                preferences.cellPaddingLeft.set(13)
                preferences.outImageFormat.set(ImageFileFormat.Jpeg)
                repository.load().cells.single().settings.padding.left shouldBe 7L
                repository.load().output.format shouldBe ProjectTable.OutputFormat.WEBP
            }
        } finally { directory.toFile().deleteRecursively() }
    }
})
