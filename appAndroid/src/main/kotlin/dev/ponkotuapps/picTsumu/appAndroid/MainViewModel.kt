package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.appAndroid.util.toUriOrNull
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException


/**
 * Android の画面操作とプロセス共通の編集状態を接続する。
 *
 * @property uiState Activity 再生成後も保持される編集・処理状態。
 * @property application 画像 URI の解決とキャッシュ領域に使う Application。
 * @property projectRoot 表と管理画像を保存するアプリ内ディレクトリ。
 * @property appPref レイアウトと画像取込みの設定。
 */
internal class MainViewModel(
    val uiState: PicTsumuUiState,
    private val application: Application,
    private val projectRoot: File,
    private val appPref: AppPref,
) : ViewModel() {

    companion object {
        // 状態の保存と復元に使う
        private const val PICK_X = "pick_x"
        private const val PICK_Y = "pick_y"
        private const val PICKED_URI = "picked_uri"
        private const val PICKED_X = "picked_x"
        private const val PICKED_Y = "picked_y"
        private const val IMPORT_ERROR = "import_error"
        private const val SHARED_IMAGE = "shared_image"
        private const val DEFERRED_SHARE_ERROR = "deferred_share_error"
        private const val OPEN_FAILURE_HISTORY = "open_failure_history"

        /** 画面操作の失敗を記録するログタグ */
        private val log = LogTag("MainViewModel")

        /** Accessed only by the shared serial queue. */
        private val recoveredDirectories = mutableSetOf<String>()
        private const val MAX_IMPORT_BYTES = 2L * 1024 * 1024 * 1024
    }

    val contentRegistry = dev.ponkotuapps.picTsumu.common.ui.ContentRegistry()
    val dialogScope = createDialogScope(viewModelScope.coroutineContext) {
        uiState.operationError = OperationError.DIALOG
    }

    /** アプリ内の表・管理画像・サムネイルを読み書きする */
    internal val repository = AndroidProjectRepository(projectRoot, appPref)

    /** Android Activity 固有の状態 */
    internal val activityState = MutableStateFlow(MainActivityState())

    /** プレビューと一時作業に使うアプリのキャッシュ領域。 */
    private val cacheDir get() = application.cacheDir

    /** 有効な出力名または保存先に未保存の変更があるかどうか。 */
    private var outputSettingsDirty = false

    /** 画像ピッカー結果を配置する予定のセル座標。 */
    var pendingPlacement: Pair<Int, Int>? = null

    /** ロード完了前に届いた画像 URI と配置先。 */
    var pendingPickedImage: Triple<Uri, Int, Int>?
        get() = activityState.value.pendingPickedImage
        set(value) { activityState.update { it.copy(pendingPickedImage = value) } }

    /** 同じ ViewModel の画面再生成で古い保留状態を再復元しない。 */
    private var savedStateRestored = false

    /** 保存に失敗した出力設定があれば最後に再試行する。 */
    override fun onCleared() {
        contentRegistry.cancelAll()
        savePendingOutputSettings()
        super.onCleared()
    }

    /**
     * ActivityのonSaveStateから呼ばれる
     */
    fun saveState(outState: Bundle) {
        // activityState
        outState.putBoolean(OPEN_FAILURE_HISTORY, activityState.value.openFailureHistory)
        activityState.value.deferredShareError?.let { outState.putString(DEFERRED_SHARE_ERROR, it.name) }
        activityState.value.pendingSharedImage?.let { outState.putString(SHARED_IMAGE, it.toString()) }

        // uiState
        outState.putString(IMPORT_ERROR, uiState.operationError?.name)
        // viewModel props
        pendingPlacement?.let { (x, y) ->
            outState.putInt(PICK_X, x)
            outState.putInt(PICK_Y, y)
        }
        pendingPickedImage?.let { (uri, x, y) ->
            outState.putString(PICKED_URI, uri.toString())
            outState.putInt(PICKED_X, x)
            outState.putInt(PICKED_Y, y)
        }
    }

    /**
     * ActivityのonCreateから呼ばれる
     */
    fun loadOrRestore(savedInstanceState: Bundle?) {
        if (savedInstanceState != null && !savedStateRestored) {

            if (uiState.operationError == null) {
                uiState.operationError = savedInstanceState.getString(IMPORT_ERROR)
                    ?.let { value -> OperationError.entries.firstOrNull { it.name == value } }
            }
            activityState.update { old->
                old.copy(
                    deferredShareError = savedInstanceState.getString(DEFERRED_SHARE_ERROR)
                        ?.let { value -> OperationError.entries.firstOrNull { it.name == value } },
                    pendingSharedImage = savedInstanceState.getString(SHARED_IMAGE)?.toUriOrNull(),
                    openFailureHistory = savedInstanceState.getBoolean(
                        OPEN_FAILURE_HISTORY,
                        old.openFailureHistory,
                    ),
                )
            }
            if (savedInstanceState.containsKey(PICK_X) && savedInstanceState.containsKey(PICK_Y)) {
                pendingPlacement = savedInstanceState.getInt(PICK_X) to savedInstanceState.getInt(PICK_Y)
            }
            if (savedInstanceState.containsKey(PICKED_X) && savedInstanceState.containsKey(PICKED_Y)) {
                savedInstanceState.getString(PICKED_URI)?.toUriOrNull()?.let { uri ->
                    pendingPickedImage = Triple(uri, savedInstanceState.getInt(PICKED_X), savedInstanceState.getInt(PICKED_Y))
                }
            }
        }
        savedStateRestored = true
        // ロードを試みる
        load()
    }

    /** 操作の例外をログと例外計測に渡す。 */
    private fun recordEx(ex: Throwable, message: String? = null) {
        log.e(ex, message)
        runCatching { telemetry.e(ex) }
    }

    /** 同じプロジェクトを再読込みせず、初回だけ表の読込みと中断作業の回収をキューに投入する。 */
    fun load() {
        val projectKey = projectRoot.absolutePath
        uiState.enqueueLoad(projectKey) {
            uiState.beginLoading()
            try {
                val table = withContext(dispatcherProvider.io) {
                    val table = repository.load()
                    val root = projectRoot
                    val directory = root.canonicalPath
                    val hasCommittedProject =
                        File(root, "project.json").exists() || File(root, "project.json.bak").exists()
                    // A recreated Activity shares this queue with any earlier import. Do not
                    // run recovery again in this process, or while a save still owns inputs.
                    synchronized(AndroidSaveJob) {
                        if (directory !in recoveredDirectories &&
                            AndroidSaveJob.state.value !is SaveState.Running &&
                            AndroidSaveJob.permissionRequest.value == null
                        ) {
                            repository.recoverInterruptedImports(if (hasCommittedProject) table else null)
                            repository.recoverInterruptedWork(cacheDir)
                            repository.recoverThumbnailWork()
                            recoveredDirectories.add(directory)
                        }
                    }
                    table
                }
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                uiState.completeInitialLoad(projectKey, table)
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.failInitialLoad(projectKey)
            }
        }
    }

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
            } catch (ex: Throwable) {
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
                    val source = application.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open archive")
                    source.use { input -> zip.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var count = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) throw IOException("Archive read made no progress")
                            count += n
                            if (count > 65L * 1024 * 1024 * 1024) throw IOException("Archive is too large")
                            output.write(buffer, 0, n)
                        }
                    } }
                    val data = File(root, "data")
                    check(data.mkdir()) { "Cannot create archive work directory" }
                    val manifest = ArchiveIO.extract(zip, data)
                    PendingArchive(root.absolutePath, manifest, expected)
                }
                uiState.archive.update { it.copy(pending = pending) }
                work = null
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.archive.update { it.copy(error = ex.message ?: ex.toString()) }
            } finally {
                withContext(NonCancellable + dispatcherProvider.io) { work?.deleteRecursively() }
            }
        }
        val accepted = if (fromPicker) uiState.enqueueBusyFrom(QueueItemType.IMPORT, BusyReason.PICKING_IMAGE, BusyReason.IMPORTING_ARCHIVE, block = task)
            else uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE, block = task)
        if (fromPicker && !accepted) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** 確認を取り消して一時領域を削除する。 */
    fun dismissArchive() {
        val pending = uiState.archive.value.pending ?: return
        uiState.archive.update { if (it.pending == pending) it.copy(pending = null) else it }
        uiState.enqueue(QueueItemType.OTHER) { withContext(dispatcherProvider.io) { File(pending.directory).deleteRecursively() } }
    }

    /** 確認後に表を復元する。失敗時は保存済み表を読み直す。 */
    fun confirmArchive() {
        val pending = uiState.archive.value.pending ?: return
        val accepted = uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_ARCHIVE,
            onDiscard = { File(pending.directory).deleteRecursively() }) {
            try {
                val table = withContext(dispatcherProvider.io) {
                    repository.restoreArchive(File(pending.directory, "data"), pending.manifest, pending.expected) { empty ->
                        uiState.replaceTableWhileBusy(empty, BusyReason.IMPORTING_ARCHIVE)
                    }
                }
                uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
            } catch (ex: Throwable) {
                recordEx(ex)
                try {
                    val table = withContext(dispatcherProvider.io) { repository.load() }
                    uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_ARCHIVE)
                } catch (loadFailure: Throwable) { ex.addSuppressed(loadFailure) }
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

    /** 保存・取込み中でなければ一時領域を測定し、指定時は安全に回収する。 */
    fun inspectTemporaryWork(clear: Boolean) {
        if (uiState.isNotLoaded || AndroidImportJob.state.value != null) return
        uiState.enqueueBusy(QueueItemType.CLEANUP, BusyReason.TEMPORARY_WORK) {
            try {
                val bytes = withContext(dispatcherProvider.io) {
                    synchronized(AndroidSaveJob) {
                        check(AndroidSaveJob.state.value !is SaveState.Running && AndroidSaveJob.permissionRequest.value == null) { "A save is active" }
                        check(AndroidImportJob.state.value == null) { "An import is active" }
                        if (clear) {
                            runAndroidCleanupActions(
                                { repository.recoverInterruptedWork(cacheDir) },
                                { clearAndroidImportTemporaryFiles(projectRoot) },
                                { recoverAndroidThumbnailWork(projectRoot) },
                            )
                        }
                        androidTemporaryWorkBytes(cacheDir, projectRoot)
                    }
                }
                uiState.temporaryWorkBytes = bytes
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.temporaryWorkError = ex.message ?: ex.toString()
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
            }
        }
    }

    /** 出力名の下書きを更新し、有効な値を保存キューへ渡す。 */
    internal fun editOutputName(value: String) {
        if (uiState.isNotLoaded) error("editOutputName: table not loaded.")
        if (!uiState.snapshot.value.canEditOutputMetadata) return
        uiState.updateOutputName(value)
        if (value.isNotEmpty()) {
            outputSettingsDirty = true
            savePendingOutputSettings()
        }
    }

    /** Android 保存先の下書きを更新し、有効な値を保存キューへ渡す。 */
    internal fun editOutputFolder(value: String) {
        if (uiState.isNotLoaded) error("editOutputFolder: table not loaded.")
        if (!uiState.snapshot.value.canEditOutputMetadata) return
        uiState.updateOutputFolder(value)
        if (validAndroidOutputFolder(value)) {
            outputSettingsDirty = true
            savePendingOutputSettings()
        }
    }

    /** 出力設定を共有状態に反映し、キューで永続化する。 */
    internal fun editOutputSettings(value: ProjectTable.OutputSettings) {
        if (uiState.isNotLoaded || !uiState.snapshot.value.canChangeOutputSettings(value)) return
        uiState.updateOutputSettings(value)
        uiState.enqueue(QueueItemType.SETTINGS) {
            try {
                withContext(dispatcherProvider.io) {
                    repository.updateOutputSettings(value)
                }
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.operationError = OperationError.SAVE_NAME
            }
        }
    }

    /** 有効な出力名と保存先の未保存変更を直列キューへ投入する。 */
    fun savePendingOutputSettings() {
        if (uiState.isNotLoaded || !outputSettingsDirty) return
        val name = uiState.table.output.nameTemplate
        val folder = uiState.table.output.androidRelativeFolder
        outputSettingsDirty = false
        uiState.enqueue(QueueItemType.SETTINGS) {
            try {
                withContext(dispatcherProvider.io) {
                    repository.updateOutputName(name)
                    repository.updateOutputFolder(folder)
                }
                if (uiState.table.output.nameTemplate == name && uiState.table.output.androidRelativeFolder == folder) {
                    outputSettingsDirty = false
                }
            } catch (ex: Throwable) {
                recordEx(ex)
                if (uiState.table.output.nameTemplate == name && uiState.table.output.androidRelativeFolder == folder) {
                    outputSettingsDirty = true
                }
                uiState.operationError = OperationError.SAVE_NAME
            }
        }
    }

    /** ピッカー結果を受け、読込みや他の処理が終わるまで必要に応じて保留する。 */
    internal fun receivePickedImage(uri: Uri?) {
        if (uiState.isLoaded) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
        val target = pendingPlacement
        pendingPlacement = null
        when {
            target == null -> log.w("pickedImage: target is null.")
            uri == null -> log.w("pickedImage: uri is null.")
            else -> pendingPickedImage = Triple(uri, target.first, target.second)
        }
    }

    /** 共有画像の取込みを受け付けた場合だけ、同じ URI の配置待ちを解除する。 */
    internal fun acceptSharedImage(uri: Uri, x: Int, y: Int): Boolean {
        if (!acceptPickedImage(uri, x, y)) return false
        activityState.update { state ->
            if (state.pendingSharedImage == uri) state.copy(pendingSharedImage = null) else state
        }
        return true
    }

    /** 選択画像の取込みを予約し、受け付けた場合は true を返す。 */
    internal fun acceptPickedImage(uri: Uri?, x: Int = 0, y: Int = 0): Boolean {
        if (uri == null || uiState.isNotLoaded || uiState.isBusy) return false
        val control = AndroidImportJob.start() ?: return false
        val accepted = uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_IMAGE,
            onDiscard = { AndroidImportJob.finish(control, failed = false) }) {
            var failed = false
            try {
                val table = withContext(dispatcherProvider.io) {
                    val descriptor = openImageDescriptor(application.contentResolver, uri, control)
                    var lastUpdate = 0L
                    descriptor.use { asset ->
                        CancellableImageInput(asset.createInputStream(), asset.fileDescriptor, control).use {
                            repository.importAt(
                                it, MAX_IMPORT_BYTES, x, y, control = control,
                                onCopyFinished = { count -> AndroidImportJob.generatingThumbnail(control, count) },
                                onThumbnailProgress = { row, total -> AndroidImportJob.thumbnailProgress(control, row, total) },
                                onBytesCopied = { count ->
                                    val now = System.nanoTime()
                                    if (now - lastUpdate >= 100_000_000L) {
                                        lastUpdate = now
                                        AndroidImportJob.copied(control, count)
                                    }
                                },
                            )
                        }
                    }
                }
                uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_IMAGE)
            } catch (ex: Throwable) {
                recordEx(ex)
                failed = !isAndroidImportCancellation(ex, control.isCancelled())
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                AndroidImportJob.finish(control, failed)
            }
        }
        if (!accepted) AndroidImportJob.finish(control, failed = false)
        return accepted
    }

    /** 表の編集を直列実行し、結果または指定されたエラーを共有状態に反映する。 */
    internal fun editTable(error: OperationError, cleanup: Boolean = false, operation: () -> ProjectTable) {
        if (uiState.isNotLoaded) return
        uiState.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            try {
                val table = withContext(dispatcherProvider.io) { operation() }
                uiState.replaceTableWhileBusy(table, BusyReason.EDITING_TABLE)
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.operationError = error
            } finally {
                if (cleanup) repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
            }
        }
    }

    /** 指定された画面寸法・画素数上限に収まる WebP プレビューを JNI で生成する。 */
    internal fun preview(width: Int, height: Int) {
        if (uiState.isNotLoaded || uiState.isBusy || uiState.table.cells.isEmpty()) return
        val table = uiState.table.detached()
        val options = appPref.layoutOptions()
        val maxPixels = appPref.previewMaxPixels.value.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
        uiState.enqueuePreview(table, width, height, options, maxPixels) {
            try {
                val image = withContext(dispatcherProvider.io) {
                    val directory = File.createTempFile("preview-", "", cacheDir)
                    check(directory.delete() && directory.mkdir()) { "Cannot create preview directory" }
                    try {
                        val output = File(directory, "preview.webp")
                        val request = File(directory, "request.json")
                        request.writeText(
                            TableLayout.previewPlan(
                                table,
                                output.absolutePath,
                                directory.absolutePath,
                                width,
                                height,
                                options,
                                maxPixels,
                            ).toJson(),
                        )
                        val handle = NativeBridge.createCancelHandle()
                        check(handle != 0L) { "Cannot create cancellation handle" }
                        val log = StringBuilder()
                        try {
                            val code = NativeBridge.render(
                                request.absolutePath, handle,
                                object : NativeBridge.Events {
                                    override fun onProgress(row: Long, total: Long) = uiState.reportPreviewProgress(row, total)
                                    override fun onWarning(message: String) = Unit
                                    override fun onLog(message: String) {
                                        if (log.length < 8192) log.appendLine(message.take(8192 - log.length))
                                    }

                                    override fun onError(message: String) {
                                        if (log.length < 8192) log.appendLine(message.take(8192 - log.length))
                                    }
                                },
                            )
                            if (code != 0) throw IOException(log.toString().ifBlank { "Renderer returned $code" })
                        } finally {
                            NativeBridge.releaseCancelHandle(handle)
                        }
                        requireNotNull(BitmapFactory.decodeFile(output.absolutePath)) { "Cannot decode preview" }.asImageBitmap()
                    } finally {
                        directory.deleteRecursively()
                    }
                }
                uiState.previewImage = image
            } catch (ex: Throwable) {
                recordEx(ex)
                uiState.previewError = ex.message ?: ex.toString()
            }
        }
    }

}
