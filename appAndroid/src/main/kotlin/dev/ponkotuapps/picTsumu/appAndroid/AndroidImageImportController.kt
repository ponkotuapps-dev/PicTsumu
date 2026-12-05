package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private const val MAX_IMPORT_BYTES = 2L * 1024 * 1024 * 1024

private val log = LogTag("MainViewModel")

/** 画像ピッカー結果の保留・共有画像の取り込みと中断を管理する。 */
internal class AndroidImageImportController(
    private val uiState: PicTsumuUiState,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val activityState: MutableStateFlow<MainActivityState>,
) {
    /** 画像ピッカー結果を配置する予定のセル座標。 */
    var pendingPlacement: Pair<Int, Int>? = null

    /** ロード完了前に届いた画像 URI と配置先。 */
    var pendingPickedImage: Triple<Uri, Int, Int>?
        get() = activityState.value.pendingPickedImage
        set(value) { activityState.update { it.copy(pendingPickedImage = value) } }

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
        val control = AndroidImportJob.start(dispatcherProvider) ?: return false
        val accepted = uiState.enqueueBusy(
            QueueItemType.IMPORT,
            BusyReason.IMPORTING_IMAGE,
            onDiscard = { AndroidImportJob.finish(control, failed = false) }
        ) {
            var failed = false
            try {
                val table = withContext(dispatcherProvider.io) {
                    val descriptor = openImageDescriptor(application.contentResolver, uri, control)
                    var lastUpdate = 0L
                    descriptor.use { asset ->
                        CancellableImageInput(asset.createInputStream(), asset.fileDescriptor, control).use {
                            repository.importAt(
                                it,
                                MAX_IMPORT_BYTES,
                                x,
                                y,
                                control = control,
                                onCopyFinished = { count -> AndroidImportJob.generatingThumbnail(control, count) },
                                onThumbnailProgress = { row, total ->
                                    AndroidImportJob.thumbnailProgress(
                                        control,
                                        row,
                                        total
                                    )
                                },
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
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // Import failure and cancellation are classified before completing the import job.
                reportFailure(ex)
                failed = !isAndroidImportCancellation(ex, control.isCancelled())
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                AndroidImportJob.finish(control, failed)
            }
        }
        if (!accepted) AndroidImportJob.finish(control, failed = false)
        return accepted
    }

    /** 読込み・排他処理が終わった時点で、保留した選択結果またはピッカー予約を再開する。 */
    fun resumePendingSelection() {
        if (uiState.isNotLoaded || uiState.isBusy) return
        val pending = pendingPickedImage
        if (pending != null) {
            if (acceptPickedImage(pending.first, pending.second, pending.third)) {
                activityState.update { state ->
                    if (state.pendingPickedImage == pending) state.copy(pendingPickedImage = null) else state
                }
            }
        } else if (pendingPlacement != null) {
            uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)
        }
    }

    /** 画像選択を予約し、Activity が渡したピッカー起動処理を同期的に呼ぶ。 */
    fun chooseImage(x: Int, y: Int, launchPicker: () -> Unit) {
        if (uiState.isNotLoaded || uiState.isBusy) return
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
