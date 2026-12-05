@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppLanguage
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

/** 管理画像と JNI サムネイルを使ったアーカイブ復元。 */
internal class AndroidArchiveRestoreTest : FreeSpec({
    "表と設定を復元し出力設定を保持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val root = File(
            instrumentation.targetContext.cacheDir,
            "archive-test-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        try {
            val project = File(root, "project").apply { check(mkdir()) }
            val input = File(root, "input.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { source -> input.outputStream().use { source.copyTo(it) } }
            val prefs = AppPref(PrefStoreMock()).also { it.previewMaxPixels.set(1) }
            val repository = AndroidProjectRepository(project, prefs)
            val before = ProjectTable(
                0,
                1,
                1,
                emptyList(),
                emptyList(),
                ProjectTable.OutputSettings(nameTemplate = "keep", jpegQuality = 40)
            )
            AndroidProjectStore(File(project, "project.json")).save(before)
            val sourceTable = ProjectTable(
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
            val zip = File(root, "export.zip")
            zip.outputStream().use {
                ArchiveIO.export(
                    it,
                    sourceTable,
                    prefs.archiveSettings().copy(emptyRowHeight = 25)
                )
            }
            val extracted = File(root, "extracted").apply { check(mkdir()) }
            val manifest = ArchiveIO.extract(zip, extracted)
            val restored = repository.restoreArchive(extracted.toPath(), manifest, before)
            restored.output.nameTemplate shouldBe "keep"
            restored.output.jpegQuality shouldBe 40
            restored.cells.single().sourceSize shouldBe ProjectTable.SourceSize(2, 2)
            File(restored.cells.single().imageFile + ".thum").isFile shouldBe true
            val thumbnail = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(restored.cells.single().imageFile + ".thum", thumbnail)
            (thumbnail.outWidth to thumbnail.outHeight) shouldBe (1 to 1)
            prefs.emptyRowHeight.value shouldBe 25L
            repository.load() shouldBe restored
        } finally { root.deleteRecursively() }
    }
    "復元に失敗すると空表にして設定を保持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val root = File(
            instrumentation.targetContext.cacheDir,
            "archive-failure-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        try {
            val project = File(root, "project").apply { check(mkdir()) }
            val input = File(root, "invalid.png").apply { writeText("invalid") }
            val prefs = AppPref(PrefStoreMock()).also { it.language.set(AppLanguage.English) }
            val repository = AndroidProjectRepository(project, prefs)
            val before = ProjectTable(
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
            AndroidProjectStore(File(project, "project.json")).save(before)
            val zip = File(root, "invalid.zip")
            zip.outputStream().use { ArchiveIO.export(it, before, prefs.archiveSettings().copy(emptyRowHeight = 25)) }
            val extracted = File(root, "extracted").apply { check(mkdir()) }
            val manifest = ArchiveIO.extract(zip, extracted)
            shouldThrowAny { repository.restoreArchive(extracted.toPath(), manifest, before) }
            repository.load().cells.isEmpty() shouldBe true
            prefs.language.value shouldBe AppLanguage.English
        } finally { root.deleteRecursively() }
    }
})
