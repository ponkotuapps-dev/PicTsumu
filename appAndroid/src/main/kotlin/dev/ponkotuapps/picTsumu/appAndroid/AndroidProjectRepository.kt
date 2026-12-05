package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.appAndroid.engine.AndroidThumbnail
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.changedImageDefaults
import dev.ponkotuapps.picTsumu.common.model.editGrid
import dev.ponkotuapps.picTsumu.common.model.insertImage
import dev.ponkotuapps.picTsumu.common.model.patchImageSettings
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwap
import dev.ponkotuapps.picTsumu.common.model.removeImage
import dev.ponkotuapps.picTsumu.common.model.removeImages
import dev.ponkotuapps.picTsumu.common.model.resetImageSettings
import dev.ponkotuapps.picTsumu.common.model.unmergeAt
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

private const val MAX_IMPORT_BYTES = 2L * 1024 * 1024 * 1024

/** Single-owner coordinator. Call blocking operations off the main thread. */
internal class AndroidProjectRepository(
    private val filesDir: File,
    private val preferences: AppPref? = null,
) {
    private val store = AndroidProjectStore(File(filesDir, "project.json"))
    private val images = File(filesDir, "images")
    private val work = File(filesDir, "thumbnail-work")
    private val cleanupWarnings = mutableListOf<Pair<String, String>>()

    /** 未通知の回収警告をすべて取り出す。 */
    @Synchronized
    fun takeCleanupWarnings(): List<Pair<String, String>> = cleanupWarnings.toList().also { cleanupWarnings.clear() }

    /** Report recovery failures without preventing the project from opening. */
    @Synchronized
    fun recoverThumbnailWork() {
        try {
            runAndroidCleanupActions(
                listOf(
                    { recoverAndroidThumbnailWork(filesDir) },
                    { clearAndroidThumbnailRequests(filesDir) },
                ),
            )
        } catch (failure: IOException) {
            cleanupWarnings.add(recoveryWarning(filesDir, failure))
        }
    }

    @Synchronized
    fun load(): ProjectTable = recoverPendingDefaults(
        store.load() ?: ProjectTable(
            0,
            1,
            1,
            emptyList(),
            emptyList(),
            preferences?.defaultOutputSettings() ?: ProjectTable.OutputSettings(),
        ),
    )

    /** Without committed project metadata, remove only unfinished copy files. */
    @Synchronized
    fun recoverInterruptedImports(table: ProjectTable?) {
        val retained = table?.references().orEmpty()
            .flatMap { listOf(File(it).absoluteFile.normalize(), File("$it.thum").absoluteFile.normalize()) }.toSet()
        val managedName = Regex("[0-9]{8}-[0-9]{6}-[1-9][0-9]{0,5}(\\.thum)?")
        val temporaryName = Regex("\\.import-.+\\.tmp")
        val inspected = inspectImageDirectory<Pair<File, Array<File>>> {
            if (imageRecoveryDirectoryExists(images)) {
                images.canonicalFile to checkIoNotNull(images.listFiles()) { "Cannot list image directory" }
            } else {
                null
            }
        } ?: return
        val (directory, files) = inspected
        for (file in files) {
            if (file.absoluteFile.normalize() in retained ||
                (!temporaryName.matches(file.name) && (table == null || !managedName.matches(file.name)))
            ) {
                continue
            }
            try {
                // Never follow an unexpected link out of the private image directory.
                if (file.canonicalFile.parentFile == directory && file.isFile && !file.delete()) {
                    throw IOException("Cannot remove ${file.name}")
                }
            } catch (failure: IOException) {
                cleanupWarnings.add(recoveryWarning(file, failure))
            } catch (failure: SecurityException) {
                cleanupWarnings.add(recoveryWarning(file, failure))
            }
        }
    }

    /** Report I/O or permission failures while inspecting the private image directory. */
    private fun <T> inspectImageDirectory(action: () -> T?): T? = try {
        action()
    } catch (failure: IOException) {
        cleanupWarnings.add(recoveryWarning(images, failure))
        null
    } catch (failure: SecurityException) {
        cleanupWarnings.add(recoveryWarning(images, failure))
        null
    }

    /** Reclaim only app-created save/preview directories, without following links. */
    @Synchronized
    fun recoverInterruptedWork(cacheDir: File) {
        cleanupWarnings.addAll(recoverInterruptedWorkDirectories(cacheDir))
    }

    private fun recoverPendingDefaults(table: ProjectTable): ProjectTable {
        val pending = table.pendingCellDefaults ?: return table
        val pref = checkNotNull(preferences) { "Cannot recover cell defaults without preferences" }
        pref.writeDefaultImageSettingsDurably(pending)
        return table.copy(pendingCellDefaults = null).also { store.save(it) }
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
        val before = load()
        ensureSameContent(before, expected)
        val pref = checkNotNull(preferences) { "Preferences are unavailable" }
        check(pref.defaultImageSettings() == expectedDefaults) { "Cell defaults changed while editing" }
        val patch = changedImageDefaults(expectedDefaults, newDefaults)
        if (patch == ImageSettingsPatch()) return before.detached()
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = if (applyToCells && before.cells.isNotEmpty()) {
            before.patchImageSettings(before.cells.map { ProjectTable.Point(it.x, it.y) }.toSet(), patch)
        } else {
            before
        }
        val prepared = updated.copy(revision = before.revision + 1, pendingCellDefaults = newDefaults)
        store.save(prepared)
        return recoverPendingDefaults(prepared).detached()
    }

    /** Update only the name, preserving the latest committed cells and other settings. */
    @Synchronized
    fun updateOutputName(name: String): ProjectTable {
        val before = load()
        if (before.output.nameTemplate == name) return before
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, output = before.output.copy(nameTemplate = name))
        updated.validate()
        store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun updateOutputFolder(folder: String): ProjectTable {
        val before = load()
        if (before.output.androidRelativeFolder == folder) return before
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated =
            before.copy(revision = before.revision + 1, output = before.output.copy(androidRelativeFolder = folder))
        updated.validate()
        store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun updateOutputSettings(output: ProjectTable.OutputSettings): ProjectTable {
        val before = load()
        if (before.output == output) return before
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, output = output)
        updated.validate()
        store.save(updated)
        return updated.detached()
    }

    /** Supports the first image in an empty table. The caller owns the input stream. */
    @Synchronized
    fun importFirst(input: InputStream, maxBytes: Long): ProjectTable {
        val before = load()
        check(before.cells.isEmpty()) { "the table is not empty" }
        return importAt(input, maxBytes, 0, 0)
    }

    /** Validate placement before copying; the caller owns the input stream. */
    @Synchronized
    fun importAt(
        input: InputStream,
        maxBytes: Long,
        x: Int,
        y: Int,
        onBytesCopied: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        control: AndroidImportControl? = null,
        onCopyFinished: (Long) -> Unit = {},
        onThumbnailProgress: (Long, Long) -> Unit = { _, _ -> },
    ): ProjectTable {
        val before = load()
        val imageSettings = preferences?.defaultImageSettings() ?: ProjectTable.ImageSettings()
        before.insertImage(x, y, File(images, "placement-validation").absolutePath)
        val reportCleanup: (File, Throwable) -> Unit = { file, failure ->
            cleanupWarnings.add(recoveryWarning(file, failure))
        }
        val imported = ManagedImageImport.copy(input, images, maxBytes, onBytesCopied, reportCleanup) {
            isCancelled() || control?.isCancelled() == true
        }
        var committing = false
        try {
            control?.checkCancelled()
            onCopyFinished(imported.bytes)
            val warnings = mutableListOf<String>()
            val result = run {
                if (!work.isDirectory && !work.mkdirs()) {
                    throw IOException("Cannot create thumbnail directories")
                }
                val output = File(imported.file.absolutePath + ".thum")
                val request = File.createTempFile("thumbnail-request-", ".json", work)
                try {
                    request.writeText(
                        JSONObject().put("inFile", imported.file.absolutePath).put("outFile", output.absolutePath)
                            .put(
                                "maxPixels",
                                preferences?.previewMaxPixels?.value?.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
                            ).toString(),
                    )
                    val handle = NativeBridge.createCancelHandle()
                    checkIo(handle != 0L) { "Cannot create cancellation handle" }
                    try {
                        control?.attachThumbnail { NativeBridge.cancelHandle(handle) }
                        control?.checkCancelled()
                        AndroidThumbnail.generate(
                            request.absolutePath,
                            handle,
                            object : NativeBridge.Events {
                                override fun onProgress(row: Long, total: Long) = onThumbnailProgress(row, total)
                                override fun onWarning(message: String) {
                                    require(
                                        warnings.size < ProjectTable.MAX_WARNINGS_PER_IMAGE && message.isNotEmpty() &&
                                            message.length <= ProjectTable.MAX_WARNING_LENGTH
                                    ) { "too many or oversized image warnings" }
                                    warnings.add(message)
                                }

                                override fun onLog(message: String) = Unit
                                override fun onError(message: String) = Unit
                            },
                        )
                    } finally {
                        control?.detachThumbnail()
                        NativeBridge.releaseCancelHandle(handle)
                    }
                } finally {
                    cleanupImportFile(request, reportCleanup)
                }
            }
            control?.checkCancelled()
            val updated = before.insertImage(x, y, imported.file.absolutePath, imageSettings).let { table ->
                table.copy(
                    cells = table.cells.map { cell ->
                        if (cell.imageFile == imported.file.absolutePath) {
                            cell.copy(
                                sourceSize = ProjectTable.SourceSize(
                                    result.sourceWidth,
                                    result.sourceHeight,
                                ),
                                warnings = warnings.toList(),
                            )
                        } else {
                            cell
                        }
                    },
                )
            }
            // Keep the copy if persistence fails: an ambiguous commit must not delete referenced data.
            control?.beginCommit()
            committing = true
            store.save(updated)
            return updated.detached()
        } finally {
            if (!committing) {
                cleanupImportFile(imported.file, reportCleanup)
                cleanupImportFile(File(imported.file.absolutePath + ".thum"), reportCleanup)
            }
        }
    }

    @Synchronized
    fun editGrid(operation: GridEdit, index: Int, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.editGrid(operation, index)
        store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun updateCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        settings.validate()
        val cell = requireNotNull(before.cells.firstOrNull { it.x == x && it.y == y }) { "image cell is missing" }
        if (cell.settings == settings) return before.detached()
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(
            revision = before.revision + 1,
            cells = before.cells.map { if (it.x == x && it.y == y) it.copy(settings = settings) else it },
        )
        updated.validate()
        store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun patchCellSettings(
        points: Set<ProjectTable.Point>,
        patch: ImageSettingsPatch,
        expected: ProjectTable,
    ): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.patchImageSettings(points, patch)
        if (updated != before) store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun resetCellSettings(
        points: Set<ProjectTable.Point>,
        defaults: ProjectTable.ImageSettings,
        expected: ProjectTable,
    ): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.resetImageSettings(points, defaults)
        if (updated != before) store.save(updated)
        return updated.detached()
    }

    /** Reset only the confirmed table, preserving its output settings. */
    @Synchronized
    fun resetTable(expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(
            revision = before.revision + 1,
            columns = 1,
            rows = 1,
            cells = emptyList(),
            merges = emptyList(),
        )
        store.save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    /** 確認後に表を空にし、画像とサムネイルを再生成して復元する。 */
    @Synchronized
    fun restoreArchive(
        directory: File,
        manifest: ArchiveManifest,
        expected: ProjectTable,
        onCleared: (ProjectTable) -> Unit = {}
    ): ProjectTable {
        manifest.validate()
        val pref = checkNotNull(preferences) { "Preferences are unavailable" }
        val previousNames = expected.references().map { File(it).name }.toSet()
        val empty = resetTable(expected)
        onCleared(empty)
        val imported = mutableListOf<File>()
        var committed: ProjectTable? = null
        try {
            val copies =
                mutableMapOf<
                    String,
                    Triple<
                        File,
                        dev.ponkotuapps.picTsumu.common.model.ThumbnailResult,
                        List<String>
                        >
                    >()
            for (name in manifest.cells.map { it.image }.distinct()) {
                val source = File(directory, "images/$name")
                val image = source.inputStream().use {
                    ManagedImageImport.copy(
                        it,
                        images,
                        MAX_IMPORT_BYTES,
                        excludedNames = previousNames
                    )
                }
                imported.add(image.file)
                val warnings = mutableListOf<String>()
                checkIo(work.isDirectory || work.mkdirs()) { "Cannot create thumbnail work directory" }
                val request = File.createTempFile("thumbnail-request-", ".json", work)
                val thumbnail = try {
                    request.writeText(
                        JSONObject().put("inFile", image.file.absolutePath)
                            .put("outFile", image.file.absolutePath + ".thum")
                            .put(
                                "maxPixels",
                                pref.previewMaxPixels.value.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
                            ).toString()
                    )
                    val handle = NativeBridge.createCancelHandle()
                    checkIo(handle != 0L) { "Cannot create cancellation handle" }
                    try {
                        AndroidThumbnail.generate(
                            request.absolutePath,
                            handle,
                            object : NativeBridge.Events {
                                override fun onProgress(row: Long, total: Long) = Unit
                                override fun onWarning(message: String) { warnings.add(message) }
                                override fun onLog(message: String) = Unit
                                override fun onError(message: String) = Unit
                            }
                        )
                    } finally { NativeBridge.releaseCancelHandle(handle) }
                } finally {
                    cleanupImportFile(
                        request
                    ) { file, failure -> cleanupWarnings.add(recoveryWarning(file, failure)) }
                }
                copies[name] = Triple(image.file, thumbnail, warnings)
            }
            check(empty.revision < Long.MAX_VALUE) { "project revision exhausted" }
            val restored = manifest.toTable(empty.output) { copies.getValue(it).first.absolutePath }.let { table ->
                table.copy(
                    revision = empty.revision + 1,
                    cells = table.cells.zip(
                        manifest.cells
                    ).map { (cell, source) ->
                        val (_, result, warnings) = copies.getValue(source.image)
                        cell.copy(
                            sourceSize = ProjectTable.SourceSize(result.sourceWidth, result.sourceHeight),
                            warnings = warnings
                        )
                    }
                )
            }
            restored.validate()
            store.save(restored)
            committed = restored
            pref.restoreArchiveSettingsDurably(manifest.settings)
            return restored.detached()
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            // If reading committed references fails, retain all imported images rather than risk deleting live inputs.
            if (committed != null) {
                failure.addCleanupFailure { resetTable(committed) }
            }
            val retained = try { load().references().toSet() } catch (
                @Suppress(
                    "TooGenericExceptionCaught"
                ) cleanup: Throwable
            ) {
                // Preserve the original error if the cleanup callback fails.
                failure.addSuppressed(cleanup)
                imported.map { it.absolutePath }.toSet()
            }
            for (file in imported.filter { it.absolutePath !in retained }) {
                for (item in listOf(File(file.absolutePath + ".thum"), file)) {
                    cleanupImportFile(item) { path, error -> cleanupWarnings.add(recoveryWarning(path, error)) }
                }
            }
            throw failure
        }
    }

    @Synchronized
    fun removeSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.removeImages(points)
        store.save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    @Synchronized
    fun removeAt(x: Int, y: Int): ProjectTable {
        val before = load()
        val removed = before.cells.firstOrNull { it.x == x && it.y == y }?.imageFile
        val updated = before.removeImage(x, y)
        store.save(updated)
        if (removed != null) cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    private fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable) {
        val retained = updated.references().toSet()
        val removedReferences = before.references().toSet() - retained
        if (removedReferences.isEmpty()) return
        if (inspectImageDirectory { imageRecoveryDirectoryExists(images) } != true) return
        for (removed in removedReferences) {
            val file = File(removed)
            runCatching {
                if (file.canonicalFile.parentFile == images.canonicalFile) {
                    for (path in listOf(File(file.path + ".thum"), file)) {
                        if (path.exists() && !path.delete()) throw IOException("Cannot remove ${path.name}")
                    }
                }
            }.onFailure { cleanupWarnings.add(recoveryWarning(file, it)) }
        }
    }

    /** Recheck the confirmed image layout against the committed table before replacing it. */
    @Synchronized
    fun moveCells(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareMove(selected, target).apply()
        store.save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    /** 画像だけを交換し、参照集合と描画設定を維持する。 */
    @Synchronized
    fun swapImages(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable
    ): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareSwap(selected, target).apply()
        store.save(updated)
        return updated.detached()
    }

    @Synchronized
    fun mergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareMerge(selected).apply()
        store.save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    @Synchronized
    fun unmergeCell(x: Int, y: Int, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.unmergeAt(x, y)
        store.save(updated)
        return updated.detached()
    }

    private fun ensureSameContent(before: ProjectTable, expected: ProjectTable) {
        check(
            before.columns == expected.columns && before.rows == expected.rows && before.cells == expected.cells &&
                before.merges == expected.merges
        ) { "table changed while editing cells" }
    }

    /** Resolve only a source referenced by the last committed table. */
    @Synchronized
    fun imageFile(path: String): File {
        require(path in load().references()) { "image is not referenced by the project" }
        return File(path).also { check(it.isFile) { "referenced image is missing" } }
    }
}
