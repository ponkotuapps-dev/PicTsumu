package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Clock

private const val MAX_NAME_ATTEMPTS = 100_000

/** アーカイブの検証・復元・エクスポートと一時ファイルを管理する。 */
internal class DesktopArchiveController(
    private val root: Path,
    private val uiState: PicTsumuUiState,
    private val repository: DesktopProjectRepository,
    private val preferences: AppPref?,
    private val dispatchers: DispatcherProvider,
    private val ioActions: CoroutineScope,
    private val isClosing: () -> Boolean,
    private val onError: (String) -> Unit,
) {
    private val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }

    /** 指定 ZIP を検証してから破棄確認を表示する。 */
    fun prepareArchive(path: Path, fromPicker: Boolean = false) {
        val state = editor
        if (state == null || state.archive.value.pending != null) {
            if (fromPicker) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            return
        }
        val task: suspend () -> Unit = {
            var directory: Path? = null
            try {
                val expected = state.table.detached()
                val pending = withContext(dispatchers.io) {
                    Files.createDirectories(root)
                    val work = Files.createTempDirectory(root, ".archive-import-")
                    directory = work
                    val manifest = ArchiveIO.extract(path.toFile(), work.toFile())
                    PendingArchive(work.toString(), manifest, expected)
                }
                if (!isClosing()) {
                    uiState.archive.update { it.copy(pending = pending) }
                    directory = null
                }
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                onError(
                    message(
                        Res.string.message_with_detail,
                        message(Res.string.archive_failed),
                        failure.message.toString(),
                    ),
                )
            } finally {
                directory?.toFile()?.deleteRecursively()
            }
        }
        val accepted = if (fromPicker) {
            state.enqueueBusyFrom(
                QueueItemType.IMPORT,
                BusyReason.PICKING_IMAGE,
                BusyReason.IMPORTING_ARCHIVE,
                block = task,
            )
        } else {
            state.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE, block = task)
        }
        if (fromPicker && !accepted) state.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 確認を取り消し、検証に使った一時ディレクトリを回収する。 */
    fun dismissArchive() {
        val pending = uiState.archive.value.pending ?: return
        uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        // Once the pending reference is removed, cleanup must survive shutdown cancellation.
        ioActions.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable + dispatchers.io) { Path.of(pending.directory).toFile().deleteRecursively() }
        }
    }

    /** 破棄確認後にアーカイブを復元する。 */
    fun confirmArchive() {
        val state = editor ?: return
        val pending = uiState.archive.value.pending ?: return
        val accepted = state.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_ARCHIVE,
            onDiscard = { Path.of(pending.directory).toFile().deleteRecursively() },
        ) {
            try {
                val table = withContext(dispatchers.io) {
                    repository.restoreArchive(Path.of(pending.directory), pending.manifest, pending.expected) { empty ->
                        state.replaceTableWhileBusy(empty, BusyReason.IMPORTING_ARCHIVE)
                    }
                }
                state.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                try {
                    val table = withContext(dispatchers.io) { repository.load() }
                    state.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
                } catch (@Suppress("TooGenericExceptionCaught") loadFailure: Throwable) {
                    // Keep the original failure if reloading committed state also fails.
                    failure.addSuppressed(loadFailure)
                }
                onError(
                    message(
                        Res.string.message_with_detail,
                        message(Res.string.archive_failed),
                        failure.message.toString(),
                    ),
                )
            } finally {
                withContext(NonCancellable + dispatchers.io) { Path.of(pending.directory).toFile().deleteRecursively() }
            }
        }
        if (accepted) {
            uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        }
    }

    /** 表と設定をダウンロードフォルダーに ZIP として保存する。 */
    fun exportArchive(resolveDownloads: () -> Path) {
        val state = editor ?: return
        state.enqueueBusy(QueueItemType.OTHER, BusyReason.EXPORTING_ARCHIVE) {
            try {
                val table = state.table.detached()
                val target = withContext(dispatchers.io) {
                    val pref = checkNotNull(preferences) { "Preferences are unavailable" }
                    val downloads = resolveDownloads()
                    require(Files.isDirectory(downloads)) { "Downloads directory does not exist: $downloads" }
                    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

                    @Suppress("SpellCheckingInspection")
                    val temp = Files.createTempFile(downloads, ".pictsumu-export-", ".tmp")
                    try {
                        Files.newOutputStream(temp).use { ArchiveIO.export(it, table, pref.archiveSettings()) }
                        var result: Path? = null
                        var attemptsRemaining = MAX_NAME_ATTEMPTS
                        while (attemptsRemaining-- > 0) {
                            val name = OutputName.candidate(
                                $$"PicTsumu-${date}-${time}",
                                now,
                                ".zip",
                            ) { Files.exists(downloads.resolve(it)) }
                            val candidate = downloads.resolve(name)
                            try {
                                Files.move(temp, candidate)
                                result = candidate
                                break
                            } catch (_: java.nio.file.FileAlreadyExistsException) {
                            }
                        }
                        result ?: throw IOException("Cannot allocate archive name")
                    } finally {
                        Files.deleteIfExists(temp)
                    }
                }
                uiState.archive.update { it.copy(message = target.toString()) }
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                onError(
                    message(
                        Res.string.message_with_detail,
                        message(Res.string.archive_failed),
                        failure.message.toString(),
                    ),
                )
            }
        }
    }

    fun cleanPendingAfterShutdown() {
        uiState.archive.value.pending?.directory?.let { Path.of(it).toFile().deleteRecursively() }
        uiState.archive.update { it.copy(pending = null) }
    }
}
