package dev.ponkotuapps.picTsumu.common.repository

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.editGrid
import dev.ponkotuapps.picTsumu.common.model.insertImage
import dev.ponkotuapps.picTsumu.common.model.patchImageSettings
import dev.ponkotuapps.picTsumu.common.model.prepareCellDefaults
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwap
import dev.ponkotuapps.picTsumu.common.model.removeImage
import dev.ponkotuapps.picTsumu.common.model.removeImages
import dev.ponkotuapps.picTsumu.common.model.requireSameCellContent
import dev.ponkotuapps.picTsumu.common.model.resetAllCells
import dev.ponkotuapps.picTsumu.common.model.resetImageSettings
import dev.ponkotuapps.picTsumu.common.model.unmergeAt
import dev.ponkotuapps.picTsumu.common.model.updateImageSettings
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import java.nio.file.Path
import java.nio.file.Paths

/** 同じロック内で永続化・参照の回収・復旧を行う JVM 共通の表リポジトリ。 */
abstract class JvmProjectRepository(
    protected val preferences: AppPref?,
) {
    /** OS 固有のアトミックストア。未保存なら null、破損時は例外。 */
    protected abstract fun loadCommitted(): ProjectTable?

    protected abstract fun saveCommitted(table: ProjectTable)

    protected abstract fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable)

    /** 管理コピーの予約を通知し、サムネイルと画像メタデータを生成する。 */
    protected abstract fun stageArchiveImage(
        source: Path,
        excludedNames: Set<String>,
        onReserved: (String) -> Unit,
    ): ProjectTable.Cell

    /** 保存済みの参照に存在しないアーカイブ取込みファイルを回収する。 */
    protected abstract fun discardArchiveImage(path: String, failure: Throwable)

    @Synchronized
    fun load(): ProjectTable = recoverPendingDefaults(
        loadCommitted() ?: ProjectTable(
            0,
            1,
            1,
            emptyList(),
            emptyList(),
            preferences?.defaultOutputSettings() ?: ProjectTable.OutputSettings(),
        ),
    )

    @Synchronized
    fun save(table: ProjectTable) = saveCommitted(table)

    private fun recoverPendingDefaults(table: ProjectTable): ProjectTable {
        val pending = table.pendingCellDefaults ?: return table
        val pref = checkNotNull(preferences) { "Cannot recover cell defaults without preferences" }
        pref.writeDefaultImageSettingsDurably(pending)
        return table.copy(pendingCellDefaults = null).also { save(it) }
    }

    /** Commit the table and recovery record first; replay preferences on the next load if interrupted. */
    @Synchronized
    fun updateCellDefaults(
        newDefaults: ProjectTable.ImageSettings,
        expectedDefaults: ProjectTable.ImageSettings,
        applyToCells: Boolean,
        expected: ProjectTable,
    ): ProjectTable {
        newDefaults.validate()
        return editStoredTable(cleanup = false, saveUnchanged = false) {
            requireSameCellContent(expected)
            prepareCellDefaults(
                checkNotNull(preferences) { "Preferences are unavailable" },
                newDefaults,
                expectedDefaults,
                applyToCells,
            )
        }
    }

    /** Update only the name, preserving the latest committed cells and other settings. */
    @Synchronized
    fun updateOutputName(name: String): ProjectTable {
        val before = load()
        if (before.output.nameTemplate == name) return before
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, output = before.output.copy(nameTemplate = name))
        updated.validate()
        save(updated)
        return updated.detached()
    }

    @Synchronized
    fun updateOutputSettings(output: ProjectTable.OutputSettings): ProjectTable {
        val before = load()
        if (before.output == output) return before
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, output = output)
        updated.validate()
        save(updated)
        return updated.detached()
    }

    @Synchronized
    fun editGrid(operation: GridEdit, index: Int, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = true) {
            requireSameCellContent(expected)
            editGrid(operation, index)
        }
    }

    @Synchronized
    fun updateCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = false) {
            requireSameCellContent(expected)
            updateImageSettings(x, y, settings)
        }
    }

    @Synchronized
    fun patchCellSettings(
        points: Set<ProjectTable.Point>,
        patch: ImageSettingsPatch,
        expected: ProjectTable,
    ): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = false) {
            requireSameCellContent(expected)
            patchImageSettings(points, patch)
        }
    }

    @Synchronized
    fun resetCellSettings(
        points: Set<ProjectTable.Point>,
        defaults: ProjectTable.ImageSettings,
        expected: ProjectTable,
    ): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = false) {
            requireSameCellContent(expected)
            resetImageSettings(points, defaults)
        }
    }

    /** Reset only the confirmed table, preserving its output settings. */
    @Synchronized
    fun resetTable(expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = true, saveUnchanged = true) {
            requireSameCellContent(expected)
            resetAllCells()
        }
    }

    @Synchronized
    fun removeSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = true, saveUnchanged = true) {
            requireSameCellContent(expected)
            removeImages(points)
        }
    }

    @Synchronized
    fun removeAt(x: Int, y: Int): ProjectTable {
        return editStoredTable(cleanup = true, saveUnchanged = true) {
            removeImage(x, y)
        }
    }

    /** 同じロック内で最新表の読込み、変更、保存、参照回収を行う。 */
    @Synchronized
    fun editStoredTable(
        cleanup: Boolean,
        saveUnchanged: Boolean,
        transform: ProjectTable.() -> ProjectTable,
    ): ProjectTable {
        val before = load()
        val updated = before.transform()
        if (saveUnchanged || updated != before) save(updated)
        if (cleanup) cleanupUnreferenced(before, updated)
        return recoverPendingDefaults(updated).detached()
    }

    /** Recheck the confirmed image layout against the committed table before replacing it. */
    @Synchronized
    fun moveCells(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = true, saveUnchanged = true) {
            requireSameCellContent(expected)
            prepareMove(selected, target).apply()
        }
    }

    /** 画像だけを交換し、参照集合と描画設定を維持する。 */
    @Synchronized
    fun swapImages(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable
    ): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = true) {
            requireSameCellContent(expected)
            prepareSwap(selected, target).apply()
        }
    }

    @Synchronized
    fun mergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = true, saveUnchanged = true) {
            requireSameCellContent(expected)
            prepareMerge(selected).apply()
        }
    }

    @Synchronized
    fun unmergeCell(x: Int, y: Int, expected: ProjectTable): ProjectTable {
        return editStoredTable(cleanup = false, saveUnchanged = true) {
            requireSameCellContent(expected)
            unmergeAt(x, y)
        }
    }

    /** 検証・管理コピーのステージング・確定を同じロックで行う。 */
    @Synchronized
    protected fun importSingleImage(
        x: Int,
        y: Int,
        validationPath: String,
        stage: (ProjectTable.ImageSettings) -> ProjectTable.Cell,
        beginCommit: () -> Unit,
        discard: (ProjectTable.Cell) -> Unit,
    ): ProjectTable {
        val before = load()
        before.insertImage(x, y, validationPath)
        val settings = preferences?.defaultImageSettings() ?: ProjectTable.ImageSettings()
        val image = stage(settings)
        var committing = false
        try {
            val updated = before.insertImage(x, y, image.imageFile, settings).let { table ->
                table.copy(
                    cells = table.cells.map { cell ->
                        if (cell.imageFile == image.imageFile) image.copy(x = cell.x, y = cell.y) else cell
                    },
                )
            }
            updated.validate()
            beginCommit()
            committing = true
            save(updated)
            return updated.detached()
        } finally {
            // Never delete a possibly committed copy after an ambiguous storage error.
            if (!committing) discard(image)
        }
    }

    /** 順次ステージし、失敗時は原状維持、中止時は完成済みの先頭部分だけを確定する。 */
    @Synchronized
    protected fun importImageBatch(
        plan: TableDropPlacement,
        stage: (Int, ProjectTable.ImageSettings) -> ProjectTable.Cell,
        onImagePrepared: () -> Unit,
        beginCommit: () -> Unit,
        isCancellation: (Exception) -> Boolean,
        discard: (ProjectTable.Cell) -> Unit,
    ): ProjectTable {
        val before = load()
        before.requireSameCellContent(plan.source)
        require(before.revision < Long.MAX_VALUE)
        val settings = preferences?.defaultImageSettings() ?: ProjectTable.ImageSettings()
        val staged = mutableListOf<ProjectTable.Cell>()
        var committing = false
        try {
            try {
                for (index in plan.targets.indices) {
                    staged += stage(index, settings)
                    onImagePrepared()
                }
                beginCommit()
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                if (!isCancellation(failure) || staged.isEmpty()) throw failure
            }
            val updated = plan.apply(staged).copy(
                output = before.output,
                pendingCellDefaults = before.pendingCellDefaults,
                revision = before.revision + 1,
            )
            updated.validate()
            committing = true
            save(updated)
            cleanupUnreferenced(before, updated)
            return updated.detached()
        } finally {
            if (!committing) staged.forEach(discard)
        }
    }

    /** Confirmed replacement, staged input copies, atomic commit and preference replay. */
    @Synchronized
    fun restoreArchive(
        directory: Path,
        manifest: ArchiveManifest,
        expected: ProjectTable,
        onCleared: (ProjectTable) -> Unit = {},
    ): ProjectTable {
        manifest.validate()
        val pref = checkNotNull(preferences) { "Preferences are unavailable" }
        val previousNames = expected.references().map { Paths.get(it).fileName.toString() }.toSet()
        val empty = resetTable(expected)
        onCleared(empty)
        val imported = mutableListOf<String>()
        var committed: ProjectTable? = null
        try {
            val copies = manifest.cells.map { it.image }.distinct().associateWith { name ->
                stageArchiveImage(directory.resolve("images").resolve(name), previousNames) { imported.add(it) }
            }
            check(empty.revision < Long.MAX_VALUE) { "project revision exhausted" }
            val restored = manifest.toTable(empty.output) { copies.getValue(it).imageFile }.let { table ->
                table.copy(
                    revision = empty.revision + 1,
                    cells = table.cells.zip(manifest.cells).map { (cell, source) ->
                        val importedCell = copies.getValue(source.image)
                        cell.copy(sourceSize = importedCell.sourceSize, warnings = importedCell.warnings)
                    },
                )
            }
            restored.validate()
            save(restored)
            committed = restored
            pref.restoreArchiveSettingsDurably(manifest.settings)
            return restored.detached()
        } catch (failure: Throwable) {
            if (committed != null) failure.addCleanupFailure { resetTable(committed) }
            // A failed atomic save can be ambiguous; preserve files if committed references cannot be read.
            val retained = try {
                load().references().toSet()
            } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
                imported.toSet()
            }
            for (path in imported.filter { it !in retained }) discardArchiveImage(path, failure)
            throw failure
        }
    }
}
