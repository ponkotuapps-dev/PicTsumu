package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.cleanup_deferred
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.dialog_operation_failed
import dev.ponkotuapps.picTsumu.common.resources.folder_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.grid_edit_failed
import dev.ponkotuapps.picTsumu.common.resources.image_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.image_remove_failed
import dev.ponkotuapps.picTsumu.common.resources.merge_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.move_failed
import dev.ponkotuapps.picTsumu.common.resources.recovery_failed
import dev.ponkotuapps.picTsumu.common.resources.reset_failed
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_name_failed
import dev.ponkotuapps.picTsumu.common.resources.swap_failed
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_in_use
import dev.ponkotuapps.picTsumu.common.resources.waiting_for_processing
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.AppDialogCallbacks
import dev.ponkotuapps.picTsumu.common.ui.AppDialogState
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.AppOperationCallbacks
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.settings.DesktopAppearanceSettings
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.updateOutputName
import dev.ponkotuapps.picTsumu.common.ui.updateOutputSettings
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

private val CLEANUP_RETRY_MS = 1.seconds
private val SHUTDOWN_RETRY_MS = 1.seconds
private val SHUTDOWN_WAIT_SECONDS = 5.seconds

/** Desktop has no shared-image inbox; filename editing and preview are supported platform capabilities. */
private fun desktopInteractionState(editor: EditorSnapshot, pendingDrop: PendingDesktopDrop?) =
    AppInteractionState(
        canChooseImage = editor.loadStatus == LoadStatus.READY && !editor.isBusy && pendingDrop == null,
        sharedImagePending = false,
        // Common UI independently checks EditorSnapshot.canEditOutputMetadata.
        canEditOutputName = true,
        // Keep previews enabled while processing; their request waits until the editor is idle.
        previewEnabled = true,
    )

private fun verifyDesktopOutputFolder(src: String?): String? =
    src?.let { runCatching { Path.of(it) }.getOrNull()?.toString() }

internal fun message(resource: StringResource, vararg args: Any): String =
    runBlocking { getString(resource, *args) }

private val log = LogTag("DesktopController")

/** 画面に表示する操作失敗の例外をログと例外計測に送る。 */
internal fun reportFailure(failure: Throwable) {
    log.e(failure)
    runCatching { telemetry.e(failure) }
}

/** UI-thread state and one background queue for the single project and renderer. */
internal class DesktopController(
    private val root: Path,
    cli: Path,
    private val preferences: AppPref? = null,
    private val failures: FailureDatabase? = null,
    private val openImage: (Path) -> Unit = { path -> java.awt.Desktop.getDesktop().open(path.toFile()) },
    private val copyImage: (Path) -> Unit = { path -> copySavedFile(path) },
    private val copyImagePath: (Path) -> Unit = { path -> copySavedFilePath(path) },
    private val dispatchers: DispatcherProvider = SwingDispatcherProvider(),
) {
    private val lifecycleScope: CoroutineScope = createDialogScope(dispatchers.main)
    private val appPreferences = preferences ?: AppPref(PrefStoreMock())
    internal val uiState: PicTsumuUiState = PicTsumuUiState(
        queueScope = lifecycleScope,
        preferences = appPreferences,
    ).apply { beginLoading() }

    val filePicker by lazy { DesktopFilePicker(this, appPreferences, dispatchers) }

    val contentRegistry = dev.ponkotuapps.picTsumu.common.ui.ContentRegistry()
    val dialogScope = createDialogScope(lifecycleScope.coroutineContext + dispatchers.mainImmediate) {
        lifecycleScope.launch { if (!closing) error = message(Res.string.dialog_operation_failed) }
    }

    private val renderer = DesktopRender(
        cli,
        System.getProperty("os.name").startsWith("Windows"),
        root.toAbsolutePath().resolve(DesktopInputLease.MARKER),
        dispatchers,
    )
    private var inputLease: DesktopInputLease? = null
    private val ioActionsOwner = SupervisorJob(lifecycleScope.coroutineContext[Job])

    /** 独立したファイル操作は受付順に実行する。専用スレッドは作らない。 */
    private val ioActions = CoroutineScope(
        lifecycleScope.coroutineContext + ioActionsOwner + dispatchers.io.limitedParallelism(1),
    )
    private val cleanupScheduled = AtomicBoolean(false)
    private var cleanupDeferredNotice = false

    @Volatile
    private var closing = false

    /** 終了待ちの間、画面操作を受け付けないための表示状態。 */
    private val shutdownInProgressFlow = MutableStateFlow(false)
    var shutdownInProgress: Boolean
        get() = shutdownInProgressFlow.value
        private set(value) {
            shutdownInProgressFlow.value = value
        }

    /** 通常終了時に最後まで待つ、受付済みの出力設定の書込み。 */
    @Volatile
    private var lastSettingsWrite: CompletableDeferred<Unit>? = null
    private val repository = DesktopProjectRepository(
        root = root,
        renderer = renderer,
        preferences = preferences,
        cleanupGuard = { action ->
            val cleaned = checkNotNull(inputLease) { "Input lease is unavailable" }.tryExclusive(action)
            if (cleaned) {
                cleanupDeferredNotice = false
            } else {
                if (!cleanupDeferredNotice) {
                    cleanupDeferredNotice = true
                    // Repository's synchronous lock callback cannot suspend.
                    lifecycleScope.launch(dispatchers.main) {
                        if (!closing) error = message(Res.string.cleanup_deferred)
                    }
                }
                scheduleCleanupRetry()
            }
            cleaned
        },
    )
    val outputController = DesktopOutputController(
        root,
        uiState,
        renderer,
        preferences,
        failures,
        openImage,
        copyImage,
        copyImagePath,
        dispatchers,
        lifecycleScope,
        ioActions,
        isClosing = { closing },
        onError = { error = it },
    )
    val imageImportController = DesktopImageImportController(
        uiState,
        repository,
        dispatchers,
        lifecycleScope,
        dialogScope,
        contentRegistry,
        isClosing = { closing },
        onImportStarted = outputController::clearSnapshot,
        onError = { error = it },
    )
    val archiveController = DesktopArchiveController(
        root,
        uiState,
        repository,
        preferences,
        dispatchers,
        ioActions,
        isClosing = { closing },
        onError = { error = it },
    )
    val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }
    val loadFailed: Boolean get() = uiState.loadStatus == LoadStatus.FAILED
    private val errorFlow = MutableStateFlow<String?>(null)
    var error: String?
        get() = errorFlow.value
        private set(value) {
            errorFlow.value = value
        }
    var temporaryWorkBytes by uiState::temporaryWorkBytes
        private set

    /** The shared editor is the single source of truth for project and busy state. */
    val editorSnapshot = uiState.snapshot

    val loadStatus: StateFlow<LoadStatus> by lazy {
        editorSnapshot.map { it.loadStatus }.stateIn(
            scope = lifecycleScope,
            started = SharingStarted.Eagerly,
            initialValue = editorSnapshot.value.loadStatus,
        )
    }

    val interactionState: StateFlow<AppInteractionState> by lazy {
        combine(editorSnapshot, imageImportController.pendingDropFlow) { editor, pending ->
            desktopInteractionState(editor, pending)
        }
            .stateIn(
                lifecycleScope,
                SharingStarted.Eagerly,
                desktopInteractionState(editorSnapshot.value, imageImportController.pendingDrop),
            )
    }

    val dialogState: StateFlow<AppDialogState> by lazy {
        combine(errorFlow, outputController.saveMessageFlow) { error, message ->
            AppDialogState(
                errorMessage = error?.let { UiText.Literal(it) },
                saveMessage = message,
            )
        }.stateIn(
            scope = lifecycleScope,
            started = SharingStarted.Eagerly,
            initialValue = AppDialogState(
                errorMessage = error?.let { UiText.Literal(it) },
                saveMessage = outputController.saveMessage,
            ),
        )
    }

    val savedImagePresentation by lazy { outputController.savedImagePresentation }

    val imageImport by lazy { imageImportController.imageImport }

    val shutdownState: StateFlow<Boolean> = shutdownInProgressFlow.asStateFlow()

    /** Keep the normalized destination current even when the window is recomposed or absent. */
    val desktopOutputFolder: StateFlow<String?> by lazy {
        appPreferences.desktopOutputFolder.flow
            .map(::verifyDesktopOutputFolder)
            .stateIn(
                lifecycleScope,
                SharingStarted.Eagerly,
                verifyDesktopOutputFolder(appPreferences.desktopOutputFolder.value),
            )
    }

    val tableScreenCallbacks = TableScreenCallbacks(
        onChooseImage = filePicker::chooseImage,
        onRemoveImage = { x, y ->
            editTable(Res.string.image_remove_failed, cleanup = true) {
                removeAt(x, y)
            }
        },
        onRemoveSelectedImages = { points, expected ->
            editTable(Res.string.image_remove_failed, cleanup = true) {
                removeSelectedImages(points, expected)
            }
        },
        onResetTable = { expected ->
            editTable(Res.string.reset_failed, cleanup = true) {
                resetTable(expected)
            }
        },
        onCellSettings = { x, y, settings, expected ->
            editTable(Res.string.cell_settings_failed) {
                updateCellSettings(x, y, settings, expected)
            }
        },
        onResetCellSettings = { points, defaults, expected ->
            editTable(Res.string.cell_settings_failed) {
                resetCellSettings(points, defaults, expected)
            }
        },
        onUpdateCellDefaults = { new, old, apply, expected ->
            editTable(Res.string.cell_settings_failed) {
                updateCellDefaults(new, old, apply, expected)
            }
        },
        onPatchCellSettings = { points, patch, expected ->
            editTable(Res.string.cell_settings_failed) {
                patchCellSettings(points, patch, expected)
            }
        },
        onEditGrid = { operation, index, expected ->
            editTable(Res.string.grid_edit_failed) {
                editGrid(operation, index, expected)
            }
        },
        onMoveCells = { selected, target, expected ->
            editTable(Res.string.move_failed, cleanup = true) {
                moveCells(selected, target, expected)
            }
        },
        onSwapImages = { selected, target, expected ->
            editTable(Res.string.swap_failed) {
                swapImages(selected, target, expected)
            }
        },
        onMergeCells = { selected, expected ->
            editTable(Res.string.merge_failed, cleanup = true) {
                mergeCells(selected, expected)
            }
        },
        onUnmergeCell = { x, y, expected ->
            editTable(Res.string.merge_failed, cleanup = true) {
                unmergeCell(x, y, expected)
            }
        },
        onLoadThumbnail = ::loadThumbnail,
        onImageDropTarget = { x, y, color ->
            rememberImageDropTarget(
                x,
                y,
                color,
                imageImportController::requestDrop,
                imageImportController::rejectDrop,
            )
        },
    )

    val saveScreenCallbacks = SaveScreenCallbacks(
        onOutputNameChange = nameChange@{ value ->
            if (!uiState.snapshot.value.canEditOutputMetadata) return@nameChange
            uiState.updateOutputName(value)
            if (value.isNotEmpty()) {
                persistOutputSettings(
                    table = uiState.table.detached(),
                    failureTitle = Res.string.save_name_failed,
                )
            }
        },
        onOutputSettingsChange = settingsChange@{ value ->
            if (!uiState.snapshot.value.canChangeOutputSettings(value)) return@settingsChange
            uiState.updateOutputSettings(value)
            persistOutputSettings(
                table = uiState.table.detached(),
                failureTitle = Res.string.save_failed,
            )
        },
        onSave = { outputController.save(desktopOutputFolder.value) },
        onPreview = outputController::preview,
        onCheckSource = {
            Path.of(it).let { source ->
                Files.isRegularFile(source) && Files.isReadable(source)
            }
        },
        onWorkSpaceBytes = { Files.getFileStore(root).usableSpace },
        onChooseDesktopOutputDirectory = filePicker::chooseDestination,
        onDestinationSpaceBytes = { directory: String ->
            val path = Path.of(directory)
            require(Files.isDirectory(path) && Files.isWritable(path)) { "Output folder is not writable" }
            Files.getFileStore(path).usableSpace
        },
        onDestinationNameExists = { directory: String, name: String ->
            Files.exists(Path.of(directory).resolve(name))
        },
    )

    val settingsScreenCallbacks = SettingsScreenCallbacks(
        loadOssInfo = {
            listOf(
                "gradle-dependencies.json",
                "rust-dependencies.json",
                "native-dependencies.json",
            ).map { name ->
                requireNotNull(
                    Thread.currentThread().contextClassLoader.getResourceAsStream(name),
                ).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        },
        onRefreshTemporaryWork = { inspectTemporaryWork(false) },
        onClearTemporaryWork = { inspectTemporaryWork(true) },
        appearanceSettings = { enabled -> DesktopAppearanceSettings(appPreferences, enabled) },
    )

    val advancedScreenCallbacks = AdvancedScreenCallbacks(
        onExport = { archiveController.exportArchive(::desktopDownloadsDirectory) },
        onImport = filePicker::importArchive,
    )
    val appDialogCallbacks = AppDialogCallbacks(
        onDismissSaveMessage = outputController::dismissSaveMessage,
        onDismissSavedImage = outputController::dismissSavedImage,
        onDismissError = { error = null },
        onConfirmArchive = archiveController::confirmArchive,
        onDismissArchive = archiveController::dismissArchive,
        onDismissArchiveMessage = { uiState.archive.update { it.copy(message = null) } },
    )
    val appOperationCallbacks = AppOperationCallbacks(
        onCancelSave = outputController::cancel,
        onCancelImport = imageImportController::cancel,
    )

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
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Translate operation failures without abandoning queue ownership.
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
        dialogScope.launch {
            try {
                delay(CLEANUP_RETRY_MS)
                cleanupScheduled.set(false)
                if (!closing) {
                    try {
                        uiState.enqueue(QueueItemType.CLEANUP) {
                            try {
                                val warning = withContext(dispatchers.io) {
                                    repository.retryPendingCleanup()
                                    repository.takeCleanupWarning()
                                }
                                if (warning != null) error = warning
                            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                                reportFailure(failure)
                                error = message(Res.string.cleanup_failed, root.toString(), failure.message.toString())
                            }
                        }
                    } catch (_: IllegalStateException) {
                        /* queue is closing */
                    }
                }
            } finally {
                if (closing) cleanupScheduled.set(false)
            }
        }
    }

    private fun recoverTemporaryWork() {
        recoverDesktopTemporaryWork(
            root,
            recoverRender = { directory ->
                val recovery = renderer.recoverWork(directory.toAbsolutePath()).await()
                checkIo(recovery.exitCode == 0) { recovery.log.ifBlank { "Renderer recovery failed" } }
            },
            recoverPreview = { directory ->
                val recovery = renderer.recoverPreview(directory.toAbsolutePath()).await()
                checkIo(recovery.exitCode == 0) { recovery.log.ifBlank { "Preview recovery failed" } }
            },
            inspectOutput = { directory ->
                val inspection = renderer.recoverOutputRecords(directory.toAbsolutePath()).await()
                if (inspection.exitCode != 0) {
                    throw IOException(
                        inspection.log.lineSequence().joinToString("\n") { it.removePrefix("[stderr] ") }
                            .trim().ifBlank { "Output record recovery or inspection failed" },
                    )
                }
            },
        )
    }

    fun inspectTemporaryWork(clear: Boolean) {
        val state = editor ?: return
        state.enqueueBusy(QueueItemType.CLEANUP, BusyReason.TEMPORARY_WORK) {
            var deferred = false
            try {
                val bytes = withContext(dispatchers.io) {
                    if (clear) {
                        runDesktopCleanupActions(
                            listOf(
                                { recoverTemporaryWork() },
                                {
                                    if (desktopImportTemporaryFiles(root).isNotEmpty()) {
                                        deferred =
                                            !checkNotNull(inputLease).tryExclusive {
                                                deleteDesktopImportTemporaryFiles(root)
                                            }
                                    }
                                },
                            ),
                        )
                    }
                    desktopTemporaryWorkBytes(root)
                }
                temporaryWorkBytes = bytes
                if (deferred) error = message(Res.string.temporary_work_in_use)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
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
                val (table, warning) = withContext(dispatchers.io) {
                    var recovered: ProjectTable? = null
                    var inputRecoveryWarning: Throwable? = null
                    log.i("Startup: acquiring input lease and loading project")
                    if (inputLease == null) {
                        inputLease = DesktopInputLease.acquire(root) {
                            val loaded = repository.load()
                            inputRecoveryWarning = runCatching {
                                repository.recoverInterruptedImports(
                                    if (Files.exists(root.resolve("project.json"))) loaded else null,
                                )
                            }.exceptionOrNull()
                            recovered = loaded
                        }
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
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                log.w("Startup: project load failed")
                reportFailure(failure)
                uiState.failLoading()
            }
        }
    }

    /** 出力設定を他の表操作と投入順に保存し、終了時に完了を待てるようにする。 */
    internal fun persistOutputSettings(table: ProjectTable, failureTitle: StringResource) {
        val finished = CompletableDeferred<Unit>()
        lastSettingsWrite = finished
        try {
            uiState.enqueue(QueueItemType.SETTINGS, onCompletion = { finished.complete(Unit) }) {
                try {
                    withContext(dispatchers.io) { repository.save(table) }
                } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                    // Release the settings-write completion latch before propagating a queue submission failure.
                    reportFailure(failure)
                    error = message(Res.string.message_with_detail, message(failureTitle), failure.message.toString())
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            // Release the settings-write completion latch before propagating a queue submission failure.
            reportFailure(failure)
            finished.complete(Unit)
            throw failure
        }
    }

    /** 表の変更を共通キューで予約し、IO 実行後に結果を反映して予約を解除する。 */
    internal fun editTable(
        failureTitle: StringResource,
        cleanup: Boolean = false,
        operation: DesktopProjectRepository.() -> ProjectTable,
    ) {
        val state = editor ?: return
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            try {
                val (table, warning) = withContext(dispatchers.io) {
                    val table = repository.operation()
                    table to if (cleanup) repository.takeCleanupWarning() else null
                }
                state.replaceTableWhileBusy(table, BusyReason.EDITING_TABLE)
                if (warning != null) error = warning
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                // Translate operation failures without abandoning queue ownership.
                reportFailure(failure)
                error = message(Res.string.message_with_detail, message(failureTitle), failure.message.toString())
            }
        }
    }

    /** Close once and await all owned coroutine work, including on an unexpected UI exit. */
    @Suppress("RedundantSuspendModifier") // Detekt 1.x misses the suspending withContext and Job.join calls.
    suspend fun closeAndJoin() {
        withContext(dispatchers.main) { close {} }
        requireNotNull(lifecycleScope.coroutineContext[Job]).join()
    }

    fun close(after: () -> Unit) {
        if (closing) {
            log.d("Close request ignored: shutdown already in progress")
            return
        }
        closing = true
        dialogScope.cancel()
        shutdownInProgress = true
        log.i(
            "Close requested: busy=${uiState.busyReason}, saving=${outputController.saving}, " +
                "importActive=${imageImportController.active}",
        )
        outputController.cancelForShutdown()
        imageImportController.cancelForShutdown()
        log.i("Shutdown: cancellation requested")
        lifecycleScope.launch(dispatchers.io) {
            dialogScope.coroutineContext[Job]?.join()
            log.i("Shutdown: closing renderer")
            while (true) {
                try {
                    renderer.close()
                    break
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    // Translate operation failures without abandoning queue ownership.
                    log.w("Shutdown: renderer close failed; retrying")
                    reportFailure(failure)
                    withContext(dispatchers.main) {
                        error = message(
                            Res.string.message_with_detail,
                            message(Res.string.waiting_for_processing),
                            failure.message.toString(),
                        )
                    }
                    delay(SHUTDOWN_RETRY_MS)
                }
            }
            log.i("Shutdown: renderer closed; waiting for accepted settings writes")
            lastSettingsWrite?.let { pending ->
                while (withTimeoutOrNull(SHUTDOWN_WAIT_SECONDS) { pending.await() } == null) {
                    log.w("Shutdown: still waiting for settings write")
                }
            }
            log.i("Shutdown: settings writes complete; closing UI operation queue")
            uiState.closeQueue()
            log.i("Shutdown: UI operation queue closed; waiting for file actions")
            ioActionsOwner.complete()
            if (withTimeoutOrNull(SHUTDOWN_WAIT_SECONDS) { ioActionsOwner.join() } == null) {
                ioActionsOwner.cancel()
            }
            while (withTimeoutOrNull(SHUTDOWN_WAIT_SECONDS) { ioActionsOwner.join() } == null) {
                log.w("Shutdown: still waiting for file actions")
                withContext(dispatchers.main) { error = message(Res.string.waiting_for_processing) }
            }
            log.i("Shutdown: file actions completed; cleaning pending archive")
            archiveController.cleanPendingAfterShutdown()
            log.i("Shutdown: releasing input lease")
            inputLease?.close()
            log.i("Shutdown: resources released; dispatching exitApplication")
            withContext(dispatchers.main) {
                log.i("Shutdown: calling exitApplication on EDT")
                after()
                log.i("Shutdown: exitApplication callback returned")
            }
        }.invokeOnCompletion { lifecycleScope.cancel() }
    }
}
