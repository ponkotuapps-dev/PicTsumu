@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** 実 renderer を使い、確認後の復元と失敗時の空表を確認する。 */
internal class DesktopArchiveRestoreTest : FreeSpec({
    "復元時に管理コピーとサムネイルを作り、出力設定を保持する" {
        val root = Files.createTempDirectory("pictsumu-archive-restore-")
        try {
            val projectRoot = root.resolve("project").also(Files::createDirectory)
            val input = root.resolve("input.png")
            Files.copy(
                Path.of(System.getProperty("pictsumu.test.root"), "appAndroid/src/androidTest/assets/input.png"),
                input
            )
            val prefs = AppPref(PrefStoreMock()).also { it.previewMaxPixels.set(1) }
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            testDesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(projectRoot, renderer, prefs)
                val existingOutput = ProjectTable.OutputSettings(nameTemplate = "keep", jpegQuality = 40)
                val before = ProjectTable(0, 1, 1, emptyList(), emptyList(), existingOutput)
                repository.save(before)
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            input.toString(),
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
                val archiveSettings = prefs.archiveSettings().copy(emptyRowHeight = 25)
                val zip = root.resolve("export.zip")
                Files.newOutputStream(zip).use { ArchiveIO.export(it, table, archiveSettings) }
                val extracted = root.resolve("extracted").also(Files::createDirectory)
                val manifest = ArchiveIO.extract(zip.toFile(), extracted.toFile())
                val result = repository.restoreArchive(extracted, manifest, before)
                result.output.nameTemplate shouldBe "keep"
                result.output.jpegQuality shouldBe 40
                result.cells.single().sourceSize shouldBe ProjectTable.SourceSize(2, 2)
                val image = Path.of(result.cells.single().imageFile)
                Files.exists(image) shouldBe true
                Files.exists(Path.of("$image.thum")) shouldBe true
                val thumbnail = org.jetbrains.skia.Image.makeFromEncoded(Files.readAllBytes(Path.of("$image.thum")))
                try { (thumbnail.width to thumbnail.height) shouldBe (1 to 1) } finally { thumbnail.close() }
                prefs.emptyRowHeight.value shouldBe 25L
                repository.load() shouldBe result
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "画像の再生成に失敗した場合は空表になり設定を保持する" {
        val root = Files.createTempDirectory("pictsumu-archive-failure-")
        try {
            val projectRoot = root.resolve("project").also(Files::createDirectory)
            val input = root.resolve("invalid.png").also { Files.writeString(it, "invalid") }
            val prefs = AppPref(PrefStoreMock()).also { it.language.set(AppLanguage.English) }
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            testDesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(projectRoot, renderer, prefs)
                val before = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            input.toString(),
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
                repository.save(before)
                val settings = prefs.archiveSettings().copy(emptyRowHeight = 25)
                val zip = root.resolve("bad.zip")
                Files.newOutputStream(zip).use { ArchiveIO.export(it, before, settings) }
                val extracted = root.resolve("extracted").also(Files::createDirectory)
                val manifest = ArchiveIO.extract(zip.toFile(), extracted.toFile())
                shouldThrowAny { repository.restoreArchive(extracted, manifest, before) }
                repository.load().cells.isEmpty() shouldBe true
                prefs.language.value shouldBe AppLanguage.English
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "設定の保存が失敗しても復元した表を空に戻す" {
        val root = Files.createTempDirectory("pictsumu-archive-settings-failure-")
        try {
            val projectRoot = root.resolve("project").also(Files::createDirectory)
            val input = root.resolve("input.png")
            Files.copy(
                Path.of(System.getProperty("pictsumu.test.root"), "appAndroid/src/androidTest/assets/input.png"),
                input
            )
            val backing = PrefStoreMock()
            val failing = object : PrefStore by backing {
                override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) {
                    throw IOException(
                        "injected settings failure"
                    )
                }
            }
            val prefs = AppPref(failing)
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            testDesktopRender(cli).use { renderer ->
                val repository = DesktopProjectRepository(projectRoot, renderer, prefs)
                val before = ProjectTable(0, 1, 1, emptyList(), emptyList())
                repository.save(before)
                val source = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            input.toString(),
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
                val zip = root.resolve("table.zip")
                Files.newOutputStream(zip).use { ArchiveIO.export(it, source, prefs.archiveSettings()) }
                val extracted = root.resolve("extracted").also(Files::createDirectory)
                val manifest = ArchiveIO.extract(zip.toFile(), extracted.toFile())
                shouldThrowAny { repository.restoreArchive(extracted, manifest, before) }
                repository.load().cells.isEmpty() shouldBe true
                Files.list(projectRoot.resolve("images")).use { it.count() } shouldBe 0L
            }
        } finally { root.toFile().deleteRecursively() }
    }
})
