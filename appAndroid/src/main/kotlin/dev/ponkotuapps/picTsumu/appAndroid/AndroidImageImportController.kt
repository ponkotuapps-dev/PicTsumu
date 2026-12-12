package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.repository.MAX_MANAGED_IMAGE_BYTES
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.drop_destination_invalid
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.ui.dialog.confirmImagePlacement
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogOk
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

private const val IMPORT_PROGRESS_INTERVAL_NANOS = 100_000_000L

private val log = LogTag("MainViewModel")

/** 画像ピッカー結果の保留・共有画像の取り込みと中断を管理する。 */
internal class AndroidImageImportController(
    private val uiState: PicTsumuUiState,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val activityState: MutableStateFlow<MainActivityState>,
    private val dialogScope: CoroutineScope,
    private val contentRegistry: ContentRegistry,
) {
    /** 画像ピッカー結果を配置する予定のセル座標。 */
    var pendingPlacement: Pair<Int, Int>? = null

    /** ロード完了前に届いた画像 URI と配置先。 */
    var pendingPickedImage: Triple<List<Uri>, Int, Int>?
        get() = activityState.value.pendingPickedImage
        set(value) { activityState.update { it.copy(pendingPickedImage = value) } }

    /** ピッカー結果を受け、読込みや他の処理が終わるまで必要に応じて保留する。 */
    internal fun receivePickedImages(uris: List<Uri>) {
        if (uiState.isLoaded) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
        val target = pendingPlacement
        pendingPlacement = null
        when {
            target == null -> log.w("pickedImage: target is null.")
            uris.isEmpty() -> Unit
            else -> pendingPickedImage = Triple(uris.toList(), target.first, target.second)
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

    /** 共有などの単一画像を取り込む。 */
    internal fun acceptPickedImage(uri: Uri?, x: Int = 0, y: Int = 0): Boolean {
        if (uri == null || uiState.isNotLoaded || uiState.isBusy) return false
        return startImport(fromPicker = false) { control, callbacks ->
            withImageInput(uri, control) { input ->
                repository.importAt(
                    input,
                    MAX_MANAGED_IMAGE_BYTES,
                    x,
                    y,
                    control = control,
                    onBytesCopied = callbacks.onBytesCopied,
                    onCopyFinished = callbacks.onCopyFinished,
                    onThumbnailProgress = callbacks.onThumbnailProgress,
                )
            }
        }
    }

    /** 入力元の FD とストリームを1件ずつ開いて閉じる。 */
    private fun <T> withImageInput(uri: Uri, control: AndroidImportControl, action: (InputStream) -> T): T =
        openImageDescriptor(application.contentResolver, uri, control).use { asset ->
            CancellableImageInput(asset.createInputStream(), asset.fileDescriptor, control).use(action)
        }

    private fun startImport(
        fromPicker: Boolean,
        totalImages: Int = 1,
        operation: (AndroidImportControl, ImportProgressCallbacks) -> ProjectTable,
    ): Boolean {
        val control = AndroidImportJob.start(dispatcherProvider, totalImages) ?: return false
        val onDiscard = { AndroidImportJob.finish(control, failed = false) }
        val block: suspend () -> Unit = {
            var failed = false
            try {
                val table = withContext(dispatcherProvider.io) {
                    operation(control, ImportProgressCallbacks(control))
                }
                uiState.replaceTableWhileBusy(table, BusyReason.IMPORTING_IMAGE)
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                reportFailure(ex)
                failed = !isAndroidImportCancellation(ex, control.isCancelled())
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                AndroidImportJob.finish(control, failed)
            }
        }
        val accepted = if (fromPicker) {
            uiState.enqueueBusyFrom(
                QueueItemType.IMPORT,
                BusyReason.PICKING_IMAGE,
                BusyReason.IMPORTING_IMAGE,
                onDiscard,
                block,
            )
        } else {
            uiState.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_IMAGE, onDiscard, block)
        }
        if (!accepted) onDiscard()
        return accepted
    }

    /** 読込み・排他処理が終わった時点で、保留した選択結果またはピッカー予約を再開する。 */
    fun resumePendingSelection() {
        if (uiState.isNotLoaded || uiState.isBusy) return
        val pending = pendingPickedImage
        if (pending != null) {
            if (AndroidImportJob.state.value != null) return
            if (!uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) return
            val source = uiState.table.detached()
            dialogScope.launch {
                var consumed = true
                try {
                    val (uris, x, y) = pending
                    val plan = contentRegistry.confirmImagePlacement(source, x, y, uris.size)
                        ?: return@launch
                    consumed = startImport(fromPicker = true, totalImages = uris.size) { control, callbacks ->
                        repository.importPicked(
                            plan,
                            control,
                            withInput = { index, action ->
                                callbacks.fileStarted()
                                withImageInput(uris[index], control, action)
                            },
                            onBytesCopied = callbacks.onBytesCopied,
                            onCopyFinished = callbacks.onCopyFinished,
                            onThumbnailProgress = callbacks.onThumbnailProgress,
                            onImagePrepared = { AndroidImportJob.imagePrepared(control) },
                        )
                    }
                } catch (failure: IllegalArgumentException) {
                    reportFailure(failure)
                    contentRegistry.dialogOk(Res.string.drop_destination_invalid)
                } finally {
                    if (consumed) {
                        activityState.update { state ->
                            if (state.pendingPickedImage == pending) state.copy(pendingPickedImage = null) else state
                        }
                    }
                    uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
                }
            }
        } else if (pendingPlacement != null) {
            uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)
        }
    }

    /** 画像選択を予約し、Activity が渡したピッカー起動処理を同期的に呼ぶ。 */
    fun chooseImage(x: Int, y: Int, launchPicker: () -> Unit) {
        if (uiState.isNotLoaded || uiState.isBusy || pendingPickedImage != null || pendingPlacement != null) return
        activityState.value.pendingSharedImage?.let { uri ->
            acceptSharedImage(uri, x, y)
            return
        }
        if (!uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) return
        pendingPlacement = x to y
        try {
            launchPicker()
        } catch (failure: RuntimeException) {
            reportFailure(failure)
            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            pendingPlacement = null
            uiState.operationError = OperationError.PICKER
        }
    }

    /** 画像共有を受け取り、URI を配置先の選択まで保留する。 */
    fun receiveSharedImage(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND) return
        val selectionPending = activityState.value.pendingSharedImage != null ||
            pendingPickedImage != null || pendingPlacement != null
        val platformOperationActive = AndroidImportJob.state.value != null ||
            AndroidSaveJob.state.value is SaveState.Running || AndroidSaveJob.permissionRequest.value != null
        val editingBusy = uiState.isLoaded && uiState.isBusy
        if (selectionPending || platformOperationActive || editingBusy) {
            activityState.update { it.copy(deferredShareError = OperationError.SHARE_BUSY) }
        } else {
            val uri = when {
                incoming.type?.startsWith("image/") == true -> runCatching {
                    IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
                        ?: incoming.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                }.onFailure { reportFailure(it) }.getOrNull()

                else -> null
            }
            if (uri == null || uri.scheme !in setOf("content", "file")) {
                activityState.update { it.copy(deferredShareError = OperationError.SHARE_INVALID) }
                return
            }
            activityState.update { it.copy(pendingSharedImage = uri) }
            if (uiState.isLoaded) uiState.select(Screen.Table)
        }
    }
}

/** コピー元の進捗通知を間引き、画像の切替時に通知間隔を初期化する。 */
private class ImportProgressCallbacks(private val control: AndroidImportControl) {
    private var lastUpdate = 0L
    val onBytesCopied: (Long) -> Unit = { count ->
        val now = System.nanoTime()
        if (now - lastUpdate >= IMPORT_PROGRESS_INTERVAL_NANOS) {
            lastUpdate = now
            AndroidImportJob.copied(control, count)
        }
    }
    val onCopyFinished: (Long) -> Unit = { count -> AndroidImportJob.generatingThumbnail(control, count) }
    val onThumbnailProgress: (Long, Long) -> Unit = { row, total ->
        AndroidImportJob.thumbnailProgress(control, row, total)
    }

    fun fileStarted() {
        lastUpdate = 0L
    }
}
