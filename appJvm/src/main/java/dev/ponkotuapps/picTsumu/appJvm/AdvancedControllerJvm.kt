package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.JvmAdvancedController
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Clock

private const val MAX_NAME_ATTEMPTS = 100_000

/** Desktop のファイルピッカー・出力ファイルの公開・永続化の境界。 */
internal class AdvancedControllerJvm(
    parent: PicTsumuController,
    private val controller: DesktopController,
    private val repository: DesktopProjectRepository,
    override val importRoot: Path,
    private val ioActions: CoroutineScope,
    private val isClosing: () -> Boolean,
    private val onError: (String) -> Unit,
) : JvmAdvancedController(parent) {
    override val importDirectoryPrefix = ".archive-import-"
    private val helpExtractionMutex = Mutex()

    override suspend fun embeddedHelpUri(): String = withContext(picTsumuController.dispatchers.io) {
        val indexUri: URI = helpExtractionMutex.withLock {
            extractEmbeddedHelp(
                destination = importRoot.resolve("help")
            ).toUri()
        }
        "$indexUri?la={lang}&theme={theme}"
    }

    override fun chooseArchive() {
        controller.filePicker.importArchive { prepareArchive(it, fromPicker = true) }
    }

    fun prepareArchive(path: Path, fromPicker: Boolean = false) {
        prepareArchive(fromPicker) { directory -> ArchiveIO.extract(path.toFile(), Path.of(directory).toFile()) }
    }

    override fun exportToDownloads(table: ProjectTable): String =
        exportArchiveTo(table, ::desktopDownloadsDirectory)

    /** 異なる Downloads の解決方法を使用する場合も同じ共通キューを通す。 */
    fun exportArchive(resolveDownloads: () -> Path) {
        enqueueArchiveExport { table -> exportArchiveTo(table, resolveDownloads) }
    }

    override fun restoreArchive(pending: PendingArchive, onCleared: (ProjectTable) -> Unit): ProjectTable =
        repository.restoreArchive(Path.of(pending.directory), pending.manifest, pending.expected, onCleared)

    override fun loadStoredTable(): ProjectTable = repository.load()

    override fun canKeepPendingArchive(): Boolean = !isClosing()

    override fun scheduleDiscardCleanup(directory: String) {
        // Once the pending reference is removed, cleanup must survive shutdown cancellation.
        ioActions.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable + picTsumuController.dispatchers.io) { deleteImportDirectory(directory) }
        }
    }

    override fun publishArchiveFailure(failure: Throwable) {
        onError(message(Res.string.message_with_detail, message(Res.string.archive_failed), failure.message.toString()))
    }

    private fun exportArchiveTo(table: ProjectTable, resolveDownloads: () -> Path): String {
        val downloads = resolveDownloads()
        require(Files.isDirectory(downloads)) { "Downloads directory does not exist: $downloads" }
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

        @Suppress("SpellCheckingInspection")
        val temp = Files.createTempFile(downloads, ".pictsumu-export-", ".tmp")
        try {
            Files.newOutputStream(temp).use { ArchiveIO.export(it, table, preferences.archiveSettings()) }
            var result: Path? = null
            var attemptsRemaining = MAX_NAME_ATTEMPTS
            while (attemptsRemaining-- > 0) {
                val name = OutputName.archiveCandidate(now) { Files.exists(downloads.resolve(it)) }
                val candidate = downloads.resolve(name)
                try {
                    Files.move(temp, candidate)
                    result = candidate
                    break
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                }
            }
            return (result ?: throw IOException("Cannot allocate archive name")).toString()
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
