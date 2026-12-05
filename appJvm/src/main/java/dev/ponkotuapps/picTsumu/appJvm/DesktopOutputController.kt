package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.RENDERER_CANCELLED
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_failed
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_path
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file_path_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image_failed
import dev.ponkotuapps.picTsumu.common.resources.operation_cancelled
import dev.ponkotuapps.picTsumu.common.resources.output_folder_missing
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.saved_file_copied
import dev.ponkotuapps.picTsumu.common.resources.saved_file_path_copied
import dev.ponkotuapps.picTsumu.common.resources.warning_label
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedImagePresentation
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.dialog.FullWidthTextButton
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private val SHUTDOWN_POLL_MS = 100.milliseconds

/** プレビュー・画像出力・保存結果と出力中断を管理する。 */
internal class DesktopOutputController(
    private val root: Path,
    private val uiState: PicTsumuUiState,
    private val renderer: DesktopRender,
    private val preferences: AppPref?,
    private val failures: FailureDatabase?,
    private val openImage: (Path) -> Unit,
    private val copyImage: (Path) -> Unit,
    private val copyImagePath: (Path) -> Unit,
    private val dispatchers: DispatcherProvider,
    private val lifecycleScope: CoroutineScope,
    private val ioActions: CoroutineScope,
    private val isClosing: () -> Boolean,
    private val onError: (String) -> Unit,
) {
    private val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }
    private var job: DesktopRender.Job? = null
    private val cancelRequested = AtomicBoolean(false)
    val saving: Boolean get() = uiState.saveState.value is SaveState.Running
    val saveFailed: Boolean get() = uiState.saveState.value is SaveState.Failed
    private val mutableSaveMessage = MutableStateFlow<String?>(null)
    val saveMessageFlow = mutableSaveMessage.asStateFlow()
    var saveMessage: String?
        get() = saveMessageFlow.value
        private set(value) {
            mutableSaveMessage.value = value
        }
    private val savedImageMessageFlow = MutableStateFlow<String?>(null)
    var savedImageMessage: String?
        get() = savedImageMessageFlow.value
        private set(value) {
            savedImageMessageFlow.value = value
        }
    private val savedImageActionMessageFlow = MutableStateFlow<String?>(null)
    var savedImageActionMessage: String?
        get() = savedImageActionMessageFlow.value
        private set(value) {
            savedImageActionMessageFlow.value = value
        }
    val savedImage: Path?
        get() = (uiState.saveState.value as? SaveState.Succeeded)
            ?.output?.location?.let { Path.of(java.net.URI.create(it)) }
    var snapshot by mutableStateOf<DesktopRender.Snapshot?>(null)
        private set
    var saveLogSnapshot by mutableStateOf<DesktopRender.Snapshot?>(null)
        private set
    var previewImage by uiState::previewImage
        private set
    var previewLoading by uiState::previewLoading
        private set
    var previewError by uiState::previewError
        private set
    val canCancel: Boolean get() = job != null && snapshot?.exitCode == null

    private val savedImageActions: @Composable ColumnScope.() -> Unit = {
        FullWidthTextButton(stringResource(Res.string.open_saved_image), ::openSavedImage)
        FullWidthTextButton(stringResource(Res.string.copy_saved_file), ::copySavedImage)
        FullWidthTextButton(stringResource(Res.string.copy_saved_file_path), ::copySavedImagePath)
    }

    private val emptySavedImageActions: @Composable ColumnScope.() -> Unit = {}

    val savedImagePresentation: StateFlow<SavedImagePresentation> by lazy {
        combine(
            savedImageMessageFlow,
            savedImageActionMessageFlow,
            uiState.saveState,
        ) { message, actionMessage, saveState ->
            SavedImagePresentation(
                message = message?.let { UiText.Literal(it) },
                actionMessage = actionMessage,
                actions = if (saveState is SaveState.Succeeded) savedImageActions else emptySavedImageActions,
            )
        }.stateIn(
            lifecycleScope,
            SharingStarted.Eagerly,
            SavedImagePresentation(
                message = savedImageMessage?.let { UiText.Literal(it) },
                actionMessage = savedImageActionMessage,
                actions = if (savedImage != null) savedImageActions else emptySavedImageActions,
            ),
        )
    }

    fun clearSnapshot() {
        snapshot = null
    }

    fun dismissSaveMessage() {
        saveMessage = null
        if (saveFailed) uiState.setSaveState(SaveState.Idle)
    }

    fun cancel() {
        if (saving) {
            cancelRequested.set(true)
            job?.cancel()
        }
    }

    fun cancelForShutdown() {
        if (saving) cancelRequested.set(true)
    }

    /** 保存結果ダイアログを閉じる。保存済みファイル自体は維持する。 */
    fun dismissSavedImage() {
        savedImageMessage = null
        savedImageActionMessage = null
    }

    fun openSavedImage() {
        val path = savedImage ?: return
        ioActions.launch {
            runCatching { runInterruptible { openImage(path) } }.onFailure { failure ->
                if (failure is CancellationException) throw failure
                reportFailure(failure)
                withContext(dispatchers.main) {
                    if (!isClosing()) {
                        onError(message(Res.string.open_saved_image_failed, failure.message ?: failure.toString()))
                    }
                }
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
        ioActions.launch {
            runCatching { runInterruptible { copy(path) } }.fold(
                {
                    withContext(dispatchers.main) {
                        if (!isClosing() && dialogMessage != null &&
                            savedImageMessage == dialogMessage && savedImage == path
                        ) {
                            savedImageActionMessage = message(successMessage)
                        }
                    }
                },
                { failure ->
                    if (failure is CancellationException) throw failure
                    reportFailure(failure)
                    withContext(dispatchers.main) {
                        if (!isClosing()) onError(message(failureMessage, failure.message ?: failure.toString()))
                    }
                },
            )
        }
    }

    fun preview(width: Int, height: Int) {
        val state = editor ?: return
        if (state.isBusy || state.table.cells.isEmpty()) return
        val table = state.table.detached()
        val options = preferences?.layoutOptions() ?: LayoutOptions()
        val maxPixels = preferences?.previewMaxPixels?.value?.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
        state.enqueuePreview(
            table,
            width,
            height,
            options,
            maxPixels,
            onDiscard = {
                previewError = message(Res.string.operation_cancelled)
            },
        ) {
            try {
                previewImage = withContext(dispatchers.io) {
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
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                previewError = failure.message ?: failure.toString()
            }
        }
    }

    fun save(directory: String?) {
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
            QueueItemType.SAVE,
            BusyReason.SAVING,
            onDiscard = {
                uiState.finishSave()
                uiState.setSaveState(SaveState.Cancelled)
            },
        ) {
            var cancelled = false
            try {
                val output = withContext(dispatchers.io) {
                    if (cancelRequested.get()) throw CancellationException("Cancelled")
                    val dirPath = Path.of(directory ?: error("can't convert path. $directory"))
                    require(Files.isDirectory(dirPath)) { message(Res.string.output_folder_missing) }
                    Files.createDirectories(root)
                    val suffix = when (table.output.format) {
                        ProjectTable.OutputFormat.PNG -> ".png"
                        ProjectTable.OutputFormat.JPEG -> ".jpg"
                        ProjectTable.OutputFormat.WEBP -> ".webp"
                    }
                    val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    val name = OutputName.candidate(table.output.nameTemplate, time, suffix) {
                        Files.exists(dirPath.resolve(it))
                    }
                    val output = dirPath.resolve(name).toAbsolutePath()
                    val request =
                        TableLayout.plan(table, output.toString(), root.toAbsolutePath().toString(), options).toJson()
                    if (cancelRequested.get()) throw CancellationException("Cancelled")
                    val running = renderer.startJson(request, trackOutput = true)
                    if (cancelRequested.get()) running.cancel()
                    withContext(dispatchers.main) {
                        if (!isClosing()) {
                            job = running
                            if (cancelRequested.get()) running.cancel()
                        }
                    }
                    val progressWatcher = launch(dispatchers.main) {
                        while (!isClosing() && job === running) {
                            val current = running.snapshot()
                            snapshot = current
                            saveLogSnapshot = current
                            updateSaveSnapshot(current)
                            if (current.exitCode != null) break
                            delay(SHUTDOWN_POLL_MS)
                        }
                    }
                    val final = try {
                        running.await()
                    } finally {
                        progressWatcher.cancelAndJoin()
                    }
                    cancelled = final.exitCode == RENDERER_CANCELLED
                    withContext(dispatchers.main) {
                        if (!isClosing() && job === running) {
                            snapshot = final
                            saveLogSnapshot = final
                            updateSaveSnapshot(final)
                        }
                    }
                    checkIo(final.exitCode == 0) {
                        if (cancelled) message(Res.string.operation_cancelled) else final.log
                    }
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
            } catch (failure: CancellationException) {
                publishSaveFailure(failure, cancelled = true)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Convert renderer and callback failures into the existing saved-output result and history.
                publishSaveFailure(failure, cancelled)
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

    /** Convert a save failure into the existing result/history; cancellation is not a failed output. */
    private suspend fun publishSaveFailure(failure: Throwable, cancelled: Boolean) {
        reportFailure(failure)
        val database = failures
        if (!cancelled && database != null) {
            try {
                withContext(dispatchers.io) {
                    database.failures()
                        .insert(
                            SaveFailure(
                                timestampMillis = Clock.System.now().toEpochMilliseconds(),
                                errorDetail = failure.stackTraceToString(),
                            ),
                        )
                }
            } catch (@Suppress("TooGenericExceptionCaught") recordFailure: Throwable) {
                // Failure history is secondary; do not replace the original rendering failure.
                failure.addSuppressed(recordFailure)
            }
        }
        uiState.setSaveState(
            if (cancelled) {
                SaveState.Cancelled
            } else {
                SaveState.Failed(
                    failure.message
                        ?: failure.toString(),
                )
            },
        )
        saveMessage =
            if (cancelled) {
                message(Res.string.operation_cancelled)
            } else {
                message(
                    Res.string.message_with_detail,
                    message(Res.string.save_failed),
                    failure.message.toString(),
                )
            }
    }

    private fun updateSaveSnapshot(value: DesktopRender.Snapshot) {
        val progress = value.progress
        uiState.updateSaveSnapshot(
            progress?.row ?: 0,
            progress?.total ?: 0,
            (value.warnings.map { "${message(Res.string.warning_label)}: $it" } + value.log).joinToString("\n"),
        )
    }
}
