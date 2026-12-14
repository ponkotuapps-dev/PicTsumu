package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 特殊タブのアーカイブ操作・確認とキュー管理を共有する。 */
abstract class AdvancedController(
    final override val picTsumuController: PicTsumuController,
) : HasPicTsumuController {
    protected val uiState get() = picTsumuController.uiState
    protected val preferences get() = picTsumuController.preferences

    abstract suspend fun embeddedHelpUri(): String

    /** Downloads へエクスポートする。媒体への書込みだけを OS に委譲する。 */
    open fun onExport() {
        enqueueArchiveExport(::exportToDownloads)
    }

    /** ZIP 選択の起動を OS に委譲する。 */
    open fun onImport() {
        if (uiState.isNotLoaded || uiState.isBusy || uiState.archive.value.pending != null) return
        chooseArchive()
    }

    /** 画面の寿命とともに確認を待つ。画面再生成時は保留状態から再開できる。 */
    suspend fun awaitPendingArchiveConfirmation(pending: PendingArchive) {
        if (uiState.archive.value.pending != pending) return
        val job = picTsumuController.dialogScope.launch {
            val confirmed = picTsumuController.contentRegistry.dialogConfirm(Res.string.archive_confirm)
            if (uiState.archive.value.pending == pending) {
                if (confirmed) confirmArchive() else dismissArchive()
            }
        }
        try {
            job.join()
        } finally {
            job.cancel()
        }
    }

    fun dismissArchiveMessage() {
        uiState.archive.update { it.copy(message = null) }
    }

    /** 確認を取り消して、一時領域の所有権を回収処理に渡す。 */
    fun dismissArchive() {
        val pending = uiState.archive.value.pending ?: return
        uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        scheduleDiscardCleanup(pending.directory)
    }

    /** 破棄確認後に復元する。失敗時は確定済みの表を読み直す。 */
    fun confirmArchive() {
        if (uiState.isNotLoaded) return
        val pending = uiState.archive.value.pending ?: return
        val accepted = uiState.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_ARCHIVE,
            onDiscard = { deleteImportDirectory(pending.directory) },
        ) {
            try {
                val table = withContext(picTsumuController.dispatchers.io) {
                    restoreArchive(pending) { empty ->
                        uiState.replaceTableWhileBusy(empty, BusyReason.IMPORTING_ARCHIVE)
                    }
                }
                uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
            } catch (failure: Throwable) {
                try {
                    val table = withContext(picTsumuController.dispatchers.io) { loadStoredTable() }
                    uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
                } catch (loadFailure: Throwable) {
                    failure.addSuppressed(loadFailure)
                }
                reportArchiveFailure(failure)
            } finally {
                try {
                    reportCleanupWarnings()
                } finally {
                    withContext(
                        NonCancellable + picTsumuController.dispatchers.io
                    ) { deleteImportDirectory(pending.directory) }
                }
            }
        }
        if (accepted) {
            uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        }
    }

    /** キューの終了後に、未確定の一時領域を回収する。IO にて呼ぶ。 */
    fun cleanPendingAfterShutdown() {
        uiState.archive.value.pending?.directory?.let(::deleteImportDirectory)
        uiState.archive.update { it.copy(pending = null) }
    }

    /** 選択済み ZIP を検証する。URI/ファイルの解決・展開先の差は extract に閉じ込める。 */
    protected fun prepareArchive(fromPicker: Boolean, extract: (String) -> ArchiveManifest) {
        if (uiState.isNotLoaded || uiState.archive.value.pending != null) {
            if (fromPicker) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            return
        }
        val task: suspend () -> Unit = {
            var work: String? = null
            try {
                val expected = uiState.table.detached()
                val pending = withContext(picTsumuController.dispatchers.io) {
                    val directory = createImportDirectory()
                    work = directory
                    PendingArchive(directory, extract(directory), expected)
                }
                if (canKeepPendingArchive()) {
                    uiState.archive.update { it.copy(pending = pending) }
                    work = null
                }
            } catch (failure: Throwable) {
                reportArchiveFailure(failure)
            } finally {
                withContext(NonCancellable + picTsumuController.dispatchers.io) { work?.let(::deleteImportDirectory) }
            }
        }
        val accepted = if (fromPicker) {
            uiState.enqueueBusyFrom(
                QueueItemType.IMPORT,
                BusyReason.PICKING_IMAGE,
                BusyReason.IMPORTING_ARCHIVE,
                block = task,
            )
        } else {
            uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE, block = task)
        }
        if (fromPicker && !accepted) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 表のスナップショット取得・IO 実行・通知を共有する。 */
    protected fun enqueueArchiveExport(export: (ProjectTable) -> String) {
        if (uiState.isNotLoaded) return
        uiState.enqueueBusy(QueueItemType.OTHER, BusyReason.EXPORTING_ARCHIVE) {
            try {
                val table = uiState.table.detached()
                val location = withContext(picTsumuController.dispatchers.io) { export(table) }
                uiState.archive.update { it.copy(message = location) }
            } catch (failure: Throwable) {
                reportArchiveFailure(failure)
            }
        }
    }

    protected abstract fun chooseArchive()
    protected abstract fun exportToDownloads(table: ProjectTable): String
    protected abstract fun createImportDirectory(): String
    protected abstract fun deleteImportDirectory(directory: String)
    protected abstract fun restoreArchive(pending: PendingArchive, onCleared: (ProjectTable) -> Unit): ProjectTable
    protected abstract fun loadStoredTable(): ProjectTable

    protected open fun canKeepPendingArchive(): Boolean = true
    protected open fun reportCleanupWarnings() = Unit

    /** Android はプロセス共有キューで回収する。Desktop は終了時にも待機する別の IO 所有者を使う。 */
    protected open fun scheduleDiscardCleanup(directory: String) {
        uiState.enqueue(QueueItemType.OTHER) {
            withContext(NonCancellable + picTsumuController.dispatchers.io) { deleteImportDirectory(directory) }
        }
    }

    protected open fun publishArchiveFailure(failure: Throwable) {
        uiState.archive.update { it.copy(error = failure.message ?: failure.toString()) }
    }

    private fun reportArchiveFailure(failure: Throwable) {
        reportFailure(failure)
        publishArchiveFailure(failure)
    }
}
