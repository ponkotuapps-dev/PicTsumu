package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.updateOutputFolder
import dev.ponkotuapps.picTsumu.common.ui.updateOutputName
import dev.ponkotuapps.picTsumu.common.ui.updateOutputSettings
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val MAX_RENDER_LOG_LENGTH = 8192
private val log = LogTag("MainViewModel")

/** 出力設定の永続化・プレビューと保存要求を管理する。 */
internal class AndroidOutputController(
    private val uiState: PicTsumuUiState,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val appPref: AppPref,
    private val activityState: MutableStateFlow<MainActivityState>,
) {
    /** プレビューと一時作業に使うアプリのキャッシュ領域。 */
    private val cacheDir get() = application.cacheDir

    /** 有効な出力名または保存先に未保存の変更があるかどうか。 */
    private var outputSettingsDirty = false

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
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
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
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                if (uiState.table.output.nameTemplate == name && uiState.table.output.androidRelativeFolder == folder) {
                    outputSettingsDirty = true
                }
                uiState.operationError = OperationError.SAVE_NAME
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
                                request.absolutePath,
                                handle,
                                object : NativeBridge.Events {
                                    override fun onProgress(
                                        row: Long,
                                        total: Long
                                    ) = uiState.reportPreviewProgress(row, total)
                                    override fun onWarning(message: String) = Unit
                                    override fun onLog(message: String) {
                                        if (log.length < MAX_RENDER_LOG_LENGTH) {
                                            log.appendLine(
                                                message.take(MAX_RENDER_LOG_LENGTH - log.length)
                                            )
                                        }
                                    }

                                    override fun onError(message: String) {
                                        if (log.length < MAX_RENDER_LOG_LENGTH) {
                                            log.appendLine(
                                                message.take(MAX_RENDER_LOG_LENGTH - log.length)
                                            )
                                        }
                                    }
                                },
                            )
                            if (code != 0) throw IOException(log.toString().ifBlank { "Renderer returned $code" })
                        } finally {
                            NativeBridge.releaseCancelHandle(handle)
                        }
                        requireNotNull(
                            BitmapFactory.decodeFile(output.absolutePath)
                        ) { "Cannot decode preview" }.asImageBitmap()
                    } finally {
                        directory.deleteRecursively()
                    }
                }
                uiState.previewImage = image
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                uiState.previewError = ex.message ?: ex.toString()
            }
        }
    }

    /** 現在の表の保存を開始する。必要な権限があれば先に要求する。 */
    fun requestSave(
        context: Context,
        missingPermissions: () -> List<String>,
        launchPermissions: (Array<String>) -> Unit,
    ) {
        if (!uiState.tryBeginBusy(BusyReason.SAVE_PERMISSION)) return
        var retained = false
        try {
            if (AndroidImportJob.state.value != null || !validAndroidOutputFolder(uiState.outputFolder)) return
            val request = SaveJobRequest(
                table = uiState.table,
                options = appPref.layoutOptions(),
                folder = uiState.outputFolder,
            )
            val permissions = missingPermissions()
            when {
                permissions.isEmpty() -> retained = startSave(context, request)
                AndroidSaveJob.beginPermissionRequest(request) -> {
                    retained = true
                    launchPermissions(permissions.toTypedArray())
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // Platform/lifecycle callbacks may fail during external activity launch.
            recordEx(failure)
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
            recordEx(failure)
            activityState.update {
                it.copy(activityError = failure.message ?: failure.toString())
            }
            false
        }
    }
}
