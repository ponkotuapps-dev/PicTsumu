package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.RENDERER_CANCELLED
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.requireSameCellContent
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.repository.InterruptedImportRecovery
import dev.ponkotuapps.picTsumu.common.repository.JvmProjectRepository
import dev.ponkotuapps.picTsumu.common.repository.MAX_MANAGED_IMAGE_BYTES
import dev.ponkotuapps.picTsumu.common.repository.copyManagedImage
import dev.ponkotuapps.picTsumu.common.repository.reserveManagedImageName
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.getString
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** One persisted project; all blocking methods belong on the background executor. */
internal class DesktopProjectRepository(
    root: Path,
    private val renderer: DesktopRender,
    preferences: AppPref? = null,
    private val reportCleanupFailure: (Throwable) -> Unit = { failure ->
        LogTag("DesktopProjectRepository").e(failure)
        runCatching { telemetry.e(failure) }
    },
    private val cleanupGuard: ((() -> Unit) -> Boolean) = { action ->
        action()
        true
    }
) : JvmProjectRepository(preferences) {

    private val images = root.resolve("images").toAbsolutePath().normalize()
    private val store = DesktopProjectStore(root)
    private val cleanupWarnings = mutableListOf<String>()
    private val pendingCleanup = mutableSetOf<String>()

    @Synchronized fun takeCleanupWarning(): String? = cleanupWarnings.takeIf { it.isNotEmpty() }
        ?.joinToString("\n")?.also { cleanupWarnings.clear() }

    /** 回収失敗は利用者に示し、計測側が失敗しても回収を続ける。 */
    private fun recordCleanupFailure(path: Path, failure: Exception) {
        runCatching { reportCleanupFailure(failure) }
        cleanupWarnings.add(
            runBlocking {
                getString(Res.string.cleanup_failed, path.toString(), failure.message ?: failure.toString())
            }
        )
    }

    /** Called only while the caller holds the exclusive cross-process input lease. */
    @Synchronized fun recoverInterruptedImports(table: ProjectTable?) {
        if (!Files.isDirectory(images, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
        val recovery = InterruptedImportRecovery(table)
        Files.newDirectoryStream(images).use { entries ->
            for (path in entries) {
                if (!recovery.shouldRemove(path) ||
                    !Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                ) {
                    continue
                }
                try { Files.deleteIfExists(path) } catch (failure: IOException) { recordCleanupFailure(path, failure) }
            }
        }
    }

    override fun loadCommitted(): ProjectTable? = store.load()

    override fun saveCommitted(table: ProjectTable) = store.save(table)

    /** The source stream remains owned by the caller. */
    @Synchronized fun importAt(
        input: InputStream,
        x: Int,
        y: Int,
        maxBytes: Long = MAX_MANAGED_IMAGE_BYTES,
        onBytesCopied: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        control: DesktopImportControl? = null,
        onThumbnailProgress: (DesktopRender.Progress) -> Unit = {},
        onCopyFinished: (Long) -> Unit = {}
    ): ProjectTable {
        return importSingleImage(
            x,
            y,
            images.resolve("placement-validation").toString(),
            stage = { settings ->
                stageImport(
                    input,
                    settings,
                    maxBytes,
                    onBytesCopied,
                    isCancelled,
                    control,
                    onThumbnailProgress,
                    onCopyFinished,
                )
            },
            beginCommit = { control?.beginCommit() },
            discard = ::discardStaged,
        )
    }

    /** Sequentially prepare files; on interruption commit only the completed prefix. */
    @Synchronized fun importDropped(
        paths: List<Path>,
        plan: TableDropPlacement,
        control: DesktopImportControl,
        onBytesCopied: (Long) -> Unit = {},
        onThumbnailProgress: (DesktopRender.Progress) -> Unit = {},
        onCopyFinished: (Long) -> Unit = {},
        onFileStarted: () -> Unit = {}
    ): ProjectTable {
        val before = load()
        before.requireSameCellContent(plan.source)
        require(paths.size == plan.targets.size && before.revision < Long.MAX_VALUE)
        val settings = preferences?.defaultImageSettings() ?: ProjectTable.ImageSettings()
        val staged = mutableListOf<ProjectTable.Cell>()
        var committing = false
        try {
            try {
                for (path in paths) {
                    control.checkCancelled()
                    onFileStarted()
                    require(Files.isRegularFile(path)) { "Dropped item is not a regular file" }
                    Files.newInputStream(path).use { input ->
                        staged += stageImport(input, settings, MAX_MANAGED_IMAGE_BYTES, onBytesCopied, {
                            false
                        }, control, onThumbnailProgress, onCopyFinished)
                    }
                }
                control.beginCommit()
            } catch (interrupted: DesktopImportCancelledException) {
                // 中断済みのため追加の中止要求は受理されない。完成済み画像だけを確定する。
                if (staged.isEmpty()) throw interrupted
            }
            val updated = plan.apply(
                staged
            ).copy(
                output = before.output,
                pendingCellDefaults = before.pendingCellDefaults,
                revision = before.revision + 1
            )
            updated.validate()
            committing = true
            save(updated)
            cleanupUnreferenced(before, updated)
            return updated.detached()
        } finally {
            if (!committing) staged.forEach(::discardStaged)
        }
    }

    /** Remove only a managed copy which has not been committed. */
    private fun discardStaged(image: ProjectTable.Cell) {
        val path = Path.of(image.imageFile)
        for (candidate in listOf(path.resolveSibling(path.fileName.toString() + ".thum"), path)) {
            try {
                Files.deleteIfExists(
                    candidate
                )
            } catch (failure: IOException) { recordCleanupFailure(candidate, failure) }
        }
    }

    /** Copy and generate a thumbnail without changing the persisted table. */
    private fun stageImport(
        input: InputStream,
        imageSettings: ProjectTable.ImageSettings,
        maxBytes: Long,
        onBytesCopied: (Long) -> Unit,
        isCancelled: () -> Boolean,
        control: DesktopImportControl?,
        onThumbnailProgress: (DesktopRender.Progress) -> Unit,
        onCopyFinished: (Long) -> Unit,
        excludedNames: Set<String> = emptySet(),
    ): ProjectTable.Cell {
        require(maxBytes > 0)
        fun checkCancelled() {
            if (Thread.currentThread().isInterrupted || isCancelled()) throw DesktopImportCancelledException()
            control?.checkCancelled()
        }
        Files.createDirectories(images)
        val temp = Files.createTempFile(images, ".import-", ".tmp")
        var owned: Path? = null
        var staged = false
        try {
            val count = Files.newOutputStream(temp).use { out ->
                copyManagedImage(input, out, maxBytes, ::checkCancelled, onBytesCopied)
            }
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            checkCancelled()
            onCopyFinished(count)
            val file = reserveImageName(excludedNames)
            owned = file
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            val thumbnail = file.resolveSibling(file.fileName.toString() + ".thum")
            val snapshot = run {
                val spec = buildJsonObject {
                    put("inFile", file.toString())
                    put("outFile", thumbnail.toString())
                    put(
                        "maxPixels",
                        preferences?.previewMaxPixels?.value?.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
                    )
                }
                checkCancelled()
                val job = renderer.startThumbnailJson(spec.toString(), onThumbnailProgress)
                control?.attachThumbnail(job::cancel)
                val snapshot = try { job.await() } finally { control?.detachThumbnail() }
                checkIo(snapshot.protocolError == null) {
                    "thumbnail generation failed: ${snapshot.protocolError}"
                }
                if (snapshot.exitCode == RENDERER_CANCELLED) throw DesktopImportCancelledException()
                checkIo(snapshot.exitCode == 0 && snapshot.thumbnail != null) {
                    "thumbnail generation failed: ${snapshot.protocolError ?: snapshot.log}"
                }
                checkCancelled()
                snapshot
            }
            val result = requireNotNull(snapshot.thumbnail)
            checkCancelled()
            val cell = ProjectTable.Cell(
                0,
                0,
                file.toString(),
                imageSettings,
                ProjectTable.SourceSize(result.sourceWidth, result.sourceHeight),
                snapshot.warnings.toList()
            )
            staged = true
            return cell
        } finally {
            Files.deleteIfExists(temp)
            if (!staged && owned != null) {
                Files.deleteIfExists(owned.resolveSibling(owned.fileName.toString() + ".thum"))
                Files.deleteIfExists(owned)
            }
        }
    }

    override fun stageArchiveImage(
        source: Path,
        excludedNames: Set<String>,
        onReserved: (String) -> Unit,
    ): ProjectTable.Cell {
        return Files.newInputStream(source).use {
            stageImport(
                it,
                ProjectTable.ImageSettings(),
                MAX_MANAGED_IMAGE_BYTES,
                {},
                { false },
                null,
                {},
                {},
                excludedNames,
            ).also { onReserved(it.imageFile) }
        }
    }

    override fun discardArchiveImage(path: String, failure: Throwable) {
        val file = Path.of(path)
        for (item in listOf(file.resolveSibling(file.fileName.toString() + ".thum"), file)) {
            failure.addCleanupFailure { Files.deleteIfExists(item) }
        }
    }

    /** Reserve a unique image path before writing, including concurrent filename collisions. */
    private fun reserveImageName(excludedNames: Set<String>): Path = reserveManagedImageName(
        excludedNames,
        exists = { Files.exists(images.resolve(it)) },
        reserve = { name ->
            try {
                Files.createFile(images.resolve(name))
            } catch (_: FileAlreadyExistsException) {
                null
            }
        },
    )

    override fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable) {
        pendingCleanup += before.references().toSet() - updated.references().toSet()
        retryPendingCleanup()
    }

    /** Recheck current references while holding the exclusive lease before deleting candidates. */
    @Synchronized fun retryPendingCleanup(): Boolean {
        if (pendingCleanup.isEmpty()) return true
        return try {
            cleanupGuard {
                val retained = load().references().toSet()
                for (removed in pendingCleanup.toList()) {
                    if (removed in retained) {
                        pendingCleanup.remove(removed)
                        continue
                    }
                    val file = Path.of(removed).toAbsolutePath().normalize()
                    if (file.parent == images) {
                        var failed = false
                        for (path in listOf(file.resolveSibling(file.fileName.toString() + ".thum"), file)) {
                            try { Files.deleteIfExists(path) } catch (failure: IOException) {
                                failed = true
                                recordCleanupFailure(path, failure)
                            }
                        }
                        if (!failed) pendingCleanup.remove(removed)
                    } else {
                        pendingCleanup.remove(removed)
                    }
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Archive rollback or deferred recovery must preserve input references on all callback failures.
            recordCleanupFailure(images, failure)
            true
        }
    }
}
