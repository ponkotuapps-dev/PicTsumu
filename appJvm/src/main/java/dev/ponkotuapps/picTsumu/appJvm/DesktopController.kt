package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.resources.drop_overwrite_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_unmerge_confirm
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.prepareDropPlacement
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.dialog_operation_failed
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.cleanup_deferred
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_failed
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_path_failed
import dev.ponkotuapps.picTsumu.common.resources.drop_copy_required
import dev.ponkotuapps.picTsumu.common.resources.drop_files_required
import dev.ponkotuapps.picTsumu.common.resources.drop_destination_invalid
import dev.ponkotuapps.picTsumu.common.resources.drop_transfer_failed
import dev.ponkotuapps.picTsumu.common.resources.folder_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.grid_edit_failed
import dev.ponkotuapps.picTsumu.common.resources.image_load_failed
import dev.ponkotuapps.picTsumu.common.resources.image_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.image_remove_failed
import dev.ponkotuapps.picTsumu.common.resources.merge_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.move_failed
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image_failed
import dev.ponkotuapps.picTsumu.common.resources.operation_cancelled
import dev.ponkotuapps.picTsumu.common.resources.output_folder_missing
import dev.ponkotuapps.picTsumu.common.resources.recovery_failed
import dev.ponkotuapps.picTsumu.common.resources.reset_failed
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_name_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.saved_file_copied
import dev.ponkotuapps.picTsumu.common.resources.saved_file_path_copied
import dev.ponkotuapps.picTsumu.common.resources.swap_failed
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_in_use
import dev.ponkotuapps.picTsumu.common.resources.waiting_for_processing
import dev.ponkotuapps.picTsumu.common.resources.warning_label
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.dialog.askDropColumns
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.time.Clock

private fun message(resource: StringResource, vararg args: Any): String =
    runBlocking { getString(resource, *args) }

private val log = LogTag("DesktopController")

/** 画面に表示する操作失敗の例外をログと例外計測に送る。 */
private fun reportFailure(failure: Throwable) {
    log.e(failure)
    runCatching { telemetry.e(failure) }
}

/** 取り込み前の折返し・上書き確認。表スナップショットを保持する。 */
internal data class PendingDesktopDrop(
    val paths: List<Path>, val x: Int, val y: Int, val expected: ProjectTable,
    val plan: TableDropPlacement? = null,
    val mergeConfirmed: Boolean = false,
) {
    val requiresUnmergeConfirmation: Boolean
        get() = !mergeConfirmed && plan?.mergesToUnmerge?.isNotEmpty() == true
}

/** 画像コピーとサムネイル生成の通知を一つの取込みジョブで共有する。 */
private data class ImportCallbacks(
    val onBytesCopied: (Long) -> Unit,
    val onThumbnailProgress: (DesktopRender.Progress) -> Unit,
    val onCopyFinished: (Long) -> Unit,
    val onFileStarted: () -> Unit,
)

/** UI-thread state and one background queue for the single project and renderer. */
internal class DesktopController(
    private val root: Path,
    cli: Path,
    private val preferences: AppPref? = null,
    private val failures: FailureDatabase? = null,
    private val openImage: (Path) -> Unit = { path -> java.awt.Desktop.getDesktop().open(path.toFile()) },
    private val copyImage: (Path) -> Unit = { path -> copySavedFile(path) },
    private val copyImagePath: (Path) -> Unit = { path -> copySavedFilePath(path) },
    internal val uiState: PicTsumuUiState = PicTsumuUiState().apply { beginLoading() },
) {
    val contentRegistry = dev.ponkotuapps.picTsumu.common.ui.ContentRegistry()
    val dialogScope = createDialogScope(kotlinx.coroutines.Dispatchers.Main.immediate) {
        post { error = message(Res.string.dialog_operation_failed) }
    }

    private val renderer = DesktopRender(
        cli,
        System.getProperty("os.name").startsWith("Windows"),
        root.toAbsolutePath().resolve(DesktopInputLease.MARKER),
    )
    private var inputLease: DesktopInputLease? = null
    private val io = Executors.newSingleThreadExecutor()

    /** 既存の IO 処理と同じ Executor 上で共通キューの処理を実行する。 */
    private val ioDispatcher = io.asCoroutineDispatcher()
    private val cleanupTimer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "desktop-cleanup-retry").apply {
            isDaemon = true
        }
    }
    private val cleanupScheduled = AtomicBoolean(false)
    private var cleanupDeferredNotice = false

    @Volatile
    private var closing = false

    /** 終了待ちの間、画面操作を受け付けないための表示状態。 */
    var shutdownInProgress by mutableStateOf(false)
        private set

    /** 通常終了時に最後まで待つ、受付済みの出力設定の書込み。 */
    @Volatile
    private var lastSettingsWrite: CompletableFuture<Unit>? = null
    private val repository = DesktopProjectRepository(root, renderer, preferences) { action ->
        val cleaned = checkNotNull(inputLease) { "Input lease is unavailable" }.tryExclusive(action)
        if (cleaned) cleanupDeferredNotice = false else {
            if (!cleanupDeferredNotice) {
                cleanupDeferredNotice = true
                post { error = message(Res.string.cleanup_deferred) }
            }
            scheduleCleanupRetry()
        }
        cleaned
    }
    private var job: DesktopRender.Job? = null
    private val cancelRequested = AtomicBoolean(false)
    private var importControl: DesktopImportControl? = null
    var pendingDrop by mutableStateOf<PendingDesktopDrop?>(null)
        private set
    var importCopiedBytes by mutableStateOf<Long?>(null)
        private set
    var importGeneratingThumbnail by mutableStateOf(false)
        private set
    var importThumbnailProgress by mutableStateOf<Pair<Long, Long>?>(null)
        private set
    var importCancelling by mutableStateOf(false)
        private set
    val saving: Boolean get() = uiState.saveState.value is SaveState.Running
    val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }
    val loadFailed: Boolean get() = uiState.loadStatus == LoadStatus.FAILED
    var error by mutableStateOf<String?>(null)
        private set
    val saveFailed: Boolean get() = uiState.saveState.value is SaveState.Failed
    var saveMessage by mutableStateOf<String?>(null)
        private set
    var savedImageMessage by mutableStateOf<String?>(null)
        private set
    var savedImageActionMessage by mutableStateOf<String?>(null)
        private set
    val savedImage: Path?
        get() = (uiState.saveState.value as? SaveState.Succeeded)
            ?.output?.location?.let { Path.of(java.net.URI.create(it)) }
    var snapshot by mutableStateOf<DesktopRender.Snapshot?>(null)
        private set
    var saveLogSnapshot by mutableStateOf<DesktopRender.Snapshot?>(null)
        private set
    var temporaryWorkBytes by uiState::temporaryWorkBytes
        private set
    var previewImage by uiState::previewImage
        private set
    var previewLoading by uiState::previewLoading
        private set
    var previewError by uiState::previewError
        private set
    val canCancel: Boolean get() = job != null && snapshot?.exitCode == null

    private fun post(action: () -> Unit) = SwingUtilities.invokeLater { if (!closing) action() }

    fun beginImageSelection(): Boolean {
        return !closing && uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)
    }

    fun endImageSelection() {
        editor?.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 保存先ピッカーの表示中は別の操作を受け付けない。 */
    fun beginDestinationSelection(): Boolean = !closing && uiState.tryBeginBusy(BusyReason.PICKING_DESTINATION)

    /** 保存先ピッカーを閉じたとき、自分の予約だけを解除する。 */
    fun endDestinationSelection() {
        uiState.clearBusyReason(BusyReason.PICKING_DESTINATION)
    }

    /** 保存先選択を予約し、選択失敗時も通知して予約を解除する。 */
    fun chooseDestination(action: () -> Unit) {
        // Swingの保存先選択はモーダルで、プレビューのbusy予約を上書きしない。
        val duringPreview = !closing && uiState.busyReason == BusyReason.PREVIEW
        if (!duringPreview && !beginDestinationSelection()) return
        try {
            action()
        } catch (failure: Exception) {
            pickerFailed(failure, destination = true)
        } finally {
            if (!duringPreview) endDestinationSelection()
        }
    }

    /** ピッカーの起動失敗を記録し、操作できなかった理由を表示する。 */
    fun pickerFailed(failure: Throwable, destination: Boolean) {
        reportFailure(failure)
        val title = if (destination) Res.string.folder_picker_failed else Res.string.image_picker_failed
        error = message(Res.string.message_with_detail, message(title), failure.message ?: failure.toString())
    }

    private fun scheduleCleanupRetry() {
        if (closing || !cleanupScheduled.compareAndSet(false, true)) return
        try {
            cleanupTimer.schedule(
                {
                    cleanupScheduled.set(false)
                    if (!closing) try {
                        uiState.enqueue(QueueItemType.CLEANUP) {
                            try {
                                val warning = withContext(ioDispatcher) {
                                    repository.retryPendingCleanup()
                                    repository.takeCleanupWarning()
                                }
                                if (warning != null) error = warning
                            } catch (failure: Throwable) {
                                reportFailure(failure)
                                error = message(Res.string.cleanup_failed, root.toString(), failure.message.toString())
                            }
                        }
                    } catch (_: IllegalStateException) { /* queue is closing */
                    }
                },
                1, TimeUnit.SECONDS,
            )
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            cleanupScheduled.set(false)
        }
    }

    private fun recoverTemporaryWork() {
        recoverDesktopTemporaryWork(
            root,
            recoverRender = { directory ->
                val recovery = renderer.recoverWork(directory.toAbsolutePath()).await()
                if (recovery.exitCode != 0) throw IOException(recovery.log.ifBlank { "Renderer recovery failed" })
            },
            recoverPreview = { directory ->
                val recovery = renderer.recoverPreview(directory.toAbsolutePath()).await()
                if (recovery.exitCode != 0) throw IOException(recovery.log.ifBlank { "Preview recovery failed" })
            },
            inspectOutput = { directory ->
                val inspection = renderer.recoverOutputRecords(directory.toAbsolutePath()).await()
                if (inspection.exitCode != 0) throw IOException(
                    inspection.log.lineSequence().joinToString("\n") { it.removePrefix("[stderr] ") }
                        .trim().ifBlank { "Output record recovery or inspection failed" },
                )
            },
        )
    }

    fun inspectTemporaryWork(clear: Boolean) {
        val state = editor ?: return
        state.enqueueBusy(QueueItemType.CLEANUP, BusyReason.TEMPORARY_WORK) {
            var deferred = false
            try {
                val bytes = withContext(ioDispatcher) {
                    if (clear) {
                        runDesktopCleanupActions(
                            { recoverTemporaryWork() },
                            {
                                if (desktopImportTemporaryFiles(root).isNotEmpty()) deferred =
                                    !checkNotNull(inputLease).tryExclusive {
                                        deleteDesktopImportTemporaryFiles(root)
                                    }
                            },
                        )
                    }
                    desktopTemporaryWorkBytes(root)
                }
                temporaryWorkBytes = bytes
                if (deferred) error = message(Res.string.temporary_work_in_use)
            } catch (failure: Throwable) {
                reportFailure(failure)
                val failureMessage = message(Res.string.temporary_work_failed, failure.message ?: failure.toString())
                error =
                    if (deferred) "$failureMessage\n${message(Res.string.temporary_work_in_use)}" else failureMessage
            }
        }
    }

    fun load() {
        log.i("Startup: project load requested")
        uiState.beginLoading()
        uiState.enqueue(QueueItemType.LOAD) {
            try {
                val (table, warning) = withContext(ioDispatcher) {
                    var recovered: ProjectTable? = null
                    var inputRecoveryWarning: Throwable? = null
                    log.i("Startup: acquiring input lease and loading project")
                    if (inputLease == null) inputLease = DesktopInputLease.acquire(root) {
                        val loaded = repository.load()
                        inputRecoveryWarning = runCatching {
                            repository.recoverInterruptedImports(if (Files.exists(root.resolve("project.json"))) loaded else null)
                        }.exceptionOrNull()
                        recovered = loaded
                    }
                    val table = recovered ?: repository.load()
                    log.i("Startup: project loaded; recovering temporary work")
                    val warning = runCatching { recoverTemporaryWork() }.exceptionOrNull()
                    val warnings = listOfNotNull(
                        inputRecoveryWarning,
                        warning,
                        repository.takeCleanupWarning()?.let { IOException(it) },
                    )
                    table to warnings.takeIf { it.isNotEmpty() }?.let { failures ->
                        IOException(failures.joinToString("\n") { it.message ?: it.toString() })
                            .also { combined -> failures.forEach(combined::addSuppressed) }
                    }
                }
                uiState.completeLoading(table)
                log.i("Startup: project ready")
                if (warning != null) {
                    reportFailure(warning)
                    error = message(Res.string.recovery_failed, warning.message ?: warning.toString())
                }
            } catch (failure: Throwable) {
                log.w("Startup: project load failed")
                reportFailure(failure)
                uiState.failLoading()
            }
        }
    }

    fun dismissError() {
        error = null
    }

    fun dismissSaveMessage() {
        saveMessage = null
        if (saveFailed) uiState.setSaveState(SaveState.Idle)
    }

    /** 保存結果ダイアログを閉じる。保存済みファイル自体は維持する。 */
    fun dismissSavedImage() {
        savedImageMessage = null
        savedImageActionMessage = null
    }

    fun openSavedImage() {
        val path = savedImage ?: return
        io.execute {
            runCatching { openImage(path) }.onFailure { failure ->
                reportFailure(failure)
                post { error = message(Res.string.open_saved_image_failed, failure.message ?: failure.toString()) }
            }
        }
    }

    /** 保存ファイルをファイルリストとしてクリップボードに渡す。 */
    fun copySavedImage() {
        copySavedImageWith(copyImage, Res.string.saved_file_copied, Res.string.copy_saved_file_failed)
    }

    /** 保存ファイルの絶対パスを文字列としてクリップボードに渡す。 */
    fun copySavedImagePath() {
        copySavedImageWith(copyImagePath, Res.string.saved_file_path_copied, Res.string.copy_saved_file_path_failed)
    }

    /** クリップボード操作の結果を保存結果ダイアログに戻す。 */
    private fun copySavedImageWith(
        copy: (Path) -> Unit,
        successMessage: StringResource,
        failureMessage: StringResource,
    ) {
        val path = savedImage ?: return
        val dialogMessage = savedImageMessage
        savedImageActionMessage = null
        io.execute {
            runCatching { copy(path) }.fold(
                {
                    post {
                        if (dialogMessage != null && savedImageMessage == dialogMessage && savedImage == path) {
                            savedImageActionMessage = message(successMessage)
                        }
                    }
                },
                { failure ->
                    reportFailure(failure)
                    post {
                        error = message(failureMessage, failure.message ?: failure.toString())
                    }
                },
            )
        }
    }

    fun editOutputName(value: String) {
        val state = editor ?: return
        if (!state.snapshot.value.canEditOutputMetadata) return
        state.updateOutputName(value)
        if (value.isNotEmpty()) {
            persistOutputSettings(state.table.detached(), Res.string.save_name_failed)
        }
    }

    fun editOutputSettings(value: ProjectTable.OutputSettings) {
        val state = editor ?: return
        if (!state.snapshot.value.canChangeOutputSettings(value)) return
        state.updateOutputSettings(value)
        persistOutputSettings(state.table.detached(), Res.string.save_failed)
    }

    /** 出力設定を他の表操作と投入順に保存し、終了時に完了を待てるようにする。 */
    private fun persistOutputSettings(table: ProjectTable, failureTitle: StringResource) {
        val finished = CompletableFuture<Unit>()
        lastSettingsWrite = finished
        try {
            uiState.enqueue(QueueItemType.SETTINGS, onCompletion = { finished.complete(Unit) }) {
                try {
                    withContext(ioDispatcher) { repository.save(table) }
                } catch (failure: Throwable) {
                    reportFailure(failure)
                    error = message(Res.string.message_with_detail, message(failureTitle), failure.message.toString())
                }
            }
        } catch (failure: Throwable) {
            reportFailure(failure)
            finished.complete(Unit)
            throw failure
        }
    }

    fun importImage(path: Path, x: Int, y: Int) = startImport { control, callbacks ->
        Files.newInputStream(path).use { input ->
            repository.importAt(input, x, y, control = control,
                onBytesCopied = callbacks.onBytesCopied, onThumbnailProgress = callbacks.onThumbnailProgress,
                onCopyFinished = callbacks.onCopyFinished)
        }
    }

    /** ドロップ時は結合・上書き・拡張をコピー前に検証する。 */
    fun requestDrop(paths: List<Path>, x: Int, y: Int) {
        val state = editor ?: return
        if (state.isBusy || pendingDrop != null) return
        if (paths.size !in 1..1000) { rejectDrop(DropFailure.FILES_REQUIRED); return }
        pendingDrop = PendingDesktopDrop(paths.toList(), x, y, state.table.detached())
        dialogScope.launch {
            try {
                val columns = if (paths.size < 6) paths.size else contentRegistry.askDropColumns(paths.size) ?: return@launch
                chooseDropColumns(columns)
                if (pendingDrop?.requiresUnmergeConfirmation == true) {
                    if (!contentRegistry.dialogConfirm(Res.string.drop_unmerge_confirm)) return@launch
                    confirmDropUnmerge()
                }
                val count = pendingDrop?.plan?.overwrittenCount ?: return@launch
                if (count > 0 && !contentRegistry.dialogConfirm(Res.string.drop_overwrite_confirm, count.toString())) return@launch
                confirmDropReplacement()
            } finally {
                dismissDrop()
            }
        }
    }

    fun chooseDropColumns(columns: Int) {
        val pending = pendingDrop ?: return
        if (pending.plan != null) return
        try {
            val plan = pending.expected.prepareDropPlacement(pending.x, pending.y, pending.paths.size, columns)
            pendingDrop = pending.copy(plan = plan)
            if (plan.mergesToUnmerge.isEmpty() && plan.overwrittenCount == 0) confirmDropReplacement()
        } catch (failure: Exception) {
            pendingDrop = null
            error = message(Res.string.message_with_detail, message(Res.string.drop_destination_invalid), failure.message.orEmpty())
        }
    }

    fun dismissDrop() { pendingDrop = null }

    /** 解除を許可してから、解除後の画像の上書き確認へ進む。 */
    fun confirmDropUnmerge() {
        val pending = pendingDrop ?: return
        if (!pending.requiresUnmergeConfirmation) return
        val plan = pending.plan ?: return
        pendingDrop = pending.copy(mergeConfirmed = true)
        if (plan.overwrittenCount == 0) confirmDropReplacement()
    }

    fun confirmDropReplacement() {
        val pending = pendingDrop ?: return
        val plan = pending.plan ?: return
        if (pending.requiresUnmergeConfirmation) return
        pendingDrop = null
        startImport { control, callbacks ->
            repository.importDropped(pending.paths, plan, control,
                onBytesCopied = callbacks.onBytesCopied, onThumbnailProgress = callbacks.onThumbnailProgress,
                onCopyFinished = callbacks.onCopyFinished, onFileStarted = callbacks.onFileStarted)
        }
    }

    /** すべての取込みを既存の排他キュー・中止制御で実行する。 */
    private fun startImport(operation: (DesktopImportControl, ImportCallbacks) -> ProjectTable) {
        val state = editor ?: return
        if (state.isBusy) return
        snapshot = null
        val control = DesktopImportControl()
        importControl = control
        importCopiedBytes = 0L
        importGeneratingThumbnail = false
        importThumbnailProgress = null
        importCancelling = false
        val accepted = state.enqueueBusy(
            QueueItemType.IMPORT, BusyReason.IMPORTING_IMAGE,
            onDiscard = {
                importControl = null
                importCopiedBytes = null
                importGeneratingThumbnail = false
                importThumbnailProgress = null
                importCancelling = false
            },
        ) {
            try {
                val (table, warning) = withContext(ioDispatcher) {
                    var lastUpdate = 0L
                    val callbacks = ImportCallbacks(
                        onThumbnailProgress = { progress ->
                            post { if (importControl === control) importThumbnailProgress = progress.row to progress.total }
                        },
                        onCopyFinished = { count ->
                            post {
                                if (importControl === control) {
                                    importCopiedBytes = count
                                    importGeneratingThumbnail = true
                                }
                            }
                        },
                        onBytesCopied = { count ->
                            val now = System.nanoTime()
                            if (now - lastUpdate >= TimeUnit.MILLISECONDS.toNanos(100)) {
                                lastUpdate = now
                                post { if (importControl === control) importCopiedBytes = count }
                            }
                        },
                        onFileStarted = {
                            lastUpdate = 0L
                            post {
                                if (importControl === control) {
                                    importCopiedBytes = 0L
                                    importGeneratingThumbnail = false
                                    importThumbnailProgress = null
                                }
                            }
                        },
                    )
                    val result = operation(control, callbacks)
                    result to repository.takeCleanupWarning()
                }
                state.replaceTableWhileBusy(table, BusyReason.IMPORTING_IMAGE)
                if (warning != null) error = warning
            } catch (failure: Throwable) {
                reportFailure(failure)
                if (failure !is DesktopImportCancelledException) error = message(
                    Res.string.message_with_detail,
                    message(Res.string.image_load_failed),
                    failure.message.toString(),
                )
            } finally {
                importControl = null
                importCopiedBytes = null
                importGeneratingThumbnail = false
                importThumbnailProgress = null
                importCancelling = false
            }
        }
        if (!accepted) {
            importControl = null
            importCopiedBytes = null
            importGeneratingThumbnail = false
            importThumbnailProgress = null
            importCancelling = false
        }
    }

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
                val pending = withContext(ioDispatcher) {
                    Files.createDirectories(root)
                    val work = Files.createTempDirectory(root, ".archive-import-")
                    directory = work
                    val manifest = ArchiveIO.extract(path.toFile(), work.toFile())
                    PendingArchive(work.toString(), manifest, expected)
                }
                if (!closing) {
                    uiState.archive.update { it.copy(pending = pending) }
                    directory = null
                }
            } catch (failure: Throwable) {
                reportFailure(failure)
                error = message(
                    Res.string.message_with_detail,
                    message(Res.string.archive_failed),
                    failure.message.toString(),
                )
            } finally {
                directory?.toFile()?.deleteRecursively()
            }
        }
        val accepted = if (fromPicker) state.enqueueBusyFrom(
            QueueItemType.IMPORT,
            BusyReason.PICKING_IMAGE,
            BusyReason.IMPORTING_ARCHIVE,
            block = task,
        )
        else state.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE, block = task)
        if (fromPicker && !accepted) state.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 確認を取り消し、検証に使った一時ディレクトリを回収する。 */
    fun dismissArchive() {
        val pending = uiState.archive.value.pending ?: return
        uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        io.execute { Path.of(pending.directory).toFile().deleteRecursively() }
    }

    /** 破棄確認後にアーカイブを復元する。 */
    fun confirmArchive() {
        val state = editor ?: return
        val pending = uiState.archive.value.pending ?: return
        val accepted = state.enqueueBusy(
            QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE,
            onDiscard = { Path.of(pending.directory).toFile().deleteRecursively() },
        ) {
            try {
                val table = withContext(ioDispatcher) {
                    repository.restoreArchive(Path.of(pending.directory), pending.manifest, pending.expected) { empty ->
                        state.replaceTableWhileBusy(empty, BusyReason.IMPORTING_ARCHIVE)
                    }
                }
                state.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
            } catch (failure: Throwable) {
                reportFailure(failure)
                try {
                    val table = withContext(ioDispatcher) { repository.load() }
                    state.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
                } catch (loadFailure: Throwable) {
                    failure.addSuppressed(loadFailure)
                }
                error = message(
                    Res.string.message_with_detail,
                    message(Res.string.archive_failed),
                    failure.message.toString(),
                )
            } finally {
                withContext(NonCancellable + ioDispatcher) { Path.of(pending.directory).toFile().deleteRecursively() }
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
                val target = withContext(ioDispatcher) {
                    val pref = checkNotNull(preferences) { "Preferences are unavailable" }
                    val downloads = resolveDownloads()
                    require(Files.isDirectory(downloads)) { "Downloads directory does not exist: $downloads" }
                    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    val temp = Files.createTempFile(downloads, ".pictsumu-export-", ".tmp")
                    try {
                        Files.newOutputStream(temp).use { ArchiveIO.export(it, table, pref.archiveSettings()) }
                        var result: Path? = null
                        for (attempt in 0 until 100_000) {
                            val name = OutputName.candidate(
                                "PicTsumu-\${date}-\${time}",
                                now,
                                ".zip",
                            ) { Files.exists(downloads.resolve(it)) }
                            val candidate = downloads.resolve(name)
                            try {
                                Files.move(temp, candidate); result = candidate; break
                            } catch (_: java.nio.file.FileAlreadyExistsException) {
                            }
                        }
                        result ?: throw IOException("Cannot allocate archive name")
                    } finally {
                        Files.deleteIfExists(temp)
                    }
                }
                uiState.archive.update { it.copy(message = target.toString()) }
            } catch (failure: Throwable) {
                reportFailure(failure)
                error = message(
                    Res.string.message_with_detail,
                    message(Res.string.archive_failed),
                    failure.message.toString(),
                )
            }
        }
    }

    fun cancelImport() {
        if (importControl?.cancel() == true) importCancelling = true
    }

    fun rejectDrop(reason: DropFailure) {
        error = message(
            when (reason) {
                DropFailure.COPY_REQUIRED -> Res.string.drop_copy_required
                DropFailure.FILES_REQUIRED -> Res.string.drop_files_required
                DropFailure.TRANSFER_FAILED -> Res.string.drop_transfer_failed
            },
        )
    }

    /** 指定セルの画像を除去し、不要になった管理ファイルを回収する。 */
    fun removeImage(x: Int, y: Int) = editTable(Res.string.image_remove_failed, cleanup = true) {
        repository.removeAt(x, y)
    }

    /** 期待した表を前提に行または列を編集する。 */
    fun editGrid(operation: GridEdit, index: Int, expected: ProjectTable) = editTable(Res.string.grid_edit_failed) {
        repository.editGrid(operation, index, expected)
    }

    /** 指定セルの画像設定を更新する。 */
    fun updateCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable) =
        editTable(Res.string.cell_settings_failed) { repository.updateCellSettings(x, y, settings, expected) }

    /** 選択したセルの画像を除去する。 */
    fun removeSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable) =
        editTable(Res.string.image_remove_failed, cleanup = true) { repository.removeSelectedImages(points, expected) }

    /** 画像設定の既定値を更新し、必要なら既存画像へ適用する。 */
    fun updateCellDefaults(
        new: ProjectTable.ImageSettings,
        old: ProjectTable.ImageSettings,
        apply: Boolean,
        expected: ProjectTable,
    ) =
        editTable(Res.string.cell_settings_failed) { repository.updateCellDefaults(new, old, apply, expected) }

    /** 選択した画像設定の指定項目を変更する。 */
    fun patchCellSettings(points: Set<ProjectTable.Point>, patch: ImageSettingsPatch, expected: ProjectTable) =
        editTable(Res.string.cell_settings_failed) { repository.patchCellSettings(points, patch, expected) }

    /** 選択した画像設定を既定値へ戻す。 */
    fun resetCellSettings(
        points: Set<ProjectTable.Point>,
        defaults: ProjectTable.ImageSettings,
        expected: ProjectTable,
    ) =
        editTable(Res.string.cell_settings_failed) { repository.resetCellSettings(points, defaults, expected) }

    /** 表を空にし、不要になった管理ファイルを回収する。 */
    fun resetTable(expected: ProjectTable) = editTable(Res.string.reset_failed, cleanup = true) {
        repository.resetTable(expected)
    }

    /** 選択セルを指定位置へ移動し、上書きされた管理ファイルを回収する。 */
    fun moveCells(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable) =
        editTable(Res.string.move_failed, cleanup = true) { repository.moveCells(selected, target, expected) }

    /** 画像だけを交換し、セル設定を維持する。 */
    fun swapImages(selected: Set<ProjectTable.Point>, target: ProjectTable.Point, expected: ProjectTable) =
        editTable(Res.string.swap_failed) { repository.swapImages(selected, target, expected) }

    /** 選択範囲を結合し、不要になった管理ファイルを回収する。 */
    fun mergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable) =
        editTable(Res.string.merge_failed, cleanup = true) { repository.mergeCells(selected, expected) }

    /** 指定された結合セルを解除する。 */
    fun unmergeCell(x: Int, y: Int, expected: ProjectTable) =
        editTable(Res.string.merge_failed, cleanup = true) { repository.unmergeCell(x, y, expected) }

    /** 表の変更を共通キューで予約し、IO 実行後に結果を反映して予約を解除する。 */
    private fun editTable(failureTitle: StringResource, cleanup: Boolean = false, operation: () -> ProjectTable) {
        val state = editor ?: return
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            try {
                val (table, warning) = withContext(ioDispatcher) {
                    val table = operation()
                    table to if (cleanup) repository.takeCleanupWarning() else null
                }
                state.replaceTableWhileBusy(table, BusyReason.EDITING_TABLE)
                if (warning != null) error = warning
            } catch (failure: Throwable) {
                reportFailure(failure)
                error = message(Res.string.message_with_detail, message(failureTitle), failure.message.toString())
            }
        }
    }

    fun preview(width: Int, height: Int) {
        val state = editor ?: return
        if (state.isBusy || state.table.cells.isEmpty()) return
        val table = state.table.detached()
        val options = preferences?.layoutOptions() ?: LayoutOptions()
        val maxPixels = preferences?.previewMaxPixels?.value?.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
        state.enqueuePreview(
            table, width, height, options, maxPixels,
            onDiscard = {
                previewError = message(Res.string.operation_cancelled)
            },
        ) {
            try {
                previewImage = withContext(ioDispatcher) {
                    DesktopPreviewWork.create(root).use { work ->
                        val directory = work.directory
                        val output = directory.resolve("preview.webp")
                        val request = TableLayout.previewPlan(
                            table,
                            output.toAbsolutePath().toString(),
                            directory.toAbsolutePath().toString(),
                            width,
                            height,
                            options,
                            maxPixels,
                        ).toJson()
                        val result = renderer.startJson(
                            request, work.marker.toAbsolutePath(),
                            onProgress = { progress ->
                                state.reportPreviewProgress(progress.row, progress.total)
                            },
                        ).await()
                        if (result.exitCode != 0) throw IOException(result.log)
                        org.jetbrains.skia.Image.makeFromEncoded(Files.readAllBytes(output)).toComposeImageBitmap()
                    }
                }
            } catch (failure: Throwable) {
                reportFailure(failure)
                previewError = failure.message ?: failure.toString()
            }
        }
    }

    fun save(directory: Path) {
        val state = editor ?: return
        if (state.isBusy || state.table.cells.isEmpty() || state.outputName.isEmpty()) return
        val table = state.table.detached()
        val options = preferences?.layoutOptions() ?: LayoutOptions()
        cancelRequested.set(false)
        uiState.beginSave()
        uiState.setSaveState(SaveState.Running)
        saveMessage = null
        dismissSavedImage()
        snapshot = null
        saveLogSnapshot = null
        val accepted = state.enqueueBusy(
            QueueItemType.SAVE, BusyReason.SAVING,
            onDiscard = {
                uiState.finishSave()
                uiState.setSaveState(SaveState.Cancelled)
            },
        ) {
            var cancelled = false
            try {
                val output = withContext(ioDispatcher) {
                    if (cancelRequested.get()) throw CancellationException("Cancelled")
                    require(Files.isDirectory(directory)) { message(Res.string.output_folder_missing) }
                    Files.createDirectories(root)
                    val suffix = when (table.output.format) {
                        ProjectTable.OutputFormat.PNG -> ".png"
                        ProjectTable.OutputFormat.JPEG -> ".jpg"
                        ProjectTable.OutputFormat.WEBP -> ".webp"
                    }
                    val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    val name = OutputName.candidate(table.output.nameTemplate, time, suffix) {
                        Files.exists(directory.resolve(it))
                    }
                    val output = directory.resolve(name).toAbsolutePath()
                    val request =
                        TableLayout.plan(table, output.toString(), root.toAbsolutePath().toString(), options).toJson()
                    if (cancelRequested.get()) throw CancellationException("Cancelled")
                    val running = renderer.startJson(request, trackOutput = true)
                    if (cancelRequested.get()) running.cancel()
                    post { job = running; if (cancelRequested.get()) running.cancel(); watch(running) }
                    val final = running.await()
                    cancelled = final.exitCode == 4
                    post {
                        if (job === running) {
                            snapshot = final; saveLogSnapshot = final; updateSaveSnapshot(final)
                        }
                    }
                    if (final.exitCode != 0) throw IOException(if (cancelled) message(Res.string.operation_cancelled) else final.log)
                    output
                }
                uiState.setSaveState(
                    SaveState.Succeeded(
                        SavedOutput(
                            output.toUri().toString(),
                            output.fileName.toString(),
                            output.parent.toString(),
                        ),
                    ),
                )
                savedImageMessage = message(Res.string.save_succeeded, output.toString())
            } catch (failure: Throwable) {
                reportFailure(failure)
                if (failure is CancellationException) cancelled = true
                val database = failures
                if (!cancelled && database != null) {
                    try {
                        withContext(ioDispatcher) {
                            database.failures()
                                .insert(
                                    SaveFailure(
                                        timestampMillis = Clock.System.now().toEpochMilliseconds(),
                                        errorDetail = failure.stackTraceToString(),
                                    ),
                                )
                        }
                    } catch (recordFailure: Throwable) {
                        failure.addSuppressed(recordFailure)
                    }
                }
                uiState.setSaveState(
                    if (cancelled) SaveState.Cancelled else SaveState.Failed(
                        failure.message
                            ?: failure.toString(),
                    ),
                )
                saveMessage =
                    if (cancelled) message(Res.string.operation_cancelled) else message(
                        Res.string.message_with_detail,
                        message(Res.string.save_failed),
                        failure.message.toString(),
                    )
            } finally {
                job = null
                uiState.finishSave()
            }
        }
        if (!accepted) {
            uiState.finishSave()
            uiState.setSaveState(SaveState.Idle)
        }
    }

    private fun watch(running: DesktopRender.Job) {
        thread(name = "desktop-progress", isDaemon = true) {
            while (true) {
                val current = running.snapshot()
                post {
                    if (job === running) {
                        snapshot = current; saveLogSnapshot = current; updateSaveSnapshot(current)
                    }
                }
                if (current.exitCode != null) break
                Thread.sleep(100)
            }
        }
    }

    private fun updateSaveSnapshot(value: DesktopRender.Snapshot) {
        val progress = value.progress
        uiState.updateSaveSnapshot(
            progress?.row ?: 0, progress?.total ?: 0,
            (value.warnings.map { "${message(Res.string.warning_label)}: $it" } + value.log).joinToString("\n"),
        )
    }

    fun cancel() {
        if (saving) {
            cancelRequested.set(true); job?.cancel()
        }
    }

    fun close(after: () -> Unit) {
        if (closing) {
            log.d("Close request ignored: shutdown already in progress")
            return
        }
        closing = true
        dialogScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        shutdownInProgress = true
        log.i("Close requested: busy=${uiState.busyReason}, saving=$saving, importActive=${importControl != null}")
        if (saving) cancelRequested.set(true)
        cleanupTimer.shutdownNow()
        importControl?.cancel()
        log.i("Shutdown: cancellation requested")
        thread(name = "desktop-shutdown", isDaemon = true) {
            log.i("Shutdown: closing renderer")
            while (true) {
                try {
                    renderer.close()
                    break
                } catch (failure: Exception) {
                    log.w("Shutdown: renderer close failed; retrying")
                    reportFailure(failure)
                    SwingUtilities.invokeLater {
                        error = message(
                            Res.string.message_with_detail,
                            message(Res.string.waiting_for_processing),
                            failure.message.toString(),
                        )
                    }
                    Thread.sleep(1000)
                }
            }
            log.i("Shutdown: renderer closed; waiting for accepted settings writes")
            lastSettingsWrite?.let { pending ->
                while (true) {
                    try {
                        pending.get(5, TimeUnit.SECONDS)
                        break
                    } catch (_: TimeoutException) {
                        log.w("Shutdown: still waiting for settings write")
                    }
                }
            }
            log.i("Shutdown: settings writes complete; shutting down IO executor")
            io.shutdown()
            if (!io.awaitTermination(5, TimeUnit.SECONDS)) {
                log.w("Shutdown: IO executor did not terminate within 5s; interrupting remaining tasks")
                io.shutdownNow()
            }
            while (!io.awaitTermination(5, TimeUnit.SECONDS)) {
                log.w("Shutdown: still waiting for IO executor termination")
                SwingUtilities.invokeLater { error = message(Res.string.waiting_for_processing) }
            }
            log.i("Shutdown: IO executor terminated; cleaning pending archive")
            uiState.archive.value.pending?.directory?.let { Path.of(it).toFile().deleteRecursively() }
            uiState.archive.update { it.copy(pending = null) }
            log.i("Shutdown: releasing input lease")
            inputLease?.close()
            log.i("Shutdown: resources released; dispatching exitApplication")
            SwingUtilities.invokeLater {
                log.i("Shutdown: calling exitApplication on EDT")
                after()
                log.i("Shutdown: exitApplication callback returned")
            }
        }
    }
}
