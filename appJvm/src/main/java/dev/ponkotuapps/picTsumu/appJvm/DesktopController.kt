package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.HasPicTsumuController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cleanup_deferred
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.dialog_operation_failed
import dev.ponkotuapps.picTsumu.common.resources.folder_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.image_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.recovery_failed
import dev.ponkotuapps.picTsumu.common.resources.waiting_for_processing
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.awt.Desktop
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

private val CLEANUP_RETRY_MS = 1.seconds
private val SHUTDOWN_RETRY_MS = 1.seconds
private val SHUTDOWN_WAIT_SECONDS = 5.seconds

/** Desktop has no shared-image inbox; filename editing and preview are supported platform capabilities. */
internal fun message(resource: StringResource, vararg args: Any): String =
    runBlocking { getString(resource, *args) }

private val log = LogTag("DesktopController")

/** UI-thread state and one background queue for the single project and renderer. */
internal class DesktopController(
    private val root: Path,
    cli: Path,
    preferences: AppPref? = null,
    failures: FailureDatabase? = null,
    openImage: (Path) -> Unit = { path -> java.awt.Desktop.getDesktop().open(path.toFile()) },
    copyImage: (Path) -> Unit = { path -> copySavedFile(path) },
    copyImagePath: (Path) -> Unit = { path -> copySavedFilePath(path) },
    private val dispatchers: DispatcherProvider = SwingDispatcherProvider(),
) : HasPicTsumuController {
    private val lifecycleScope: CoroutineScope = createDialogScope(dispatchers.main)
    private val appPreferences = preferences ?: AppPref(PrefStoreMock())
    override val picTsumuController: PicTsumuController = PicTsumuController(
        uiState = PicTsumuUiState(
            queueScope = lifecycleScope,
            preferences = appPreferences,
        ).apply { beginLoading() },
        preferences = appPreferences,
        dispatchers = dispatchers,
        dialogContext = lifecycleScope.coroutineContext + dispatchers.mainImmediate,
        createTableController = {
            TableControllerJvm(it, this, repository, { closing }) { failure -> error = failure }
        },
        createSaveController = {
            SaveControllerJvm(
                it, this, repository, root, renderer, failures, openImage, copyImage, copyImagePath,
                lifecycleScope, ioActions, { closing }, { failure -> error = failure },
            )
        },
        createSettingsController = {
            SettingsControllerJvm(
                it,
                root,
                failureDatabase = { failures ?: koin.get<FailureDatabase>() },
                recoverTemporaryWork = ::recoverTemporaryWork,
                tryExclusive = { action -> checkNotNull(inputLease).tryExclusive(action) },
                onError = { failure -> error = failure },
            )
        },
        createAdvancedController = {
            AdvancedControllerJvm(
                it,
                this,
                repository,
                root,
                ioActions,
                isClosing = { closing },
                onError = { failure -> error = failure },
            )
        },
        createDialogController = {
            DialogControllerJvm(it, errorFlow, lifecycleScope) { error = null }
        },
        createOperationController = {
            OperationControllerJvm(it, lifecycleScope)
        },
        launchBrowser = {
            withContext(dispatchers.io) {
                Desktop.getDesktop().browse(URI(it))
            }
        },
    ) {
        lifecycleScope.launch { if (!closing) error = message(Res.string.dialog_operation_failed) }
    }
    internal val uiState: PicTsumuUiState get() = picTsumuController.uiState

    val filePicker by lazy { DesktopFilePicker(this, appPreferences, dispatchers) }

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
    val editor: PicTsumuUiState? get() = uiState.takeIf { it.loadStatus == LoadStatus.READY }
    val loadFailed: Boolean get() = uiState.loadStatus == LoadStatus.FAILED
    private val errorFlow = MutableStateFlow<String?>(null)
    var error: String?
        get() = errorFlow.value
        private set(value) {
            errorFlow.value = value
        }

    /** The shared editor is the single source of truth for project and busy state. */
    val editorSnapshot = uiState.snapshot

    val loadStatus: StateFlow<LoadStatus> by lazy {
        editorSnapshot.map { it.loadStatus }.stateIn(
            scope = lifecycleScope,
            started = SharingStarted.Eagerly,
            initialValue = editorSnapshot.value.loadStatus,
        )
    }

    val shutdownState: StateFlow<Boolean> = shutdownInProgressFlow.asStateFlow()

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
        picTsumuController.dialogScope.launch {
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

    /** 表編集のエラーと回収警告を Desktop の通知状態に反映する。 */
    internal fun publishTableError(value: String) {
        error = value
    }

    /** Close once and await all owned coroutine work, including on an unexpected UI exit. */
    suspend fun closeAndJoin() {
        withContext(dispatchers.main) {
            close {}
        }
        lifecycleScope.coroutineContext[Job]?.join()
    }

    fun close(after: () -> Unit) {
        if (closing) {
            log.d("Close request ignored: shutdown already in progress")
            return
        }
        closing = true
        picTsumuController.dialogScope.cancel()
        shutdownInProgress = true
        val saveController = picTsumuController.saveController as SaveControllerJvm
        val tableController = picTsumuController.tableController as TableControllerJvm
        log.i(
            "Close requested: busy=${uiState.busyReason}, saving=${saveController.saving}, " +
                "importActive=${tableController.active}",
        )
        saveController.cancelForShutdown()
        tableController.cancelForShutdown()
        log.i("Shutdown: cancellation requested")
        lifecycleScope.launch(dispatchers.io) {
            picTsumuController.dialogScope.coroutineContext[Job]?.join()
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
            picTsumuController.saveController.lastSettingsWrite?.let { pending ->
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
            picTsumuController.advancedController.cleanPendingAfterShutdown()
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
