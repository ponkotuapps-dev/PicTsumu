package dev.ponkotuapps.picTsumu.appJvm.desktop

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.appJvm.DesktopProjectRepository
import dev.ponkotuapps.picTsumu.appJvm.DesktopRender
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.ImageFileFormat
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO

class ImportDefaultsTest : FreeSpec({
    "画像追加時の設定を保存し、その後の既定値変更から独立させる" {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get) ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val directory = Files.createTempDirectory("pictsumu-import-defaults-")
        try {
            val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()
            val preferences = AppPref(PrefStoreMock())
            preferences.cellPaddingLeft.set(7)
            preferences.outImageFormat.set(ImageFileFormat.WebP)
            preferences.outWebpQuality.set(100)
            preferences.cellSizeLimitMode.set(ProjectTable.LimitMode.LONG_WITHIN)
            preferences.cellSizeLimitValue.set(123)
            DesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(directory, renderer, preferences)
                val imported = repository.importAt(ByteArrayInputStream(png), 0, 0)
                imported.cells.single().settings.padding.left shouldBe 7L
                imported.output.format shouldBe ProjectTable.OutputFormat.WEBP
                imported.output.webpQuality shouldBe 100
                imported.cells.single().settings.sizeLimit shouldBe ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 123)
                preferences.cellPaddingLeft.set(13)
                preferences.outImageFormat.set(ImageFileFormat.Jpeg)
                repository.load().cells.single().settings.padding.left shouldBe 7L
                repository.load().output.format shouldBe ProjectTable.OutputFormat.WEBP
            }
        } finally { directory.toFile().deleteRecursively() }
    }
})
