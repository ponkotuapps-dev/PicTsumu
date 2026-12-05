package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.net.Uri
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

private const val ARCHIVE_COPY_BUFFER_BYTES = 64 * 1024
private const val MAX_ARCHIVE_BYTES = 65L * 1024 * 1024 * 1024

/** アーカイブの検証・復元・出力と一時ファイルを管理する。 */
internal class AndroidArchiveController(
    private val uiState: PicTsumuUiState,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val appPref: AppPref,
    private val activityState: MutableStateFlow<MainActivityState>,
) {
    /** プレビューと一時作業に使うアプリのキャッシュ領域。 */
    private val cacheDir get() = application.cacheDir

    /** Downloads に表データをエクスポートする。 */
    fun exportArchive() {
        if (uiState.isNotLoaded) return
        val task: suspend () -> Unit = {
            try {
                val table = uiState.table.detached()
                val location = withContext(dispatcherProvider.io) {
                    val saved = exportAndroidArchive(application, table, appPref)
                    androidArchiveDisplayLocation(application, saved)
                }
                uiState.archive.update { it.copy(message = location) }
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                uiState.archive.update { it.copy(error = ex.message ?: ex.toString()) }
            }
        }
        uiState.enqueueBusy(QueueItemType.OTHER, BusyReason.EXPORTING_ARCHIVE, block = task)
    }

    /** ピッカーの ZIP を一時領域へコピー・検証してから確認画面を表示する。 */
    fun prepareArchive(uri: Uri, fromPicker: Boolean = false) {
        if (uiState.isNotLoaded || uiState.archive.value.pending != null) {
            if (fromPicker) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            return
        }
        val task: suspend () -> Unit = {
            var work: File? = null
            try {
                val expected = uiState.table.detached()
                val pending = withContext(dispatcherProvider.io) {
                    val root = java.nio.file.Files.createTempDirectory(cacheDir.toPath(), "archive-import-").toFile()
                    work = root
                    val zip = File(root, "input.zip")
                    val source = checkIoNotNull(application.contentResolver.openInputStream(uri)) {
                        "Cannot open archive"
                    }
                    source.use { input ->
                        zip.outputStream().use { output ->
                            val buffer = ByteArray(ARCHIVE_COPY_BUFFER_BYTES)
                            var count = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                checkIo(n != 0) { "Archive read made no progress" }
                                count += n
                                checkIo(count <= MAX_ARCHIVE_BYTES) { "Archive is too large" }
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    val data = File(root, "data")
                    check(data.mkdir()) { "Cannot create archive work directory" }
                    val manifest = ArchiveIO.extract(zip, data)
                    PendingArchive(root.absolutePath, manifest, expected)
                }
                uiState.archive.update { it.copy(pending = pending) }
                work = null
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                uiState.archive.update { it.copy(error = ex.message ?: ex.toString()) }
            } finally {
                withContext(NonCancellable + dispatcherProvider.io) { work?.deleteRecursively() }
            }
        }
        val accepted = if (fromPicker) {
            uiState.enqueueBusyFrom(
                QueueItemType.IMPORT,
                BusyReason.PICKING_IMAGE,
                BusyReason.IMPORTING_ARCHIVE,
                block = task
            )
        } else {
            uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE, block = task)
        }
        if (fromPicker && !accepted) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 確認を取り消して一時領域を削除する。 */
    fun dismissArchive() {
        val pending = uiState.archive.value.pending ?: return
        uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        uiState.enqueue(
            QueueItemType.OTHER
        ) { withContext(dispatcherProvider.io) { File(pending.directory).deleteRecursively() } }
    }

    /** 確認後に表を復元する。失敗時は保存済み表を読み直す。 */
    fun confirmArchive() {
        val pending = uiState.archive.value.pending ?: return
        val accepted = uiState.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_ARCHIVE,
            onDiscard = { File(pending.directory).deleteRecursively() }
        ) {
            try {
                val table = withContext(dispatcherProvider.io) {
                    repository.restoreArchive(
                        File(pending.directory, "data"),
                        pending.manifest,
                        pending.expected
                    ) { empty ->
                        uiState.replaceTableWhileBusy(empty, BusyReason.IMPORTING_ARCHIVE)
                    }
                }
                uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                try {
                    val table = withContext(dispatcherProvider.io) { repository.load() }
                    uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
                } catch (@Suppress("TooGenericExceptionCaught") loadFailure: Throwable) {
                    // Keep the original failure if reloading committed state also fails.
                    ex.addSuppressed(loadFailure)
                }
                uiState.archive.update { it.copy(error = ex.message ?: ex.toString()) }
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                withContext(NonCancellable + dispatcherProvider.io) { File(pending.directory).deleteRecursively() }
            }
        }
        if (accepted) {
            uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        }
    }

    /** ZIP ピッカーの予約と起動失敗の後始末。起動処理は保持しない。 */
    fun chooseArchive(launchPicker: () -> Unit) {
        if (!uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) return
        try {
            launchPicker()
        } catch (failure: Exception) {
            recordEx(failure)
            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            activityState.update { it.copy(activityError = failure.message ?: failure.toString()) }
        }
    }
}
