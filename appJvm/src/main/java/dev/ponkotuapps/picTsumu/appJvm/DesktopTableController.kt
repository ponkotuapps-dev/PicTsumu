package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.prepareDropPlacement
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.drop_copy_required
import dev.ponkotuapps.picTsumu.common.resources.drop_destination_invalid
import dev.ponkotuapps.picTsumu.common.resources.drop_files_required
import dev.ponkotuapps.picTsumu.common.resources.drop_overwrite_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_transfer_failed
import dev.ponkotuapps.picTsumu.common.resources.drop_unmerge_confirm
import dev.ponkotuapps.picTsumu.common.resources.image_load_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.dialog.askDropColumns
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private const val BATCH_WRAP_THRESHOLD = 6
private const val IMPORT_PROGRESS_INTERVAL_MS = 100L

/** 取り込み前の折返し・上書き確認。表スナップショットを保持する。 */
internal data class PendingDesktopDrop(
    val paths: List<Path>,
    val x: Int,
    val y: Int,
    val expected: ProjectTable,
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

/** Desktop の画像選択・ドロップ・表編集・取込みジョブ。 */
internal class DesktopTableController(
    picTsumuController: PicTsumuController,
    private val owner: DesktopController,
    private val repository: DesktopProjectRepository,
    private val lifecycleScope: CoroutineScope,
    private val isClosing: () -> Boolean,
    private val onError: (String) -> Unit,
) : TableController(picTsumuController) {
    private val uiState get() = picTsumuController.uiState
    private val dispatchers get() = picTsumuController.dispatchers
    private val dialogScope get() = picTsumuController.dialogScope
    private val contentRegistry get() = picTsumuController.contentRegistry
    private val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }
    private var importControl: DesktopImportControl? = null
    private val mutablePendingDrop = MutableStateFlow<PendingDesktopDrop?>(null)
    val pendingDropFlow = mutablePendingDrop.asStateFlow()
    var pendingDrop: PendingDesktopDrop?
        get() = pendingDropFlow.value
        private set(value) {
            mutablePendingDrop.value = value
        }
    private val importCopiedBytesFlow = MutableStateFlow<Long?>(null)
    var importCopiedBytes: Long?
        get() = importCopiedBytesFlow.value
        private set(value) {
            importCopiedBytesFlow.value = value
        }
    private val importGeneratingThumbnailFlow = MutableStateFlow(false)
    var importGeneratingThumbnail: Boolean
        get() = importGeneratingThumbnailFlow.value
        private set(value) {
            importGeneratingThumbnailFlow.value = value
        }
    private val importThumbnailProgressFlow = MutableStateFlow<Pair<Long, Long>?>(null)
    var importThumbnailProgress: Pair<Long, Long>?
        get() = importThumbnailProgressFlow.value
        private set(value) {
            importThumbnailProgressFlow.value = value
        }
    private val importCancellingFlow = MutableStateFlow(false)
    var importCancelling: Boolean
        get() = importCancellingFlow.value
        private set(value) {
            importCancellingFlow.value = value
        }
    val active get() = importControl != null

    val imageImport: StateFlow<ImageImportProgress> by lazy {
        combine(
            importCopiedBytesFlow,
            importGeneratingThumbnailFlow,
            importThumbnailProgressFlow,
            importCancellingFlow,
        ) { copied, generating, progress, cancelling ->
            ImageImportProgress(copied, generating, progress, copied != null && !cancelling)
        }.stateIn(
            lifecycleScope,
            SharingStarted.Eagerly,
            ImageImportProgress(
                copiedBytes = importCopiedBytes,
                generatingThumbnail = importGeneratingThumbnail,
                thumbnailProgress = importThumbnailProgress,
                cancelEnabled = importCopiedBytes != null && !importCancelling,
            ),
        )
    }

    override fun onChooseImage(x: Int, y: Int) {
        owner.filePicker.chooseImage(x, y)
    }

    override fun onLoadThumbnail(imageFile: String): ImageBitmap? = loadThumbnail(imageFile)

    @Composable
    override fun onImageDropTarget(x: Int, y: Int, color: Color): Modifier =
        rememberImageDropTarget(
            x,
            y,
            color,
            ::requestDrop,
            ::rejectDrop,
        )

    override fun editStoredTable(
        cleanup: Boolean,
        saveUnchanged: Boolean,
        transform: ProjectTable.() -> ProjectTable,
    ): ProjectTable = repository.editStoredTable(cleanup, saveUnchanged, transform)

    override suspend fun reportCleanupWarnings(succeeded: Boolean) {
        if (!succeeded) return
        withContext(
            picTsumuController.dispatchers.io
        ) { repository.takeCleanupWarning() }?.let(owner::publishTableError)
    }

    fun cancel() {
        if (importControl?.cancel() == true) importCancelling = true
    }

    fun cancelForShutdown() {
        importControl?.cancel()
    }

    fun importImage(path: Path, x: Int, y: Int) = startImport { control, callbacks ->
        Files.newInputStream(path).use { input ->
            repository.importAt(
                input,
                x,
                y,
                control = control,
                onBytesCopied = callbacks.onBytesCopied,
                onThumbnailProgress = callbacks.onThumbnailProgress,
                onCopyFinished = callbacks.onCopyFinished,
            )
        }
    }

    /** ドロップ時は結合・上書き・拡張をコピー前に検証する。 */
    fun requestDrop(paths: List<Path>, x: Int, y: Int) {
        val state = editor ?: return
        if (state.isBusy || pendingDrop != null) return
        if (paths.size !in 1..ProjectTable.MAX_IMAGE_COUNT) {
            rejectDrop(DropFailure.FILES_REQUIRED)
            return
        }
        pendingDrop = PendingDesktopDrop(paths.toList(), x, y, state.table.detached())
        dialogScope.launch {
            try {
                val columns = if (paths.size < BATCH_WRAP_THRESHOLD) {
                    paths.size
                } else {
                    contentRegistry.askDropColumns(paths.size)
                        ?: return@launch
                }
                chooseDropColumns(columns)
                if (pendingDrop?.requiresUnmergeConfirmation == true) {
                    if (!contentRegistry.dialogConfirm(Res.string.drop_unmerge_confirm)) return@launch
                    confirmDropUnmerge()
                }
                val count = pendingDrop?.plan?.overwrittenCount ?: return@launch
                if (count > 0 && !contentRegistry.dialogConfirm(
                        Res.string.drop_overwrite_confirm,
                        count.toString(),
                    )
                ) {
                    return@launch
                }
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
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Translate operation failures without abandoning queue ownership.
            pendingDrop = null
            onError(
                message(
                    Res.string.message_with_detail,
                    message(Res.string.drop_destination_invalid),
                    failure.message.orEmpty(),
                ),
            )
        }
    }

    fun dismissDrop() {
        pendingDrop = null
    }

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
            repository.importDropped(
                pending.paths,
                plan,
                control,
                onBytesCopied = callbacks.onBytesCopied,
                onThumbnailProgress = callbacks.onThumbnailProgress,
                onCopyFinished = callbacks.onCopyFinished,
                onFileStarted = callbacks.onFileStarted,
            )
        }
    }

    /** すべての取込みを既存の排他キュー・中止制御で実行する。 */
    private fun startImport(operation: (DesktopImportControl, ImportCallbacks) -> ProjectTable) {
        val state = editor ?: return
        if (state.isBusy) return
        (picTsumuController.saveController as DesktopSaveController).clearSnapshot()
        val control = DesktopImportControl()
        importControl = control
        importCopiedBytes = 0L
        importGeneratingThumbnail = false
        importThumbnailProgress = null
        importCancelling = false
        val accepted = state.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_IMAGE,
            onDiscard = {
                importControl = null
                importCopiedBytes = null
                importGeneratingThumbnail = false
                importThumbnailProgress = null
                importCancelling = false
            },
        ) {
            try {
                val (table, warning) = withContext(dispatchers.io) {
                    var lastUpdate = 0L
                    val callbacks = ImportCallbacks(
                        onThumbnailProgress = { progress ->
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
                                    importThumbnailProgress =
                                        progress.row to progress.total
                                }
                            }
                        },
                        onCopyFinished = { count ->
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
                                    importCopiedBytes = count
                                    importGeneratingThumbnail = true
                                }
                            }
                        },
                        onBytesCopied = { count ->
                            val now = System.nanoTime()
                            if (now - lastUpdate >= TimeUnit.MILLISECONDS.toNanos(IMPORT_PROGRESS_INTERVAL_MS)) {
                                lastUpdate = now
                                launch(dispatchers.main) {
                                    if (!isClosing() && importControl === control) importCopiedBytes = count
                                }
                            }
                        },
                        onFileStarted = {
                            lastUpdate = 0L
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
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
                if (warning != null) onError(warning)
            } catch (cancelled: DesktopImportCancelledException) {
                reportFailure(cancelled)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                onError(
                    message(
                        Res.string.message_with_detail,
                        message(Res.string.image_load_failed),
                        failure.message.toString(),
                    ),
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

    fun rejectDrop(reason: DropFailure) {
        onError(
            message(
                when (reason) {
                    DropFailure.COPY_REQUIRED -> Res.string.drop_copy_required
                    DropFailure.FILES_REQUIRED -> Res.string.drop_files_required
                    DropFailure.TRANSFER_FAILED -> Res.string.drop_transfer_failed
                },
            ),
        )
    }
}
