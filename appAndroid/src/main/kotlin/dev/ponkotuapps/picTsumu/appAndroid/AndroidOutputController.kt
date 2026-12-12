package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException

private const val MAX_RENDER_LOG_LENGTH = 8192
private val log = LogTag("MainViewModel")

/** JNI プレビューと保存権限要求を管理する。 */
internal class AndroidOutputController(
    private val uiState: PicTsumuUiState,
    private val application: Application,
    private val activityState: MutableStateFlow<MainActivityState>,
) {
    /** プレビューと一時作業に使うアプリのキャッシュ領域。 */
    private val cacheDir get() = application.cacheDir

    /** JNI で一時領域に描画し、表示用 WebP をデコードする。IO dispatcher から呼ぶ。 */
    fun renderPreview(plan: (String, String) -> String): ImageBitmap {
        val directory = File.createTempFile("preview-", "", cacheDir)
        check(directory.delete() && directory.mkdir()) { "Cannot create preview directory" }
        try {
            val output = File(directory, "preview.webp")
            val request = File(directory, "request.json")
            request.writeText(plan(output.absolutePath, directory.absolutePath))
            val handle = NativeBridge.createCancelHandle()
            check(handle != 0L) { "Cannot create cancellation handle" }
            val renderLog = StringBuilder()
            try {
                val code = NativeBridge.render(
                    request.absolutePath,
                    handle,
                    object : NativeBridge.Events {
                        override fun onProgress(row: Long, total: Long) = uiState.reportPreviewProgress(row, total)
                        override fun onWarning(message: String) = Unit
                        override fun onLog(message: String) = appendPreviewLog(renderLog, message)
                        override fun onError(message: String) = appendPreviewLog(renderLog, message)
                    },
                )
                if (code != 0) throw IOException(renderLog.toString().ifBlank { "Renderer returned $code" })
            } finally {
                NativeBridge.releaseCancelHandle(handle)
            }
            return requireNotNull(
                BitmapFactory.decodeFile(output.absolutePath)
            ) { "Cannot decode preview" }.asImageBitmap()
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun appendPreviewLog(log: StringBuilder, message: String) {
        if (log.length < MAX_RENDER_LOG_LENGTH) {
            log.appendLine(message.take(MAX_RENDER_LOG_LENGTH - log.length))
        }
    }

    /** 現在の表の保存を開始する。必要な権限があれば先に要求する。 */
    suspend fun requestSave(
        request: SaveJobRequest,
        context: Context,
        missingPermissions: () -> List<String>,
        confirmPermission: suspend () -> Boolean,
        launchPermissions: (Array<String>) -> Unit,
    ) {
        if (!uiState.tryBeginBusy(BusyReason.SAVE_PERMISSION)) return
        var retained = false
        try {
            if (AndroidImportJob.state.value != null || !validAndroidOutputFolder(request.folder)) return
            val initialPermissions = missingPermissions()
            if (initialPermissions.isEmpty() || confirmPermission()) {
                // 説明中に権限状態が変わる可能性があるので再確認する。
                val permissions = if (initialPermissions.isEmpty()) initialPermissions else missingPermissions()
                when {
                    permissions.isEmpty() -> retained = startSave(context, request)
                    AndroidSaveJob.beginPermissionRequest(request) -> {
                        retained = true
                        launchPermissions(permissions.toTypedArray())
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            if (retained) AndroidSaveJob.takePermissionRequest()
            retained = false
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Platform/lifecycle callbacks may fail during external activity launch.
            reportFailure(failure)
            AndroidSaveJob.takePermissionRequest()
            retained = false
            activityState.update { it.copy(activityError = failure.message ?: failure.toString()) }
        } finally {
            if (!retained) uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }

    /** 現在の Activity が受け取った保存権限結果を処理する。 */
    fun receiveSavePermissions(context: Context, missingPermissions: () -> List<String>) {
        val request = AndroidSaveJob.takePermissionRequest() ?: return
        when {
            missingPermissions().isEmpty() -> if (!startSave(context, request)) {
                uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
            }

            uiState.isNotLoaded -> {
                uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
                log.w("savePermissions: uiState not loaded.")
            }

            else -> {
                uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
                activityState.update { it.copy(permissionDenied = true) }
            }
        }
    }

    /** 保存要求を Foreground Service へ渡す。処理状態は AndroidSaveJob が管理する。 */
    private fun startSave(context: Context, request: SaveJobRequest): Boolean {
        return try {
            val started =
                uiState.isLoaded && AndroidSaveJob.start(
                    context = context,
                    table = request.table,
                    options = request.options,
                    folder = request.folder,
                )
            started || AndroidSaveJob.state.value is SaveState.Running
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Platform/lifecycle callbacks may fail during external activity launch.
            reportFailure(failure)
            activityState.update {
                it.copy(activityError = failure.message ?: failure.toString())
            }
            false
        }
    }
}
