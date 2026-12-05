package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.updateOutputName
import dev.ponkotuapps.picTsumu.common.ui.updateOutputSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** 保存タブの共通編集・描画要求とプラットフォーム固有の出力処理を接続する。 */
abstract class SaveController(
    final override val picTsumuController: PicTsumuController,
    folderScope: CoroutineScope,
) : HasPicTsumuController {
    abstract val outputFolderType: OutputFolderType

    protected val uiState get() = picTsumuController.uiState
    private val preferences get() = picTsumuController.preferences

    open val outputFolder: StateFlow<String?> by lazy {
        val flow = when (outputFolderType) {
            OutputFolderType.Android -> preferences.androidOutputFolder.flow
            OutputFolderType.Desktop -> preferences.desktopOutputFolder.flow
        }
        val initial = when (outputFolderType) {
            OutputFolderType.Android -> preferences.androidOutputFolder.value
            OutputFolderType.Desktop -> preferences.desktopOutputFolder.value
        }
        flow.map(::normalizeOutputFolder).stateIn(folderScope, SharingStarted.Eagerly, normalizeOutputFolder(initial))
    }

    private var outputNameDirty = false
    private val pendingSettingsWrite = MutableStateFlow<CompletableDeferred<Unit>?>(null)

    /** 終了時に、受付済みの設定書込みが完了するまで待つためのハンドル。 */
    val lastSettingsWrite get() = pendingSettingsWrite.value

    /** 編集可能状態を確認し、確定した名前を永続化キューへ投入する。 */
    open fun onOutputNameChange(value: String) {
        if (!uiState.snapshot.value.canEditOutputMetadata) return
        uiState.updateOutputName(value)
        if (value.isNotEmpty()) {
            outputNameDirty = true
            savePendingOutputSettings()
        }
    }

    /** 保存先はプロジェクトとは独立した端末設定として保存する。 */
    open fun onOutputFolderChange(value: String) {
        val state = uiState.snapshot.value
        if (!state.canEditOutputMetadata &&
            !(outputFolderType == OutputFolderType.Desktop && state.busyReason == BusyReason.PICKING_DESTINATION)
        ) {
            return
        }
        val folder = normalizeOutputFolder(value) ?: return
        when (outputFolderType) {
            OutputFolderType.Android -> {
                if (validAndroidOutputFolder(folder)) preferences.androidOutputFolder.set(folder)
            }
            OutputFolderType.Desktop -> preferences.desktopOutputFolder.set(folder)
        }
    }

    /** 出力設定を更新し、描画と同じ直列キューで永続化する。 */
    open fun onOutputSettingsChange(value: ProjectTable.OutputSettings) {
        if (!uiState.snapshot.value.canChangeOutputSettings(value)) return
        uiState.updateOutputSettings(value)
        val table = uiState.table.detached()
        enqueueSettingsWrite(OperationError.SAVE_SETTINGS) { writeOutputSettings(table) }
    }

    /** 保存失敗した名前は、次のライフサイクル通知でも再試行できる。 */
    fun savePendingOutputSettings() {
        if (uiState.isNotLoaded || !outputNameDirty) return
        val table = uiState.table.detached()
        val name = table.output.nameTemplate
        outputNameDirty = false
        enqueueSettingsWrite(
            error = OperationError.SAVE_NAME,
            onSuccess = { if (uiState.table.output.nameTemplate == name) outputNameDirty = false },
            onFailure = { if (uiState.table.output.nameTemplate == name) outputNameDirty = true },
        ) {
            writeOutputName(table)
        }
    }

    /** 画面状態と保存先をスナップショットにし、OS 固有の保存開始へ渡す。 */
    open fun onSave() {
        val snapshot = uiState.snapshot.value
        if (snapshot.loadStatus != LoadStatus.READY || snapshot.isBusy || snapshot.table.cells.isEmpty() ||
            snapshot.outputName.isEmpty()
        ) {
            return
        }
        val folder = outputFolder.value
        if (folder == null ||
            (outputFolderType == OutputFolderType.Android && !validAndroidOutputFolder(folder))
        ) {
            return
        }
        startSave(SaveJobRequest(snapshot.table.detached(), preferences.layoutOptions(), folder))
    }

    /** 同一要求の再利用・描画計画・キュー・エラー報告は両プラットフォーム共通。 */
    open fun onPreview(width: Int, height: Int) {
        if (uiState.isNotLoaded || uiState.isBusy || uiState.table.cells.isEmpty()) return
        val table = uiState.table.detached()
        val options = preferences.layoutOptions()
        val maxPixels = preferences.previewMaxPixels.value.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS
        uiState.enqueuePreview(table, width, height, options, maxPixels, onDiscard = ::onPreviewDiscarded) {
            try {
                uiState.previewImage = withContext(picTsumuController.dispatchers.io) {
                    renderPreview { output, work ->
                        TableLayout.previewPlan(table, output, work, width, height, options, maxPixels).toJson()
                    }
                }
            } catch (failure: Throwable) {
                reportFailure(failure)
                uiState.previewError = failure.message ?: failure.toString()
            }
        }
    }

    abstract fun onCheckSource(path: String): Boolean
    abstract fun onWorkSpaceBytes(): Long
    open fun onChooseDesktopOutputDirectory() = Unit
    abstract fun onDestinationSpaceBytes(directory: String): Long
    open fun onDestinationNameExists(directory: String, name: String): Boolean = false

    /** Android の相対パスはそのまま、Desktop のパスは JVM 側で正規化する。 */
    protected open fun normalizeOutputFolder(folder: String?): String? = folder
    protected open fun onPreviewDiscarded() = Unit

    /** IO dispatcher 上で、名前または設定をリポジトリに永続化する。 */
    protected open fun writeOutputName(table: ProjectTable) = writeOutputSettings(table)
    protected abstract fun writeOutputSettings(table: ProjectTable)

    /** 保存要求の権限確認またはレンダラージョブの起動。 */
    protected abstract fun startSave(request: SaveJobRequest)

    /** IO dispatcher 上で、描画計画を実行して表示用画像を返す。 */
    protected abstract suspend fun renderPreview(plan: (output: String, work: String) -> String): ImageBitmap

    private fun enqueueSettingsWrite(
        error: OperationError,
        onSuccess: () -> Unit = {},
        onFailure: () -> Unit = {},
        write: () -> Unit,
    ) {
        val finished = CompletableDeferred<Unit>()
        pendingSettingsWrite.value = finished
        try {
            uiState.enqueue(QueueItemType.SETTINGS, onCompletion = { finished.complete(Unit) }) {
                try {
                    withContext(picTsumuController.dispatchers.io) { write() }
                    onSuccess()
                } catch (failure: Throwable) {
                    onFailure()
                    reportFailure(failure)
                    uiState.setOperationError(error, failure.message ?: failure.toString())
                }
            }
        } catch (failure: Throwable) {
            onFailure()
            reportFailure(failure)
            finished.complete(Unit)
            throw failure
        }
    }
}
