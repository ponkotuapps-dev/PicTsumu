package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.drop_copy_required
import dev.ponkotuapps.picTsumu.common.resources.drop_destination_invalid
import dev.ponkotuapps.picTsumu.common.resources.drop_files_required
import dev.ponkotuapps.picTsumu.common.resources.drop_transfer_failed
import dev.ponkotuapps.picTsumu.common.resources.image_load_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.dialog.confirmImagePlacement
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private const val IMPORT_PROGRESS_INTERVAL_MS = 100L

/** 取り込み前の折返し・上書き確認。表スナップショットを保持する。 */
internal data class PendingDesktopDrop(
    val paths: List<Path>,
    val x: Int,
    val y: Int,
    val expected: ProjectTable,
)

/** 画像コピーとサムネイル生成の通知を一つの取込みジョブで共有する。 */
private data class ImportCallbacks(
    val onBytesCopied: (Long) -> Unit,
    val onThumbnailProgress: (DesktopRender.Progress) -> Unit,
    val onCopyFinished: (Long) -> Unit,
    val onFileStarted: () -> Unit,
    val onImagePrepared: () -> Unit,
)

/** Desktop の画像選択・ドロップ・表編集・取込みジョブ。 */
internal class TableControllerJvm(
    picTsumuController: PicTsumuController,
    private val owner: DesktopController,
    private val repository: DesktopProjectRepository,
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
    private val mutableImageImport = MutableStateFlow(ImageImportProgress())
    val imageImport: StateFlow<ImageImportProgress> = mutableImageImport.asStateFlow()
    val active get() = importControl != null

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
        if (importControl?.cancel() == true) mutableImageImport.value = imageImport.value.copy(cancelEnabled = false)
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
        if (paths.isEmpty()) {
            rejectDrop(DropFailure.FILES_REQUIRED)
            return
        }
        val pending = PendingDesktopDrop(paths.toList(), x, y, state.table.detached())
        pendingDrop = pending
        dialogScope.launch {
            try {
                val plan = contentRegistry.confirmImagePlacement(
                    pending.expected,
                    pending.x,
                    pending.y,
                    pending.paths.size,
                ) ?: return@launch
                if (pendingDrop !== pending) return@launch
                pendingDrop = null
                startImport(totalImages = pending.paths.size) { control, callbacks ->
                    repository.importDropped(
                        pending.paths,
                        plan,
                        control,
                        onBytesCopied = callbacks.onBytesCopied,
                        onThumbnailProgress = callbacks.onThumbnailProgress,
                        onCopyFinished = callbacks.onCopyFinished,
                        onFileStarted = callbacks.onFileStarted,
                        onImagePrepared = callbacks.onImagePrepared,
                    )
                }
            } catch (failure: IllegalArgumentException) {
                onError(
                    message(
                        Res.string.message_with_detail,
                        message(Res.string.drop_destination_invalid),
                        failure.message.orEmpty(),
                    ),
                )
            } finally {
                if (pendingDrop === pending) dismissDrop()
            }
        }
    }

    fun dismissDrop() {
        pendingDrop = null
    }

    /** すべての取込みを既存の排他キュー・中止制御で実行する。 */
    private fun startImport(
        totalImages: Int = 1,
        operation: (DesktopImportControl, ImportCallbacks) -> ProjectTable,
    ) {
        val state = editor ?: return
        if (state.isBusy) return
        (picTsumuController.saveController as SaveControllerJvm).clearSnapshot()
        val control = DesktopImportControl()
        importControl = control
        mutableImageImport.value = ImageImportProgress(
            copiedBytes = 0L,
            cancelEnabled = true,
            totalImages = totalImages,
        )
        val accepted = state.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_IMAGE,
            onDiscard = {
                clearImport()
            },
        ) {
            try {
                val (table, warning) = withContext(dispatchers.io) {
                    var lastUpdate = 0L
                    val callbacks = ImportCallbacks(
                        onThumbnailProgress = { progress ->
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
                                    mutableImageImport.value = imageImport.value.thumbnailRows(
                                        progress.row,
                                        progress.total,
                                    )
                                }
                            }
                        },
                        onCopyFinished = { count ->
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
                                    mutableImageImport.value = imageImport.value.thumbnailStarted(count)
                                }
                            }
                        },
                        onBytesCopied = { count ->
                            val now = System.nanoTime()
                            if (now - lastUpdate >= TimeUnit.MILLISECONDS.toNanos(IMPORT_PROGRESS_INTERVAL_MS)) {
                                lastUpdate = now
                                launch(dispatchers.main) {
                                    if (!isClosing() && importControl === control) {
                                        mutableImageImport.value = imageImport.value.copied(count)
                                    }
                                }
                            }
                        },
                        onFileStarted = { lastUpdate = 0L },
                        onImagePrepared = {
                            launch(dispatchers.main) {
                                if (!isClosing() && importControl === control) {
                                    mutableImageImport.value = imageImport.value.imagePrepared()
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
                clearImport()
            }
        }
        if (!accepted) {
            clearImport()
        }
    }

    private fun clearImport() {
        importControl = null
        mutableImageImport.value = ImageImportProgress()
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
