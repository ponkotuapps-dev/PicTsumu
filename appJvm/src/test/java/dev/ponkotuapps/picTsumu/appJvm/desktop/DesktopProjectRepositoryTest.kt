@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopProjectRepository
import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.updateAxisSize
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO

internal class DesktopProjectRepositoryTest : FreeSpec({
    "cell settings are persisted only for the selected image" {
        val root = Files.createTempDirectory("pictsumu-cell-settings-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val image = root.resolve("image").toString()
                val initial =
                    ProjectTable(
                        0,
                        2,
                        1,
                        listOf(ProjectTable.Cell(0, 0, image), ProjectTable.Cell(1, 0, image)),
                        emptyList()
                    )
                repository.save(initial)
                val settings = ProjectTable.ImageSettings(
                    horizontalAlign = 1,
                    verticalAlign = 2,
                    scaleRatio = 3,
                    backgroundArgb = 0xff123456,
                    allowDownscale = false
                )
                val updated = repository.updateCellSettings(0, 0, settings, initial)
                updated.cells.first().settings shouldBe settings
                updated.cells.last().settings shouldBe ProjectTable.ImageSettings()
                repository.load() shouldBe updated
                shouldThrow<IllegalStateException> { repository.updateCellSettings(1, 0, settings, initial) }
                repository.load() shouldBe updated
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "grid edits persist and stale snapshots are rejected" {
        val root = Files.createTempDirectory("pictsumu-grid-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val initial =
                    ProjectTable(
                        0,
                        2,
                        1,
                        listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
                        emptyList()
                    )
                repository.save(initial)
                val inserted = repository.editGrid(GridEdit.INSERT_COLUMN, 1, initial)
                inserted.columns shouldBe 3
                inserted.cells.last().x shouldBe 2
                repository.load() shouldBe inserted
                shouldThrow<IllegalStateException> { repository.editGrid(GridEdit.INSERT_COLUMN, 1, initial) }
                val restored = repository.editGrid(GridEdit.REMOVE_COLUMN, 1, inserted)
                restored.columns shouldBe 2
                restored.cells.last().x shouldBe 1
                repository.load() shouldBe restored
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "axis dimensions and shared padding persist in the project document" {
        val root = Files.createTempDirectory("pictsumu-axis-settings-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val initial = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a")), emptyList())
                repository.save(initial)
                val fixed = ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 700)
                val updated = repository.editStoredTable(cleanup = false, saveUnchanged = false) {
                    updateAxisSize(row = true, index = 0, size = fixed)
                }
                val padding = ProjectTable.Padding(1, 2, 3, 4)
                repository.updateOutputSettings(updated.output.copy(imagePadding = padding))
                val reloaded = DesktopProjectRepository(root, renderer).load()
                reloaded.rowSizes shouldBe mapOf(0 to fixed)
                reloaded.output.imagePadding shouldBe padding
                reloaded.cells shouldBe initial.cells
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "interrupted defaults update recovers table and changed fields" {
        val root = Files.createTempDirectory("pictsumu-default-recovery-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val backing = PrefStoreMock()
                var fail = true
                val store = object : PrefStore by backing {
                    override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) {
                        if (fail) throw IOException("injected preference failure")
                        backing.updateDurably(block)
                    }
                }
                val pref = AppPref(store)
                val old = pref.defaultImageSettings()
                val new = old.copy(verticalAlign = 9)
                val repository = DesktopProjectRepository(root, renderer, pref)
                val cell = ProjectTable.Cell(
                    0,
                    0,
                    "/a",
                    ProjectTable.ImageSettings(
                        horizontalAlign = 3,
                        verticalAlign = 4,
                        scaleRatio = 5,
                        backgroundArgb = 7
                    )
                )
                val initial = ProjectTable(0, 1, 1, listOf(cell), emptyList())
                repository.save(initial)
                shouldThrow<IOException> { repository.updateCellDefaults(new, old, true, initial) }
                pref.defaultImageSettings() shouldBe old
                Files.readString(root.resolve("project.json")).contains("pendingCellDefaults\":{") shouldBe true
                shouldThrow<IllegalStateException> { DesktopProjectRepository(root, renderer).load() }
                fail = false
                val restored = DesktopProjectRepository(root, renderer, pref).load()
                restored.pendingCellDefaults shouldBe null
                restored.cells.single().settings shouldBe cell.settings.copy(verticalAlign = 9)
                restored.cells.single().settings.backgroundArgb shouldBe 7
                pref.defaultImageSettings() shouldBe new
                DesktopProjectRepository(root, renderer, pref).load() shouldBe restored
                val next = new.copy(horizontalAlign = 8)
                val noApply = repository.updateCellDefaults(next, new, false, restored)
                noApply.cells shouldBe restored.cells
                pref.defaultImageSettings() shouldBe next
                shouldThrow<IllegalStateException> { repository.updateCellDefaults(old, new, true, noApply) }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "bulk patch persists selected fields and rejects stale confirmation" {
        val root = Files.createTempDirectory("pictsumu-bulk-settings-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val initial =
                    ProjectTable(
                        0,
                        2,
                        1,
                        listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
                        emptyList()
                    )
                repository.save(initial)
                val points = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
                val updated = repository.patchCellSettings(points, ImageSettingsPatch(verticalAlign = 2), initial)
                updated.cells.map { it.settings.verticalAlign } shouldBe listOf(2, 2)
                repository.load() shouldBe updated
                shouldThrow<IllegalStateException> {
                    repository.patchCellSettings(
                        points,
                        ImageSettingsPatch(horizontalAlign = 3),
                        initial
                    )
                }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "bulk removal retains shared copies and rejects a stale snapshot" {
        val root = Files.createTempDirectory("pictsumu-remove-many-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val shared = Files.writeString(images.resolve("shared"), "shared")
                val removed = Files.writeString(images.resolve("removed"), "removed")
                val thumb = Files.writeString(images.resolve("removed.thum"), "thumbnail")
                val initial = ProjectTable(
                    0,
                    3,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, shared.toString()),
                        ProjectTable.Cell(1, 0, removed.toString()),
                        ProjectTable.Cell(2, 0, shared.toString())
                    ),
                    emptyList()
                )
                repository.save(initial)
                val updated = repository.removeSelectedImages(
                    setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                    initial
                )
                updated.cells.single().imageFile shouldBe shared.toString()
                Files.exists(shared) shouldBe true
                Files.exists(removed) shouldBe false
                Files.exists(thumb) shouldBe false
                repository.load() shouldBe updated
                shouldThrow<IllegalStateException> {
                    repository.removeSelectedImages(
                        setOf(ProjectTable.Point(0, 0)),
                        initial
                    )
                }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "reset selected cell settings persists and rejects stale confirmations" {
        val root = Files.createTempDirectory("pictsumu-reset-cell-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val old = ProjectTable.ImageSettings(scaleRatio = 5, allowDownscale = false)
                val initial =
                    ProjectTable(
                        0,
                        2,
                        1,
                        listOf(ProjectTable.Cell(0, 0, "/a", old), ProjectTable.Cell(1, 0, "/b", old)),
                        emptyList()
                    )
                repository.save(initial)
                val updated = repository.resetCellSettings(
                    setOf(ProjectTable.Point(0, 0)),
                    ProjectTable.ImageSettings(),
                    initial
                )
                updated.cells.first().settings shouldBe ProjectTable.ImageSettings()
                updated.cells.last().settings shouldBe old
                repository.load() shouldBe updated
                shouldThrow<IllegalStateException> {
                    repository.resetCellSettings(
                        setOf(ProjectTable.Point(1, 0)),
                        ProjectTable.ImageSettings(),
                        initial
                    )
                }
                repository.load() shouldBe updated
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "reset preserves output settings, rejects stale confirmation and removes managed images" {
        val root = Files.createTempDirectory("pictsumu-reset-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val image = Files.writeString(images.resolve("a"), "source")
                val thumbnail = Files.writeString(images.resolve("a.thum"), "thumbnail")
                val initial = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, image.toString())),
                    emptyList(),
                    ProjectTable.OutputSettings(nameTemplate = "kept")
                )
                repository.save(initial)
                shouldThrow<IllegalStateException> { repository.resetTable(initial.copy(cells = emptyList())) }
                Files.exists(image) shouldBe true
                val reset = repository.resetTable(initial)
                reset.cells shouldBe emptyList()
                reset.merges shouldBe emptyList()
                reset.columns shouldBe 1
                reset.rows shouldBe 1
                reset.output.nameTemplate shouldBe "kept"
                repository.load() shouldBe reset
                Files.exists(image) shouldBe false
                Files.exists(thumbnail) shouldBe false
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "image exchange persists only image references and keeps both files" {
        val root = Files.createTempDirectory("pictsumu-swap-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val first = Files.writeString(images.resolve("a"), "source")
                val second = Files.writeString(images.resolve("b"), "destination")
                val thumbnail = Files.writeString(images.resolve("b.thum"), "thumbnail")
                val a = ProjectTable.Cell(
                    0,
                    0,
                    first.toString(),
                    ProjectTable.ImageSettings(backgroundArgb = 0xff123456)
                )
                val b = ProjectTable.Cell(
                    1,
                    0,
                    second.toString(),
                    ProjectTable.ImageSettings(horizontalAlign = 1, verticalAlign = 2, scaleRatio = 3)
                )
                val initial = ProjectTable(0, 2, 1, listOf(a, b), emptyList())
                repository.save(initial)
                val swapped = repository.swapImages(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
                swapped.cells shouldBe listOf(b.copy(x = a.x, y = a.y), a.copy(x = b.x, y = b.y))
                repository.load() shouldBe swapped
                listOf(first, second, thumbnail).all(Files::exists) shouldBe true
                shouldThrow<IllegalStateException> {
                    repository.swapImages(
                        setOf(ProjectTable.Point(0, 0)),
                        ProjectTable.Point(1, 0),
                        initial
                    )
                }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "range image exchange persists atomically without removing managed files" {
        val root = Files.createTempDirectory("pictsumu-range-swap-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val files = List(4) { i -> Files.writeString(images.resolve("image-$i"), "image $i") }
                val thumbnails = files.map {
                    Files.writeString(
                        it.resolveSibling(it.fileName.toString() + ".thum"),
                        "thumbnail"
                    )
                }
                val cells = files.mapIndexed { i, file ->
                    ProjectTable.Cell(
                        i,
                        0,
                        file.toString(),
                        ProjectTable.ImageSettings(backgroundArgb = i.toLong())
                    )
                }
                val initial = ProjectTable(0, 4, 1, cells, emptyList())
                repository.save(initial)
                val selected = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
                val swapped = repository.swapImages(selected, ProjectTable.Point(2, 0), initial)
                swapped.cells shouldBe cells.mapIndexed { i, c -> cells[i xor 2].copy(x = c.x, y = c.y) }
                repository.load() shouldBe swapped
                (files + thumbnails).all(Files::exists) shouldBe true
                files.map(Files::readString) shouldBe List(4) { "image $it" }
                shouldThrow<IllegalStateException> {
                    repository.swapImages(
                        selected,
                        ProjectTable.Point(2, 0),
                        initial
                    )
                }
                val expanded = repository.swapImages(selected, ProjectTable.Point(3, 0), swapped)
                expanded.columns shouldBe 5
                expanded.cells.associate { it.x to it.imageFile } shouldBe mapOf(
                    0 to cells[1].imageFile, 2 to cells[0].imageFile, 3 to cells[2].imageFile, 4 to cells[3].imageFile
                )
                repository.load() shouldBe expanded
                (files + thumbnails).all(Files::exists) shouldBe true
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "confirmed cell move is persisted and a stale snapshot is rejected" {
        val root = Files.createTempDirectory("pictsumu-move-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val first = Files.writeString(images.resolve("a"), "source")
                val overwritten = Files.writeString(images.resolve("b"), "destination")
                val thumbnail = Files.writeString(images.resolve("b.thum"), "thumbnail")
                val initial = ProjectTable(
                    0,
                    2,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, first.toString()),
                        ProjectTable.Cell(1, 0, overwritten.toString()),
                    ),
                    emptyList()
                )
                repository.save(initial)
                val moved = repository.moveCells(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
                moved.cells.single().imageFile shouldBe initial.cells.first().imageFile
                Files.exists(first) shouldBe true
                Files.exists(overwritten) shouldBe false
                Files.exists(thumbnail) shouldBe false
                repository.load() shouldBe moved
                shouldThrow<IllegalStateException> {
                    repository.moveCells(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
                }
                repository.load() shouldBe moved
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "overwriting a shared image keeps its managed copy" {
        val root = Files.createTempDirectory("pictsumu-move-shared-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val first = Files.writeString(images.resolve("a"), "source")
                val shared = Files.writeString(images.resolve("b"), "shared")
                val initial = ProjectTable(
                    0,
                    3,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, first.toString()),
                        ProjectTable.Cell(1, 0, shared.toString()),
                        ProjectTable.Cell(2, 0, shared.toString()),
                    ),
                    emptyList()
                )
                repository.save(initial)
                val moved = repository.moveCells(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0), initial)
                moved.cells.map { it.imageFile }.toSet() shouldBe setOf(first.toString(), shared.toString())
                Files.readString(shared) shouldBe "shared"
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "merge and unmerge persist while removing only detached managed images" {
        val root = Files.createTempDirectory("pictsumu-merge-")
        try {
            testDesktopRender(root.resolve("unused-cli")).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val images = Files.createDirectory(root.resolve("images"))
                val first = Files.writeString(images.resolve("a"), "first")
                val removed = Files.writeString(images.resolve("b"), "second")
                val initial =
                    ProjectTable(
                        0,
                        2,
                        1,
                        listOf(ProjectTable.Cell(0, 0, first.toString()), ProjectTable.Cell(1, 0, removed.toString())),
                        emptyList()
                    )
                repository.save(initial)
                val merged = repository.mergeCells(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), initial)
                merged.merges.size shouldBe 1
                Files.exists(first) shouldBe true
                Files.exists(removed) shouldBe false
                repository.load() shouldBe merged
                val restored = repository.unmergeCell(1, 0, merged)
                restored.merges shouldBe emptyList()
                restored.cells.single().imageFile shouldBe first.toString()
                repository.load() shouldBe restored
            }
        } finally { root.toFile().deleteRecursively() }
    }
    fun image(): ByteArray {
        val bitmap = BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB)
        bitmap.setRGB(1, 1, 0xffff0000u.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(bitmap, "png", it) }.toByteArray()
    }
    fun cli() = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
        ?: Paths.get(System.getProperty("pictsumu.test.root")).resolve("renderer/target/debug/pictsumu-renderer-cli")

    "管理コピーとサムネイルを作り表を復元し削除する" {
        val root = Files.createTempDirectory("pictsumu-desktop-store-")
        try {
            val source = root.resolve("original.png")
            val bytes = image()
            Files.write(source, bytes)
            testDesktopRender(cli()).use { renderer ->
                val repository = DesktopProjectRepository(root.resolve("project"), renderer)
                val events = mutableListOf<String>()
                val first = Files.newInputStream(source).use {
                    repository.importAt(
                        it,
                        0,
                        0,
                        onThumbnailProgress = { progress -> events.add("${progress.row}/${progress.total}") },
                        onCopyFinished = { count -> events.add("copied $count") }
                    )
                }
                events.first() shouldBe "copied ${bytes.size}"
                events.last() shouldBe "2/2"
                val firstCell = first.cells.single()
                firstCell.sourceSize shouldBe dev.ponkotuapps.picTsumu.common.model.ProjectTable.SourceSize(4, 2)
                val managed = Paths.get(firstCell.imageFile)
                (managed != source) shouldBe true
                Files.readAllBytes(managed).toList() shouldBe bytes.toList()
                val thumbnail = managed.resolveSibling(managed.fileName.toString() + ".thum")
                Files.exists(thumbnail) shouldBe true
                repository.load() shouldBe first
                val second = Files.newInputStream(source).use { repository.importAt(it, 1, 0) }
                second.cells.map { it.imageFile }.distinct().size shouldBe 2
                val remaining = repository.removeAt(0, 0)
                remaining.cells.size shouldBe 1
                Files.exists(managed) shouldBe false
                Files.exists(thumbnail) shouldBe false
                Files.readAllBytes(source).toList() shouldBe bytes.toList()
                repository.load() shouldBe remaining
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "CLI の色警告を画像セルへ保存し復元する" {
        val root = Files.createTempDirectory("pictsumu-desktop-warning-")
        try {
            val source = Paths.get(System.getProperty("pictsumu.test.root"))
                .resolve("appAndroid/src/androidTest/assets/input-gamma.png")
            testDesktopRender(cli()).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val table = Files.newInputStream(source).use { repository.importAt(it, 0, 0) }
                table.cells.single().warnings shouldBe
                    listOf("PNG has an unsupported color profile; RGB values are unchanged")
                DesktopProjectRepository(root, renderer).load().cells.single().warnings shouldBe table.cells.single()
                    .warnings
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "無効画像や容量超過では表を変更せずコピーを回収する" {
        val root = Files.createTempDirectory("pictsumu-desktop-import-error-")
        try {
            testDesktopRender(cli()).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                shouldThrow<IOException> {
                    ByteArrayInputStream(
                        "bad".toByteArray()
                    ).use { repository.importAt(it, 0, 0) }
                }
                shouldThrow<IOException> { ByteArrayInputStream(image()).use { repository.importAt(it, 0, 0, 1) } }
                repository.load().cells shouldBe emptyList()
                Files.list(root.resolve("images")).use { it.count() shouldBe 0 }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "コピー中の中止は進捗を通知し表と管理ファイルを変更しない" {
        val root = Files.createTempDirectory("pictsumu-desktop-import-cancel-")
        try {
            testDesktopRender(cli()).use { renderer ->
                val repository = DesktopProjectRepository(root, renderer)
                val progress = mutableListOf<Long>()
                var cancelled = false
                shouldThrow<java.io.InterruptedIOException> {
                    repository.importAt(
                        ByteArrayInputStream(ByteArray(128 * 1024)),
                        0,
                        0,
                        onBytesCopied = {
                            progress.add(it)
                            cancelled = true
                        },
                        isCancelled = { cancelled }
                    )
                }
                progress shouldBe listOf(65536L)
                repository.load().cells shouldBe emptyList()
                Files.list(root.resolve("images")).use { it.count() shouldBe 0 }
            }
        } finally { root.toFile().deleteRecursively() }
    }
    "管理コピーの後片付け失敗でも保存済みの表を返す" {
        val root = Files.createTempDirectory("pictsumu-desktop-cleanup-error-")
        try {
            testDesktopRender(cli()).use { renderer ->
                val recorded = mutableListOf<Throwable>()
                val repository = DesktopProjectRepository(root, renderer, reportCleanupFailure = {
                    recorded.add(it)
                    error("telemetry failure")
                })
                val table = ByteArrayInputStream(image()).use { repository.importAt(it, 0, 0) }
                val path = Paths.get(table.cells.single().imageFile)
                val thumbnail = path.resolveSibling(path.fileName.toString() + ".thum")
                Files.delete(thumbnail)
                Files.createDirectory(thumbnail)
                Files.writeString(thumbnail.resolve("held"), "x")
                Files.delete(path)
                Files.createDirectory(path)
                Files.writeString(path.resolve("held"), "x")
                val updated = repository.removeAt(0, 0)
                updated.cells shouldBe emptyList()
                repository.load() shouldBe updated
                val warnings = repository.takeCleanupWarning()!!
                warnings.contains(thumbnail.toString()) shouldBe true
                warnings.lines().any { it.contains(path.toString()) && !it.contains(thumbnail.toString()) } shouldBe
                    true
                recorded.size shouldBe 2
                recorded.all { it is IOException } shouldBe true
                repository.takeCleanupWarning() shouldBe null
            }
        } finally { root.toFile().deleteRecursively() }
    }

    "破損した表は空の表として読み込まず元ファイルを保持する" {
        val root = Files.createTempDirectory("pictsumu-desktop-invalid-project-")
        try {
            val project = root.resolve("project.json")
            Files.writeString(project, "broken")
            testDesktopRender(cli()).use { renderer ->
                shouldThrow<IOException> { DesktopProjectRepository(root, renderer).load() }
                Files.readString(project) shouldBe "broken"
            }
        } finally { root.toFile().deleteRecursively() }
    }
})
