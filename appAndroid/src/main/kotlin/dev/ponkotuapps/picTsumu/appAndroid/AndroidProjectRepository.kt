package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.appAndroid.engine.AndroidThumbnail
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.ThumbnailResult
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.repository.InterruptedImportRecovery
import dev.ponkotuapps.picTsumu.common.repository.JvmProjectRepository
import dev.ponkotuapps.picTsumu.common.repository.MAX_MANAGED_IMAGE_BYTES
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import dev.ponkotuapps.picTsumu.common.util.runCleanupActions
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path

/** Single-owner coordinator. Call blocking operations off the main thread. */
internal class AndroidProjectRepository(
    private val filesDir: File,
    preferences: AppPref? = null,
) : JvmProjectRepository(preferences) {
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
            runCleanupActions(
                listOf(
                    { recoverAndroidThumbnailWork(filesDir) },
                    { clearAndroidThumbnailRequests(filesDir) },
                ),
            )
        } catch (failure: IOException) {
            cleanupWarnings.add(recoveryWarning(filesDir, failure))
        }
    }

    /** Without committed project metadata, remove only unfinished copy files. */
    @Synchronized
    fun recoverInterruptedImports(table: ProjectTable?) {
        val recovery = InterruptedImportRecovery(table)
        val inspected = inspectImageDirectory<Pair<File, Array<File>>> {
            if (imageRecoveryDirectoryExists(images)) {
                images.canonicalFile to checkIoNotNull(images.listFiles()) { "Cannot list image directory" }
            } else {
                null
            }
        } ?: return
        val (directory, files) = inspected
        for (file in files) {
            if (!recovery.shouldRemove(file.toPath())) continue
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
        return importSingleImage(
            x,
            y,
            File(images, "placement-validation").absolutePath,
            stage = { settings ->
                stageImport(
                    input,
                    maxBytes,
                    settings,
                    onBytesCopied,
                    isCancelled,
                    control,
                    onCopyFinished,
                    onThumbnailProgress,
                )
            },
            beginCommit = { control?.beginCommit() },
            discard = { discardStaged(it.imageFile) },
        )
    }

    /** Desktop と同じ配置計画で URI を1件ずつコピーし、まとめて確定する。 */
    @Synchronized
    fun importPicked(
        plan: TableDropPlacement,
        control: AndroidImportControl,
        withInput: (Int, (InputStream) -> ProjectTable.Cell) -> ProjectTable.Cell,
        onBytesCopied: (Long) -> Unit,
        onCopyFinished: (Long) -> Unit,
        onThumbnailProgress: (Long, Long) -> Unit,
        onImagePrepared: () -> Unit,
    ): ProjectTable = importImageBatch(
        plan,
        stage = { index, settings ->
            control.checkCancelled()
            withInput(index) { input ->
                stageImport(
                    input,
                    MAX_MANAGED_IMAGE_BYTES,
                    settings,
                    onBytesCopied,
                    { false },
                    control,
                    onCopyFinished,
                    onThumbnailProgress,
                )
            }
        },
        onImagePrepared = onImagePrepared,
        beginCommit = control::beginCommit,
        isCancellation = { isAndroidImportCancellation(it, control.isCancelled()) },
        discard = { discardStaged(it.imageFile) },
    )

    private fun stageImport(
        input: InputStream,
        maxBytes: Long,
        settings: ProjectTable.ImageSettings,
        onBytesCopied: (Long) -> Unit,
        isCancelled: () -> Boolean,
        control: AndroidImportControl?,
        onCopyFinished: (Long) -> Unit,
        onThumbnailProgress: (Long, Long) -> Unit,
        excludedNames: Set<String> = emptySet(),
    ): ProjectTable.Cell {
        val reportCleanup: (File, Throwable) -> Unit = { file, failure ->
            cleanupWarnings.add(recoveryWarning(file, failure))
        }
        val imported = ManagedImageImport.copy(input, images, maxBytes, onBytesCopied, reportCleanup, excludedNames) {
            isCancelled() || control?.isCancelled() == true
        }
        var staged = false
        try {
            control?.checkCancelled()
            onCopyFinished(imported.bytes)
            val (result, warnings) = generateThumbnail(imported.file, control, onThumbnailProgress)
            control?.checkCancelled()
            val cell = ProjectTable.Cell(
                0,
                0,
                imported.file.absolutePath,
                settings,
                ProjectTable.SourceSize(result.sourceWidth, result.sourceHeight),
                warnings,
            )
            staged = true
            return cell
        } finally {
            if (!staged) discardStaged(imported.file.absolutePath)
        }
    }

    private fun discardStaged(path: String) {
        for (file in listOf(File("$path.thum"), File(path))) {
            cleanupImportFile(file) { item, error -> cleanupWarnings.add(recoveryWarning(item, error)) }
        }
    }

    override fun loadCommitted(): ProjectTable? = store.load()

    override fun saveCommitted(table: ProjectTable) = store.save(table)

    override fun stageArchiveImage(
        source: Path,
        excludedNames: Set<String>,
        onReserved: (String) -> Unit,
    ): ProjectTable.Cell {
        return source.toFile().inputStream().use {
            stageImport(
                it,
                MAX_MANAGED_IMAGE_BYTES,
                ProjectTable.ImageSettings(),
                {},
                { false },
                null,
                {},
                { _, _ -> },
                excludedNames,
            ).also { onReserved(it.imageFile) }
        }
    }

    override fun discardArchiveImage(path: String, failure: Throwable) = discardStaged(path)

    private fun generateThumbnail(
        file: File,
        control: AndroidImportControl? = null,
        onThumbnailProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Pair<ThumbnailResult, List<String>> {
        val reportCleanup: (File, Throwable) -> Unit = { item, failure ->
            cleanupWarnings.add(recoveryWarning(item, failure))
        }
        val warnings = mutableListOf<String>()
        val result = run {
            if (!work.isDirectory && !work.mkdirs()) {
                throw IOException("Cannot create thumbnail directories")
            }
            val output = File(file.absolutePath + ".thum")
            val request = File.createTempFile("thumbnail-request-", ".json", work)
            try {
                request.writeText(
                    JSONObject().put("inFile", file.absolutePath).put("outFile", output.absolutePath)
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
        return result to warnings.toList()
    }

    override fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable) {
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

    /** Resolve only a source referenced by the last committed table. */
    @Synchronized
    fun imageFile(path: String): File {
        require(path in load().references()) { "image is not referenced by the project" }
        return File(path).also { check(it.isFile) { "referenced image is missing" } }
    }
}
