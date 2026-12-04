package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.insertImage
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.removeImage
import dev.ponkotuapps.picTsumu.common.model.removeImages
import dev.ponkotuapps.picTsumu.common.model.resetImageSettings
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.editGrid
import dev.ponkotuapps.picTsumu.common.model.patchImageSettings
import dev.ponkotuapps.picTsumu.common.model.changedImageDefaults
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwap
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.unmergeAt
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlin.time.Clock

/** One persisted project; all blocking methods belong on the background executor. */
internal class DesktopProjectRepository(private val root: Path, private val renderer: DesktopRender, private val preferences: AppPref? = null,
    private val reportCleanupFailure: (Throwable) -> Unit = { failure ->
        LogTag("DesktopProjectRepository").e(failure)
        runCatching { telemetry.e(failure) }
    },
    private val cleanupGuard: ((() -> Unit) -> Boolean) = { action -> action(); true }) {

    companion object {
        private const val MAX_PROJECT_BYTES = 1024 * 1024
        private const val MAX_IMPORT_BYTES = 2L * 1024 * 1024 * 1024
    }
    private val images = root.resolve("images").toAbsolutePath().normalize()
    private val project = root.resolve("project.json")
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val cleanupWarnings = mutableListOf<String>()
    private val pendingCleanup = mutableSetOf<String>()

    @Synchronized fun takeCleanupWarning(): String? = cleanupWarnings.takeIf { it.isNotEmpty() }
        ?.joinToString("\n")?.also { cleanupWarnings.clear() }

    /** 回収失敗は利用者に示し、計測側が失敗しても回収を続ける。 */
    private fun recordCleanupFailure(path: Path, failure: Exception) {
        runCatching { reportCleanupFailure(failure) }
        cleanupWarnings.add(runBlocking { getString(Res.string.cleanup_failed, path.toString(), failure.message ?: failure.toString()) })
    }

    /** Called only while the caller holds the exclusive cross-process input lease. */
    @Synchronized fun recoverInterruptedImports(table: ProjectTable?) {
        if (!Files.isDirectory(images, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
        val retained = table?.references().orEmpty().flatMap { name ->
            val path = Path.of(name).toAbsolutePath().normalize()
            listOf(path, path.resolveSibling(path.fileName.toString() + ".thum"))
        }.toSet()
        val managed = Regex("[0-9]{8}-[0-9]{6}-[1-9][0-9]{0,5}(\\.thum)?")
        val temporary = Regex("\\.import-.+\\.tmp")
        Files.newDirectoryStream(images).use { entries ->
            for (path in entries) {
                val name = path.fileName.toString()
                if (path in retained || !Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue
                if (!temporary.matches(name) && (table == null || !managed.matches(name))) continue
                try { Files.deleteIfExists(path) }
                catch (failure: IOException) { recordCleanupFailure(path, failure) }
            }
        }
    }

    @Synchronized fun load(): ProjectTable {
        if (Files.notExists(project)) return ProjectTable(0, 1, 1, emptyList(), emptyList(), preferences?.defaultOutputSettings() ?: ProjectTable.OutputSettings())
        val bytes = Files.newInputStream(project).use { it.readNBytes(MAX_PROJECT_BYTES + 1) }
        if (bytes.size > MAX_PROJECT_BYTES) throw IOException("project exceeds size limit")
        val table = try {
            val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            val document = json.parseToJsonElement(text).jsonObject
            require(document.getValue("version").jsonPrimitive.int == 1)
            json.decodeFromJsonElement(ProjectTable.serializer(), document.getValue("table")).also { it.validate() }
        } catch (error: Exception) {
            throw IOException("invalid saved project", error)
        }
        return recoverPendingDefaults(table)
    }

    private fun recoverPendingDefaults(table: ProjectTable): ProjectTable {
        val pending = table.pendingCellDefaults ?: return table
        val pref = checkNotNull(preferences) { "Cannot recover cell defaults without preferences" }
        pref.writeDefaultImageSettingsDurably(pending)
        return table.copy(pendingCellDefaults = null).also { save(it) }
    }

    /** Commit the table and recovery record first; replay preferences on the next load if interrupted. */
    @Synchronized fun updateCellDefaults(newDefaults: ProjectTable.ImageSettings, expectedDefaults: ProjectTable.ImageSettings,
        applyToCells: Boolean, expected: ProjectTable): ProjectTable {
        newDefaults.validate()
        val before = load()
        ensureSameContent(before, expected)
        val pref = checkNotNull(preferences) { "Preferences are unavailable" }
        check(pref.defaultImageSettings() == expectedDefaults) { "Cell defaults changed while editing" }
        val patch = changedImageDefaults(expectedDefaults, newDefaults)
        if (patch == ImageSettingsPatch()) return before.detached()
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = if (applyToCells && before.cells.isNotEmpty())
            before.patchImageSettings(before.cells.map { ProjectTable.Point(it.x, it.y) }.toSet(), patch)
        else before
        val prepared = updated.copy(revision = before.revision + 1, pendingCellDefaults = newDefaults)
        save(prepared)
        return recoverPendingDefaults(prepared).detached()
    }

    /** Atomically replace the project or leave the previous version in place. */
    @Synchronized fun save(table: ProjectTable) {
        table.validate()
        val bytes = buildJsonObject {
            put("version", 1)
            put("table", json.encodeToJsonElement(ProjectTable.serializer(), table))
        }.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_PROJECT_BYTES) { "project exceeds size limit" }
        Files.createDirectories(root)
        val temp = Files.createTempFile(root, ".project-", ".tmp")
        try {
            FileChannel.open(temp, StandardOpenOption.WRITE).use { channel ->
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
            Files.move(temp, project, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temp) }
    }

    /** Reject a move if the image layout changed after the overwrite confirmation. */
    @Synchronized fun moveCells(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareMove(selected, target).apply()
        save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    /** 画像だけを交換する。参照集合は変化しないため回収は不要。 */
    @Synchronized fun swapImages(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareSwap(selected, target).apply()
        save(updated)
        return updated.detached()
    }

    @Synchronized fun mergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.prepareMerge(selected).apply()
        save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    @Synchronized fun unmergeCell(x: Int, y: Int, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.unmergeAt(x, y)
        save(updated)
        return updated.detached()
    }

    private fun ensureSameContent(before: ProjectTable, expected: ProjectTable) {
        check(before.columns == expected.columns && before.rows == expected.rows && before.cells == expected.cells && before.merges == expected.merges) { "table changed while editing cells" }
    }

    /** The source stream remains owned by the caller. */
    @Synchronized fun importAt(input: InputStream, x: Int, y: Int, maxBytes: Long = MAX_IMPORT_BYTES,
        onBytesCopied: (Long) -> Unit = {}, isCancelled: () -> Boolean = { false },
        control: DesktopImportControl? = null, onThumbnailProgress: (DesktopRender.Progress) -> Unit = {},
        onCopyFinished: (Long) -> Unit = {}): ProjectTable {
        val before = load()
        before.insertImage(x, y, images.resolve("placement-validation").toString())
        val settings = preferences?.defaultImageSettings() ?: ProjectTable.ImageSettings()
        val image = stageImport(input, settings, maxBytes, onBytesCopied, isCancelled, control, onThumbnailProgress, onCopyFinished)
        var committing = false
        try {
            val updated = before.insertImage(x, y, image.imageFile, settings).let { table ->
                table.copy(cells = table.cells.map { if (it.imageFile == image.imageFile) image.copy(x = it.x, y = it.y) else it })
            }
            updated.validate()
            control?.beginCommit()
            committing = true
            save(updated)
            return updated.detached()
        } finally {
            if (!committing) discardStaged(image)
        }
    }

    /** Sequentially prepare files; on interruption commit only the completed prefix. */
    @Synchronized fun importDropped(paths: List<Path>, plan: TableDropPlacement, control: DesktopImportControl,
        onBytesCopied: (Long) -> Unit = {}, onThumbnailProgress: (DesktopRender.Progress) -> Unit = {},
        onCopyFinished: (Long) -> Unit = {}, onFileStarted: () -> Unit = {}): ProjectTable {
        val before = load()
        ensureSameContent(before, plan.source)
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
                        staged += stageImport(input, settings, MAX_IMPORT_BYTES, onBytesCopied, { false }, control, onThumbnailProgress, onCopyFinished)
                    }
                }
                control.beginCommit()
            } catch (interrupted: DesktopImportCancelledException) {
                // 中断済みのため追加の中止要求は受理されない。完成済み画像だけを確定する。
                if (staged.isEmpty()) throw interrupted
            }
            val updated = plan.apply(staged).copy(output = before.output, pendingCellDefaults = before.pendingCellDefaults, revision = before.revision + 1)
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
            try { Files.deleteIfExists(candidate) }
            catch (failure: IOException) { recordCleanupFailure(candidate, failure) }
        }
    }

    /** Copy and generate a thumbnail without changing the persisted table. */
    private fun stageImport(input: InputStream, imageSettings: ProjectTable.ImageSettings, maxBytes: Long,
        onBytesCopied: (Long) -> Unit, isCancelled: () -> Boolean, control: DesktopImportControl?,
        onThumbnailProgress: (DesktopRender.Progress) -> Unit, onCopyFinished: (Long) -> Unit): ProjectTable.Cell {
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
            var count = 0L
            Files.newOutputStream(temp).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkCancelled()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) throw IOException("image read made no progress")
                    if (count > maxBytes - read) throw IOException("image exceeds size limit")
                    out.write(buffer, 0, read)
                    count += read
                    onBytesCopied(count)
                }
            }
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            checkCancelled()
            onCopyFinished(count)
            val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            var target: Path? = null
            for (attempt in 0 until 100_000) {
                val name = OutputName.candidate("\${date}-\${time}-\${serial}", now) {
                    Files.exists(images.resolve(it)) || Files.exists(images.resolve("$it.thum"))
                }
                val candidate = images.resolve(name)
                try {
                    target = Files.createFile(candidate)
                    break
                } catch (_: FileAlreadyExistsException) { /* retry */ }
            }
            val file = target ?: throw IOException("cannot allocate image name")
            owned = file
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            val thumbnail = file.resolveSibling(file.fileName.toString() + ".thum")
            val snapshot = run {
                val spec = buildJsonObject {
                    put("inFile", file.toString()); put("outFile", thumbnail.toString())
                    put("maxPixels", preferences?.previewMaxPixels?.value?.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS)
                }
                checkCancelled()
                val job = renderer.startThumbnailJson(spec.toString(), onThumbnailProgress)
                control?.attachThumbnail(job::cancel)
                val snapshot = try { job.await() } finally { control?.detachThumbnail() }
                if (snapshot.protocolError != null) throw IOException("thumbnail generation failed: ${snapshot.protocolError}")
                if (snapshot.exitCode == 4) throw DesktopImportCancelledException()
                if (snapshot.exitCode != 0 || snapshot.thumbnail == null) {
                    throw IOException("thumbnail generation failed: ${snapshot.protocolError ?: snapshot.log}")
                }
                checkCancelled()
                snapshot
            }
            val result = requireNotNull(snapshot.thumbnail)
            checkCancelled()
            val cell = ProjectTable.Cell(0, 0, file.toString(), imageSettings,
                ProjectTable.SourceSize(result.sourceWidth, result.sourceHeight), snapshot.warnings.toList())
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

    @Synchronized fun editGrid(operation: GridEdit, index: Int, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.editGrid(operation, index)
        save(updated)
        return updated.detached()
    }

    @Synchronized fun updateCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        settings.validate()
        val cell = requireNotNull(before.cells.firstOrNull { it.x == x && it.y == y }) { "image cell is missing" }
        if (cell.settings == settings) return before.detached()
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, cells = before.cells.map { if (it.x == x && it.y == y) it.copy(settings = settings) else it })
        updated.validate()
        save(updated)
        return updated.detached()
    }

    @Synchronized fun patchCellSettings(points: Set<ProjectTable.Point>, patch: ImageSettingsPatch, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.patchImageSettings(points, patch)
        if (updated != before) save(updated)
        return updated.detached()
    }

    @Synchronized fun resetCellSettings(points: Set<ProjectTable.Point>, defaults: ProjectTable.ImageSettings, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.resetImageSettings(points, defaults)
        if (updated != before) save(updated)
        return updated.detached()
    }

    /** Reset only the confirmed table, preserving its output settings. */
    @Synchronized fun resetTable(expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        check(before.revision < Long.MAX_VALUE) { "project revision exhausted" }
        val updated = before.copy(revision = before.revision + 1, columns = 1, rows = 1, cells = emptyList(), merges = emptyList())
        save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    /** 確認後に表を空にし、管理コピーとサムネイルを作ってからアーカイブを反映する。 */
    @Synchronized fun restoreArchive(directory: Path, manifest: ArchiveManifest, expected: ProjectTable, onCleared: (ProjectTable) -> Unit = {}): ProjectTable {
        manifest.validate()
        val pref = checkNotNull(preferences) { "Preferences are unavailable" }
        val previousNames = expected.references().map { Path.of(it).fileName.toString() }.toSet()
        val empty = resetTable(expected)
        onCleared(empty)
        Files.createDirectories(images)
        val imported = mutableListOf<Path>()
        var committed: ProjectTable? = null
        try {
            val copies = mutableMapOf<String, Pair<Path, DesktopRender.Snapshot>>()
            for (name in manifest.cells.map { it.image }.distinct()) {
                val source = directory.resolve("images").resolve(name)
                val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                val target = (0 until 100_000).firstNotNullOfOrNull {
                    val candidate = images.resolve(OutputName.candidate("\${date}-\${time}-\${serial}", now) {
                        it in previousNames || Files.exists(images.resolve(it)) || Files.exists(images.resolve("$it.thum"))
                    })
                    try { Files.createFile(candidate) } catch (_: FileAlreadyExistsException) { null }
                } ?: throw IOException("cannot allocate image name")
                imported.add(target)
                Files.newInputStream(source).use { input -> Files.newOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) } }
                FileChannel.open(target, StandardOpenOption.WRITE).use { it.force(true) }
                val thumbnail = target.resolveSibling(target.fileName.toString() + ".thum")
                val request = buildJsonObject {
                    put("inFile", target.toString()); put("outFile", thumbnail.toString())
                    put("maxPixels", pref.previewMaxPixels.value.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS)
                }
                val result = renderer.startThumbnailJson(request.toString()).await()
                if (result.exitCode != 0 || result.protocolError != null || result.thumbnail == null)
                    throw IOException("thumbnail generation failed: ${result.protocolError ?: result.log}")
                copies[name] = target to result
            }
            check(empty.revision < Long.MAX_VALUE) { "project revision exhausted" }
            val restored = manifest.toTable(empty.output) { copies.getValue(it).first.toString() }.let { table ->
                table.copy(revision = empty.revision + 1, cells = table.cells.zip(manifest.cells).map { (cell, source) ->
                    val result = copies.getValue(source.image).second
                    val dimensions = requireNotNull(result.thumbnail)
                    cell.copy(sourceSize = ProjectTable.SourceSize(dimensions.sourceWidth, dimensions.sourceHeight), warnings = result.warnings.toList())
                })
            }
            restored.validate()
            save(restored)
            committed = restored
            pref.restoreArchiveSettingsDurably(manifest.settings)
            return restored.detached()
        } catch (failure: Throwable) {
            if (committed != null) {
                try { resetTable(committed) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            }
            // A failed atomic save can be ambiguous; do not remove referenced files.
            val retained = try { load().references().toSet() } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
                imported.map { it.toString() }.toSet()
            }
            for (path in imported.filter { it.toString() !in retained }) {
                for (file in listOf(path.resolveSibling(path.fileName.toString() + ".thum"), path)) {
                    try { Files.deleteIfExists(file) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                }
            }
            throw failure
        }
    }

    @Synchronized fun removeSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable): ProjectTable {
        val before = load()
        ensureSameContent(before, expected)
        val updated = before.removeImages(points)
        save(updated)
        cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    @Synchronized fun removeAt(x: Int, y: Int): ProjectTable {
        val before = load()
        val removed = before.cells.firstOrNull { it.x == x && it.y == y }?.imageFile
        val updated = before.removeImage(x, y)
        save(updated)
        if (removed != null) cleanupUnreferenced(before, updated)
        return updated.detached()
    }

    private fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable) {
        pendingCleanup += before.references().toSet() - updated.references().toSet()
        retryPendingCleanup()
    }

    /** Recheck current references while holding the exclusive lease before deleting candidates. */
    @Synchronized fun retryPendingCleanup(): Boolean {
        if (pendingCleanup.isEmpty()) return true
        return try { cleanupGuard {
          val retained = load().references().toSet()
          for (removed in pendingCleanup.toList()) {
            if (removed in retained) { pendingCleanup.remove(removed); continue }
            val file = Path.of(removed).toAbsolutePath().normalize()
            if (file.parent == images) {
                var failed = false
                for (path in listOf(file.resolveSibling(file.fileName.toString() + ".thum"), file)) {
                    try { Files.deleteIfExists(path) }
                    catch (failure: IOException) { failed = true; recordCleanupFailure(path, failure) }
                }
                if (!failed) pendingCleanup.remove(removed)
            } else {
                pendingCleanup.remove(removed)
            }
          }
        } } catch (failure: Exception) {
            recordCleanupFailure(images, failure)
            true
        }
    }
}
