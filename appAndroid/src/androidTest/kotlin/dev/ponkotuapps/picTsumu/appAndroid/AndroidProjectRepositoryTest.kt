@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

internal class AndroidProjectRepositoryTest : FreeSpec({
    lateinit var directory: File
    beforeEach {
        directory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "repository-test-${System.nanoTime()}"
        )
        directory.mkdir() shouldBe true
    }
    afterEach { directory.deleteRecursively() shouldBe true }

    "サムネイルは固定256pxではなく現在のプレビュー画素数上限で生成する" {
        val bitmap = android.graphics.Bitmap.createBitmap(512, 256, android.graphics.Bitmap.Config.ARGB_8888)
        val png = java.io.ByteArrayOutputStream()
        try {
            check(
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png)
            )
        } finally { bitmap.recycle() }
        val preferences = AppPref(PrefStoreMock())
        val repository = AndroidProjectRepository(directory, preferences)
        fun dimensions(cell: ProjectTable.Cell): Pair<Int, Int> {
            val thumbnail = checkNotNull(loadAndroidThumbnail(cell.imageFile))
            return thumbnail.width to thumbnail.height
        }
        val first = repository.importAt(ByteArrayInputStream(png.toByteArray()), 1_000_000, 0, 0).cells.single()
        dimensions(first) shouldBe (512 to 256)
        preferences.previewMaxPixels.set(8192)
        val second = repository.importAt(ByteArrayInputStream(png.toByteArray()), 1_000_000, 1, 0).cells.last()
        dimensions(second) shouldBe (128 to 64)
        second.sourceSize shouldBe ProjectTable.SourceSize(512, 256)
        preferences.previewMaxPixels.set(16_777_216)
        for ((index, size) in listOf(8192 to 128, 128 to 8192).withIndex()) {
            val large = android.graphics.Bitmap.createBitmap(
                size.first,
                size.second,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val bytes = java.io.ByteArrayOutputStream()
            try {
                check(
                    large.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
                )
            } finally { large.recycle() }
            val cell = repository.importAt(
                ByteArrayInputStream(bytes.toByteArray()),
                1_000_000,
                index + 2,
                0
            ).cells.last()
            dimensions(cell) shouldBe (size.first / 2 to size.second / 2)
            cell.sourceSize shouldBe ProjectTable.SourceSize(size.first.toLong(), size.second.toLong())
        }
    }

    "画像ディレクトリがリンクの場合はリンク先を回収しない" {
        val external = File(directory, "external").apply { check(mkdir()) }
        val original = File(external, ".import-example.tmp").apply { writeText("keep") }
        val images = File(directory, "images")
        android.system.Os.symlink(external.absolutePath, images.absolutePath)
        try {
            val repository = AndroidProjectRepository(directory)
            repository.recoverInterruptedImports(null)
            original.readText() shouldBe "keep"
            repository.takeCleanupWarnings().single().first shouldBe images.path
        } finally {
            check(images.delete())
        }
    }

    "画像ディレクトリがリンクの場合は画像削除後もリンク先を保持する" {
        val external = File(directory, "external").apply { check(mkdir()) }
        val original = File(external, "image.png").apply { writeText("original") }
        val thumbnail = File(external, "image.png.thum").apply { writeText("thumbnail") }
        val images = File(directory, "images")
        android.system.Os.symlink(external.absolutePath, images.absolutePath)
        try {
            val source = File(images, "image.png")
            AndroidProjectStore(File(directory, "project.json")).save(
                ProjectTable(1, 1, 1, listOf(ProjectTable.Cell(0, 0, source.absolutePath)), emptyList()),
            )
            val repository = AndroidProjectRepository(directory)
            repository.removeAt(0, 0).cells shouldBe emptyList()
            original.readText() shouldBe "original"
            thumbnail.readText() shouldBe "thumbnail"
            repository.takeCleanupWarnings().single().first shouldBe images.path
        } finally {
            check(images.delete())
        }
    }

    "画像領域がない初回は正常で一覧取得できない場合は警告する" {
        val repository = AndroidProjectRepository(directory)
        repository.recoverInterruptedImports(null)
        repository.takeCleanupWarnings() shouldBe emptyList()
        val images = File(directory, "images")
        images.writeText("not a directory")
        repository.recoverInterruptedImports(null)
        val warning = repository.takeCleanupWarnings().single()
        warning.first shouldBe images.path
        warning.second shouldBe "Cannot list image directory"
        images.readText() shouldBe "not a directory"
    }

    "複数の作業領域を削除できない場合は各警告を保持する" {
        val work = listOf("save-101", "preview-202").map { name ->
            File(directory, name).apply {
                check(mkdir())
                File(this, "data").writeText("temporary")
            }
        }
        try {
            work.forEach { android.system.Os.chmod(it.absolutePath, 320) } // 0500
            val repository = AndroidProjectRepository(directory)
            repository.recoverInterruptedWork(directory)
            val warnings = repository.takeCleanupWarnings()
            warnings.map { it.first }.toSet() shouldBe work.map { it.path }.toSet()
            warnings.forEach { check(it.second.isNotBlank()) }
            repository.takeCleanupWarnings() shouldBe emptyList()
        } finally {
            work.forEach { android.system.Os.chmod(it.absolutePath, 448) } // 0700
        }
    }

    "コピー完了直後の中止は表と管理ファイルを変更しない" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        val control = AndroidImportControl()
        var copied = 0L
        shouldThrow<java.io.InterruptedIOException> {
            repository.importAt(
                ByteArrayInputStream(bytes),
                10000,
                0,
                0,
                control = control,
                onCopyFinished = {
                    copied = it
                    control.cancel()
                }
            )
        }
        copied shouldBe bytes.size.toLong()
        repository.load().cells shouldBe emptyList()
        File(directory, "images").listFiles()!!.size shouldBe 0
    }

    "列の追加と空列の削除を保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val inserted = repository.editGrid(GridEdit.INSERT_COLUMN, 1, initial)
        inserted.columns shouldBe 3
        inserted.cells.last().x shouldBe 2
        AndroidProjectRepository(directory).load() shouldBe inserted
        shouldThrow<IllegalStateException> { repository.editGrid(GridEdit.INSERT_COLUMN, 1, initial) }
        val restored = repository.editGrid(GridEdit.REMOVE_COLUMN, 1, inserted)
        restored.columns shouldBe 2
        restored.cells.last().x shouldBe 1
    }
    "既定値保存の中断後に表と設定を復旧する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val backing = PrefStoreMock()
        var fail = false
        val store = object : PrefStore by backing {
            override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) {
                if (fail) throw IOException("injected preference failure")
                backing.updateDurably(block)
            }
        }
        val pref = AppPref(store)
        val repository = AndroidProjectRepository(directory, pref)
        val initial = repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val old = pref.defaultImageSettings()
        val new = old.copy(padding = old.padding.copy(top = 9))
        fail = true
        shouldThrow<IOException> { repository.updateCellDefaults(new, old, true, initial) }
        pref.defaultImageSettings() shouldBe old
        shouldThrow<IllegalStateException> { AndroidProjectRepository(directory).load() }
        fail = false
        val restored = AndroidProjectRepository(directory, pref).load()
        restored.pendingCellDefaults shouldBe null
        restored.cells.single().settings.padding.top shouldBe 9L
        pref.defaultImageSettings() shouldBe new
        AndroidProjectRepository(directory, pref).load() shouldBe restored
    }
    "選択画像の指定項目だけを一括設定する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val points = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
        val updated = repository.patchCellSettings(points, ImageSettingsPatch(top = 12), initial)
        updated.cells.map { it.settings.padding.top } shouldBe listOf(12L, 12L)
        AndroidProjectRepository(directory).load() shouldBe updated
        shouldThrow<IllegalStateException> {
            repository.patchCellSettings(
                points,
                ImageSettingsPatch(left = 5),
                initial
            )
        }
    }
    "選択画像を一括除去して未参照のコピーを回収する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 2, 0)
        val files = initial.cells.map { File(it.imageFile) }
        val updated = repository.removeSelectedImages(
            setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 0)),
            initial
        )
        updated.cells.single().imageFile shouldBe files[1].absolutePath
        files[0].exists() shouldBe false
        files[1].exists() shouldBe true
        files[2].exists() shouldBe false
        AndroidProjectRepository(directory).load() shouldBe updated
        shouldThrow<IllegalStateException> { repository.removeSelectedImages(setOf(ProjectTable.Point(0, 0)), initial) }
    }
    "選択したセル設定を既定値に戻し古い確認を拒否する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val changed = repository.updateCellSettings(
            0,
            0,
            ProjectTable.ImageSettings(padding = ProjectTable.Padding(5, 5, 5, 5)),
            initial
        )
        val restored = repository.resetCellSettings(
            setOf(ProjectTable.Point(0, 0)),
            ProjectTable.ImageSettings(),
            changed
        )
        restored.cells.first().settings shouldBe ProjectTable.ImageSettings()
        restored.cells.last().settings shouldBe changed.cells.last().settings
        AndroidProjectRepository(directory).load() shouldBe restored
        shouldThrow<IllegalStateException> {
            repository.resetCellSettings(setOf(ProjectTable.Point(0, 0)), ProjectTable.ImageSettings(), changed)
        }
    }
    "セル設定を対象画像だけに保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val settings = ProjectTable.ImageSettings(
            padding = ProjectTable.Padding(1, 2, 3, 4),
            backgroundArgb = 0xff123456,
            sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 50)
        )
        val updated = repository.updateCellSettings(0, 0, settings, initial)
        updated.cells.first().settings shouldBe settings
        updated.cells.last().settings shouldBe ProjectTable.ImageSettings()
        AndroidProjectRepository(directory).load() shouldBe updated
        shouldThrow<IllegalStateException> { repository.updateCellSettings(1, 0, settings, initial) }
    }
    "初期化で保存設定を残し画像とサムネイルを回収する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.updateOutputName("kept")
        val image = File(initial.cells.single().imageFile)
        val thumbnail = File(image.path + ".thum")
        shouldThrow<IllegalStateException> { repository.resetTable(initial.copy(cells = emptyList())) }
        image.exists() shouldBe true
        val reset = repository.resetTable(initial)
        reset.cells shouldBe emptyList()
        reset.columns shouldBe 1
        reset.rows shouldBe 1
        reset.output.nameTemplate shouldBe "kept"
        AndroidProjectRepository(directory).load() shouldBe reset
        image.exists() shouldBe false
        thumbnail.exists() shouldBe false
    }
    "セル移動を保存し古い表からの操作を拒否する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val overwritten = File(initial.cells.last().imageFile)
        val thumbnail = File(overwritten.path + ".thum")
        val moved = repository.moveCells(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
        moved.cells.single().imageFile shouldBe initial.cells.first().imageFile
        File(initial.cells.first().imageFile).exists() shouldBe true
        overwritten.exists() shouldBe false
        thumbnail.exists() shouldBe false
        AndroidProjectRepository(directory).load() shouldBe moved
        shouldThrow<IllegalStateException> {
            repository.moveCells(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
        }
    }
    "画像交換はセル設定と管理ファイルを保持して保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val imported = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val initial = repository.updateCellSettings(
            0,
            0,
            ProjectTable.ImageSettings(backgroundArgb = 0xff123456),
            imported
        )
        val a = initial.cells.first()
        val b = initial.cells.last()
        val exchanged = repository.swapImages(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
        exchanged.cells shouldBe listOf(
            a.copy(imageFile = b.imageFile, sourceSize = b.sourceSize, warnings = b.warnings),
            b.copy(imageFile = a.imageFile, sourceSize = a.sourceSize, warnings = a.warnings)
        )
        AndroidProjectRepository(directory).load() shouldBe exchanged
        initial.references().all { File(it).exists() && File(it + ".thum").exists() } shouldBe true
        shouldThrow<IllegalStateException> {
            repository.swapImages(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
        }
    }
    "複数セル画像交換は参照と設定を維持して保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        var table = repository.importFirst(ByteArrayInputStream(bytes), 10000)
        for (i in 1..3) table = repository.importAt(ByteArrayInputStream(bytes), 10000, i, 0)
        val initial = repository.updateCellSettings(
            0,
            0,
            ProjectTable.ImageSettings(backgroundArgb = 0xff123456),
            table
        )
        val selected = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
        val saved = repository.swapImages(selected, ProjectTable.Point(2, 0), initial)
        saved.cells shouldBe initial.cells.mapIndexed { i, cell ->
            val other = initial.cells[i xor 2]
            cell.copy(imageFile = other.imageFile, sourceSize = other.sourceSize, warnings = other.warnings)
        }
        AndroidProjectRepository(directory).load() shouldBe saved
        initial.references().all { File(it).exists() && File(it + ".thum").exists() } shouldBe true
        shouldThrow<IllegalStateException> { repository.swapImages(selected, ProjectTable.Point(2, 0), initial) }
        val expanded = repository.swapImages(selected, ProjectTable.Point(3, 0), saved)
        expanded.columns shouldBe 5
        expanded.cells.associate { it.x to it.imageFile } shouldBe mapOf(
            0 to initial.cells[1].imageFile, 2 to initial.cells[0].imageFile, 3 to initial.cells[2].imageFile,
            4 to initial.cells[3].imageFile
        )
        AndroidProjectRepository(directory).load() shouldBe expanded
        initial.references().all { File(it).exists() && File(it + ".thum").exists() } shouldBe true
    }
    "セルの連結と解除を保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        repository.importFirst(ByteArrayInputStream(bytes), 10000)
        val initial = repository.importAt(ByteArrayInputStream(bytes), 10000, 1, 0)
        val first = File(initial.cells.first().imageFile)
        val removed = File(initial.cells.last().imageFile)
        val merged = repository.mergeCells(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), initial)
        merged.merges.size shouldBe 1
        first.exists() shouldBe true
        removed.exists() shouldBe false
        val restored = repository.unmergeCell(1, 0, merged)
        restored.merges shouldBe emptyList()
        AndroidProjectRepository(directory).load() shouldBe restored
    }

    "最初の画像をコピーし表を保存して再生成後も参照できる" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        val table = repository.importFirst(ByteArrayInputStream(bytes), 10000)
        table.revision shouldBe 1L
        table.columns shouldBe 1
        table.rows shouldBe 1
        table.cells.size shouldBe 1
        val reopened = AndroidProjectRepository(directory)
        reopened.load() shouldBe table
        val image = reopened.imageFile(table.cells.single().imageFile)
        image.isAbsolute shouldBe true
        image.name.matches(Regex("[0-9]{8}-[0-9]{6}-[0-9]+")) shouldBe true
        image.readBytes().toList() shouldBe bytes.toList()
        shouldThrow<IllegalStateException> { reopened.importFirst(ByteArrayInputStream(bytes), 10000) }
        reopened.load() shouldBe table
        File(directory, "images").listFiles()!!.size shouldBe 2
        reopened.removeAt(0, 0)
        image.exists() shouldBe false
        File(image.path + ".thum").exists() shouldBe false
    }
    "Exif 正立後の元寸法とサムネイルを保存する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "oriented.jpg"
        ).use { it.readBytes() }
        val table = AndroidProjectRepository(directory).importFirst(ByteArrayInputStream(bytes), 10000)
        val cell = table.cells.single()
        cell.sourceSize shouldBe dev.ponkotuapps.picTsumu.common.model.ProjectTable.SourceSize(2, 4)
        AndroidProjectRepository(directory).load().cells.single().sourceSize shouldBe cell.sourceSize
        val thumbnail = File(cell.imageFile + ".thum")
        val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeFile(thumbnail.absolutePath))
        try {
            bitmap.width shouldBe 2
            bitmap.height shouldBe 4
        } finally { bitmap.recycle() }
    }
    "サムネイルの色警告を画像セルに保存し復元する" {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "input-gamma.png"
        ).use { it.readBytes() }
        val repository = AndroidProjectRepository(directory)
        val table = repository.importFirst(ByteArrayInputStream(bytes), 10000)
        table.cells.single().warnings shouldBe listOf("PNG has an unsupported color profile; RGB values are unchanged")
        AndroidProjectRepository(directory).load().cells.single().warnings shouldBe table.cells.single().warnings
    }
    "不正画像は表を更新せず確定済みファイルを残さない" {
        val repository = AndroidProjectRepository(directory)
        val before = repository.load()
        shouldThrow<IOException> { repository.importFirst(ByteArrayInputStream("invalid".toByteArray()), 10000) }
        repository.load() shouldBe before
        File(directory, "images").listFiles()!!.size shouldBe 0
        File(directory, "project.json").exists() shouldBe false
    }
    "壊れた表を上書きせず取込みを拒否する" {
        val file = File(directory, "project.json")
        file.writeText("invalid")
        val repository = AndroidProjectRepository(directory)
        shouldThrow<IOException> { repository.importFirst(ByteArrayInputStream(byteArrayOf(1)), 100) }
        file.readText() shouldBe "invalid"
        File(directory, "images").exists() shouldBe false
    }
})
