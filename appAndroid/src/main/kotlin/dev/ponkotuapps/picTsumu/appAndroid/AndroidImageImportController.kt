package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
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

    /** ピッカーと共有で共通の取込み待ち URI と開始位置。 */
    var pendingImport: Triple<List<Uri>, Int, Int>?
        get() = activityState.value.pendingImport
        set(value) { activityState.update { it.copy(pendingImport = value) } }

    /** ピッカー結果を受け、読込みや他の処理が終わるまで必要に応じて保留する。 */
    internal fun receivePickedImages(uris: List<Uri>) {
        if (uiState.isLoaded) uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
        val target = pendingPlacement
        pendingPlacement = null
        when {
            target == null -> log.w("pickedImage: target is null.")
            uris.isEmpty() -> Unit
            else -> pendingImport = Triple(uris.toList(), target.first, target.second)
        }
    }

    /** 入力元の FD とストリームを1件ずつ開いて閉じる。 */
    private fun <T> withImageInput(uri: Uri, control: AndroidImportControl, action: (InputStream) -> T): T =
        openImageDescriptor(application.contentResolver, uri, control).use { asset ->
            CancellableImageInput(asset.createInputStream(), asset.fileDescriptor, control).use(action)
        }

    private fun startImport(
        totalImages: Int,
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
        val accepted = uiState.enqueueBusyFrom(
            QueueItemType.IMPORT,
            BusyReason.PICKING_IMAGE,
            BusyReason.IMPORTING_IMAGE,
            onDiscard,
            block,
        )
        if (!accepted) onDiscard()
        return accepted
    }

    /** 読込み・排他処理が終わった時点で、保留した選択結果またはピッカー予約を再開する。 */
    fun resumePendingSelection() {
        if (uiState.isNotLoaded || uiState.isBusy) return
        val pending = pendingImport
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
                    consumed = startImport(uris.size) { control, callbacks ->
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
                            if (state.pendingImport == pending) state.copy(pendingImport = null) else state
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
        if (uiState.isNotLoaded || uiState.isBusy || pendingImport != null || pendingPlacement != null) return
        activityState.value.pendingSharedImages?.let { uris ->
            if (AndroidImportJob.state.value == null) {
                activityState.update { it.copy(pendingSharedImages = null, pendingImport = Triple(uris, x, y)) }
            }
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
        val multiple = when (incoming?.action) {
            Intent.ACTION_SEND -> false
            Intent.ACTION_SEND_MULTIPLE -> true
            else -> return
        }
        val selectionPending = activityState.value.pendingSharedImages != null ||
            pendingImport != null || pendingPlacement != null
        val platformOperationActive = AndroidImportJob.state.value != null ||
            AndroidSaveJob.state.value is SaveState.Running || AndroidSaveJob.permissionRequest.value != null
        val editingBusy = uiState.isLoaded && uiState.isBusy
        if (selectionPending || platformOperationActive || editingBusy) {
            activityState.update { it.copy(deferredShareError = OperationError.SHARE_BUSY) }
        } else {
            val uris = runCatching { incoming.sharedImageUris(multiple) }
                .onFailure { reportFailure(it) }.getOrNull()
            if (uris.isNullOrEmpty()) {
                activityState.update { it.copy(deferredShareError = OperationError.SHARE_INVALID) }
                return
            }
            activityState.update { it.copy(pendingSharedImages = uris) }
            if (uiState.isLoaded) uiState.select(Screen.Table)
        }
    }
}

/** EXTRA_STREAM と ClipData は同じ共有を表すため、両方ある場合は前者の順序を使う。 */
private fun Intent.sharedImageUris(multiple: Boolean): List<Uri> {
    if (type?.startsWith("image/") != true) return emptyList()
    val streams = if (multiple) {
        IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
    } else {
        listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
    }
    val uris = streams.ifEmpty { clipImageUris(multiple) }
    return if (uris.all { it.scheme == "content" || it.scheme == "file" }) uris.toList() else emptyList()
}

private fun Intent.clipImageUris(multiple: Boolean): List<Uri> {
    val clip = clipData ?: return emptyList()
    return List(if (multiple) clip.itemCount else 1) { clip.getItemAt(it).uri ?: return emptyList() }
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
