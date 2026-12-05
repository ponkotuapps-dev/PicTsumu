package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DragControl
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewRequestKey
import dev.ponkotuapps.picTsumu.common.util.EmptyScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PROCESS_LOG_LENGTH = 65_536

private val queueLog = LogTag("PicTsumuUiState")

/**
 * 保存処理の進捗と末尾ログを保持する。
 * @property running 保存処理が進行中かどうか。
 * @property row 最後に報告された出力行。
 * @property total 出力予定の総行数。
 * @property log 最大 65,536 文字に制限した処理ログ。
 */
data class SaveProgress(val running: Boolean = false, val row: Long = 0, val total: Long = 0, val log: String = "")

/**
 * 公開済み出力画像への参照。
 * @property location プラットフォームが解釈できる出力先 URI。
 * @property displayName 公開先でのファイル名。
 * @property relativePath 保存先の相対パス。
 */
data class SavedOutput(val location: String, val displayName: String, val relativePath: String)

/** 保存処理の開始前・実行中・終了結果を表す。 */
sealed interface SaveState {
    /** 保存処理の開始前、または結果を閉じた状態。 */
    data object Idle : SaveState

    /** 保存処理が実行中である状態。 */
    data object Running : SaveState

    /**
     * 出力を公開できた状態。
     * @property output 公開済み画像の参照。
     */
    data class Succeeded(val output: SavedOutput) : SaveState

    /**
     * 保存に失敗した状態。
     * @property message 利用者に表示できるエラー詳細。
     */
    data class Failed(val message: String) : SaveState

    /** 保存を中止し、完了した出力を公開しなかった状態。 */
    data object Cancelled : SaveState
}

/** 画面上で表示する設定・表・保存のタブ。 */
enum class Screen { Settings, Table, Save, Developer }

/** The single operation currently preventing table and settings edits. */
enum class BusyReason {
    IDLE, LOADING, PICKING_IMAGE, PICKING_DESTINATION, IMPORTING_IMAGE, IMPORTING_ARCHIVE, EXPORTING_ARCHIVE,
    EDITING_TABLE, PREVIEW, SAVING, SAVE_PERMISSION, TEMPORARY_WORK,
}

/** プロジェクトの読込み中・成功・失敗を区別する。 */
enum class LoadStatus { LOADING, READY, FAILED }

/**
 * 編集画面とその派生表示に必要な状態を、一貫した値として保持する。
 *
 * @property table 最後に確定した表。入力中の不正な下書きは含めない。
 * @property screen 現在表示するタブ。
 * @property busyReason 編集を禁止している操作。
 * @property outputName 空文字も含めて保持するファイル名の下書き。
 * @property outputFolder 不正な値も含めて保持する Android 保存先の下書き。
 * @property selecting 複数選択モードを表示中かどうか。
 * @property selectedCells 選択中の全セル座標（結合セルは内部全体）。
 * @property loadStatus プロジェクト読込みの状態。
 * @property loadProjectKey プロセス内で読込みを受け付けたプロジェクトの識別子。
 * @property previewRequestKey 最後に受け付けたプレビューの入力と生成上限。
 * @property previewImage 最後に生成したプレビュー画像。
 * @property previewLoading プレビューを生成中かどうか。
 * @property previewProgress プレビューの行進捗（総行数到達時は後処理中）。
 * @property previewError プレビュー失敗時の詳細。
 * @property temporaryWorkBytes 確認済みの一時領域の使用量。
 * @property operationError 画面の再生成後も表示する操作エラー。
 * @property cleanupWarnings 回収できなかった対象とその理由。
 * @property temporaryWorkError 一時領域の確認・削除に失敗した理由。
 */
data class EditorSnapshot(
    val table: ProjectTable,
    val screen: Screen = Screen.Table,
    val busyReason: BusyReason = BusyReason.IDLE,
    val outputName: String = table.output.nameTemplate,
    val outputFolder: String = table.output.androidRelativeFolder,
    val selecting: Boolean = false,
    val selectedCells: Set<ProjectTable.Point> = emptySet(),
    val loadStatus: LoadStatus = LoadStatus.READY,
    internal val loadProjectKey: String? = null,
    val previewRequestKey: PreviewRequestKey? = null,
    val previewImage: ImageBitmap? = null,
    val previewLoading: Boolean = false,
    val previewProgress: Pair<Long, Long>? = null,
    val previewError: String? = null,
    val temporaryWorkBytes: Long? = null,
    val operationError: OperationError? = null,
    val cleanupWarnings: List<Pair<String, String>> = emptyList(),
    val temporaryWorkError: String? = null,
) {
    /** 編集を禁止する操作が一つでもあるかどうか。 */
    val isBusy get() = busyReason != BusyReason.IDLE

    /** 保存先・名前・エンコード設定は固定品質プレビューの描画入力に影響しない。 */
    val canEditOutputMetadata get() = loadStatus == LoadStatus.READY &&
        (busyReason == BusyReason.IDLE || busyReason == BusyReason.PREVIEW)

    /** プレビュー中は出力形式と圧縮品質だけを変更できる。 */
    fun canChangeOutputSettings(value: ProjectTable.OutputSettings): Boolean =
        canEditOutputMetadata && (
            !isBusy || table.output.copy(
                format = value.format, jpegQuality = value.jpegQuality, webpQuality = value.webpQuality,
                pngCompressionLevel = value.pngCompressionLevel,
            ) == value
            )
}

/** 直列キューに投入する処理の種類。 */
enum class QueueItemType { LOAD, IMPORT, EDIT, PREVIEW, SAVE, SETTINGS, CLEANUP, OTHER }

/**
 * 単一プロジェクトの編集・表示・保存状態と直列処理キューを保持する。
 *
 * @param initial 初期表示用の表。保持前に検証して複製する。
 * @param queueScope キュー処理の寿命とディスパッチャーを決めるスコープ。
 * @param preferences ドラッグ操作の復元・保存に使用するアプリ設定。
 */
class PicTsumuUiState(
    initial: ProjectTable = ProjectTable(0, 1, 1, emptyList(), emptyList()),
    queueScope: CoroutineScope = EmptyScope,
    preferences: AppPref = AppPref(PrefStoreMock()),
) {

    /** 受信前にキューが閉じた場合に予約を解放する処理。 */
    private interface DiscardableWork {
        /** 実行されなかった項目が保持する予約を解放する。 */
        fun discard()
    }

    /**
     * 実行完了時と未実行の破棄時に同じ解放処理を呼ぶキュー項目。
     * @property block 実行する中断可能な処理。
     * @property onDiscard 実行前に破棄された場合の後処理。
     * @property release 受付時に確保した予約を解放する処理。
     */
    private class TrackedWork(
        private val block: suspend () -> Unit,
        private val onDiscard: () -> Unit = {},
        private val release: () -> Unit,
    ) : suspend () -> Unit, DiscardableWork {
        /** 処理の終了時に予約を解放する。 */
        override suspend fun invoke() {
            try {
                block()
            } finally {
                release()
            }
        }

        /** 実行されなかった項目が保持する予約を解放する。 */
        override fun discard() {
            try {
                onDiscard()
            } finally {
                release()
            }
        }
    }

    /** 編集状態を原子的に更新する内部の StateFlow。 */
    private val mutableSnapshot = MutableStateFlow(EditorSnapshot(initial.detached().also { it.validate() }))

    /** Activity の再生成をまたいで共有するアーカイブ操作の状態。 */
    val archive = MutableStateFlow(ArchiveUiState())

    /** 編集状態の現在値と変更を公開する読み取り専用 StateFlow。 */
    val snapshot = mutableSnapshot.asStateFlow()

    private val dragControlPreference = preferences.dragControl
    private val mutableDragControl = MutableStateFlow(dragControlPreference.value)

    /** 表のドラッグ操作モード。保存済みの設定から復元する。 */
    val dragControl: StateFlow<DragControl> = mutableDragControl.asStateFlow()

    /** ビジー予約を取得したキュー項目の識別子。 */
    private val busyOwner = MutableStateFlow<Any?>(null)

    /** 処理種別と処理本体を投入順に受け取るプロセス内キュー。 */
    private val queue = Channel<Pair<QueueItemType, suspend () -> Unit>>(
        capacity = Channel.UNLIMITED,
        onUndeliveredElement = { (type, operation) -> discardWork(type, operation) },
    )

    /** キューを一件ずつ実行するコルーチンの Job。 */
    private val queueJob: Job

    /** キュー終了時に未実行項目の破棄が済んだことを通知する。 */
    private val queueCleanupComplete = CompletableDeferred<Unit>()

    /** キュー項目から漏れた例外の通知先。既定ではログと例外計測へ渡す。 */
    var onQueueFailure: (QueueItemType, Throwable) -> Unit = { _, failure ->
        runCatching { queueLog.e(failure) }
        runCatching { telemetry.e(failure) }
    }

    /** 最後に確定した表。 */
    val table get() = snapshot.value.table

    /** 現在表示するタブ。 */
    val screen get() = snapshot.value.screen

    /** 編集を禁止している現在の操作。 */
    val busyReason get() = snapshot.value.busyReason

    /** 編集を禁止する操作が一つでもあるかどうか。 */
    val isBusy get() = snapshot.value.isBusy

    /** 空文字を含むファイル名の入力中の値。 */
    val outputName get() = snapshot.value.outputName

    /** 不正な値を含む Android 保存先の入力中の値。 */
    val outputFolder get() = snapshot.value.outputFolder

    /** 複数選択モードが有効かどうか。 */
    val selecting get() = snapshot.value.selecting

    /** 選択中セルの代表座標。 */
    val selectedCells get() = snapshot.value.selectedCells

    /** 表の読込み状態。 */
    val loadStatus get() = snapshot.value.loadStatus

    val isLoaded get() = loadStatus == LoadStatus.READY
    val isNotLoaded get() = loadStatus != LoadStatus.READY

    /** 最後に生成したプレビュー画像。 */
    var previewImage: ImageBitmap?
        get() = snapshot.value.previewImage
        set(value) {
            mutableSnapshot.update { it.copy(previewImage = value) }
        }

    /** プレビュー生成中かどうか。 */
    var previewLoading: Boolean
        get() = snapshot.value.previewLoading
        set(value) {
            mutableSnapshot.update { it.copy(previewLoading = value, previewProgress = null) }
        }

    /** プレビュー生成の失敗理由。 */
    var previewError: String?
        get() = snapshot.value.previewError
        set(value) {
            mutableSnapshot.update { it.copy(previewError = value) }
        }

    /** 測定済みの一時領域の使用量。 */
    var temporaryWorkBytes: Long?
        get() = snapshot.value.temporaryWorkBytes
        set(value) {
            mutableSnapshot.update { it.copy(temporaryWorkBytes = value) }
        }

    /** 画面を開き直しても保持する操作エラー。 */
    var operationError: OperationError?
        get() = snapshot.value.operationError
        set(value) {
            mutableSnapshot.update { it.copy(operationError = value) }
        }

    /** 回収できなかった対象のパスと理由。 */
    var cleanupWarning: Pair<String, String>?
        get() = snapshot.value.cleanupWarnings.firstOrNull()
        set(value) {
            mutableSnapshot.update { it.copy(cleanupWarnings = value?.let(::listOf) ?: emptyList()) }
        }

    /** 一時領域の測定・削除に失敗した理由。 */
    var temporaryWorkError: String?
        get() = snapshot.value.temporaryWorkError
        set(value) {
            mutableSnapshot.update { it.copy(temporaryWorkError = value) }
        }

    /** 保存進捗と末尾ログを更新する内部の StateFlow。 */
    private val mutableSaveProgress = MutableStateFlow(SaveProgress())

    /** 保存進捗と処理ログを購読する読み取り専用 StateFlow。 */
    val saveProgress = mutableSaveProgress.asStateFlow()

    /** 保存結果を更新する内部の StateFlow。 */
    private val mutableSaveState = MutableStateFlow<SaveState>(SaveState.Idle)

    /** 保存結果を購読する読み取り専用 StateFlow。 */
    val saveState = mutableSaveState.asStateFlow()

    /** 既存の回収警告を保持しながら、別の回収失敗を追加する。 */
    fun addCleanupWarning(warning: Pair<String, String>) {
        mutableSnapshot.update { state -> state.copy(cleanupWarnings = state.cleanupWarnings + warning) }
    }

    /** 表示中の回収警告だけを閉じ、次の警告を残す。 */
    fun dismissCleanupWarning() {
        mutableSnapshot.update { state -> state.copy(cleanupWarnings = state.cleanupWarnings.drop(1)) }
    }

    /** ビジー予約を取らず直列実行し、完了または未実行での破棄時に [onCompletion] を呼ぶ。 */
    fun enqueue(type: QueueItemType, onCompletion: () -> Unit = {}, operation: suspend () -> Unit) {
        val work = TrackedWork(operation, release = onCompletion)
        check(sendWork(type, work)) { "Queue is closed" }
    }

    /** 無制限 Channel への送信は中断しないため、受付結果と投入順を呼出し時に確定できる。 */
    private fun sendWork(type: QueueItemType, work: TrackedWork): Boolean {
        var sent = false
        val sender = EmptyScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                queue.send(type to work)
                sent = true
            } catch (_: ClosedSendChannelException) {
                // onUndeliveredElement が未実行項目を破棄する。
            }
        }
        check(sender.isCompleted) { "Unlimited queue send unexpectedly suspended" }
        if (sent) queueJob.start()
        return sent
    }

    /** Load a project once per process, reserving the same busy state as other work. */
    fun enqueueLoad(
        projectKey: String,
        block: suspend () -> Unit,
    ): Boolean =
        enqueueReserved(
            QueueItemType.LOAD,
            BusyReason.LOADING,
            prepare = { state ->
                if (state.loadProjectKey == projectKey) {
                    null
                } else {
                    state.copy(loadProjectKey = projectKey, loadStatus = LoadStatus.LOADING)
                }
            },
            onRelease = { failInitialLoad(projectKey) },
            block = block,
        )

    /** Apply a load result while retaining the reservation until its work finishes. */
    fun completeInitialLoad(
        projectKey: String,
        value: ProjectTable,
    ): Boolean {
        val validated = value.detached().also { it.validate() }
        while (true) {
            val state = mutableSnapshot.value
            if (state.loadProjectKey != projectKey || state.loadStatus != LoadStatus.LOADING ||
                state.busyReason != BusyReason.LOADING
            ) {
                return false
            }
            val next = state.copy(
                table = validated,
                outputName = validated.output.nameTemplate,
                outputFolder = validated.output.androidRelativeFolder,
                selecting = false,
                selectedCells = emptySet(),
                loadStatus = LoadStatus.READY,
            )
            if (mutableSnapshot.compareAndSet(state, next)) return true
        }
    }

    /** 対象の初期読込みがまだ進行中なら失敗状態にする。 */
    fun failInitialLoad(projectKey: String) {
        mutableSnapshot.update { state ->
            if (state.loadProjectKey == projectKey && state.loadStatus == LoadStatus.LOADING) {
                state.copy(loadStatus = LoadStatus.FAILED)
            } else {
                state
            }
        }
    }

    /** 受付時に busy を予約し、未実行での破棄時は [onDiscard] の後に解除する。 */
    fun enqueueBusy(
        queueItemType: QueueItemType,
        busyReason: BusyReason,
        onDiscard: () -> Unit = {
        },
        block: suspend () -> Unit
    ): Boolean =
        enqueueReserved(
            queueItemType,
            busyReason,
            prepare = { it },
            onRelease = {},
            onDiscard = onDiscard,
            block = block
        )

    /** プレビューの識別子とbusyを同時に予約し、同じ入力の成功済み画像を再利用する。 */
    fun enqueuePreview(
        table: ProjectTable,
        width: Int,
        height: Int,
        options: LayoutOptions = LayoutOptions(),
        maxPixels: Long = DEFAULT_PREVIEW_MAX_PIXELS,
        onDiscard: () -> Unit = {},
        block: suspend () -> Unit,
    ): Boolean {
        val key = PreviewRequestKey.create(table, width, height, options, maxPixels)
        return enqueueReserved(
            QueueItemType.PREVIEW,
            BusyReason.PREVIEW,
            prepare = { current ->
                if (current.loadStatus != LoadStatus.READY || current.table != table || table.cells.isEmpty() ||
                    (current.previewRequestKey == key && current.previewImage != null && current.previewError == null)
                ) {
                    null
                } else {
                    current.copy(
                        previewRequestKey = key,
                        previewImage = null,
                        previewError = null,
                        previewLoading = true,
                        previewProgress = null
                    )
                }
            },
            onRelease = { previewLoading = false },
            onDiscard = onDiscard,
            block = block,
        )
    }

    /** ピッカーの busy 予約を解除せず、後続処理へ原子的に引き継ぐ。 */
    fun enqueueBusyFrom(
        queueItemType: QueueItemType,
        from: BusyReason,
        busyReason: BusyReason,
        onDiscard: () -> Unit = {},
        block: suspend () -> Unit,
    ): Boolean {
        require(from != BusyReason.IDLE && busyReason != BusyReason.IDLE)
        return enqueueReserved(
            queueItemType,
            busyReason,
            prepare = { if (it.loadStatus == LoadStatus.READY && it.busyReason == from) it else null },
            onRelease = {},
            onDiscard = onDiscard,
            allowedFrom = from,
            block = block
        )
    }

    /** 編集禁止状態を原子的に予約し、拒否・破棄・終了時に予約を解放する。 */
    private fun enqueueReserved(
        queueItemType: QueueItemType,
        busyReason: BusyReason,
        prepare: (EditorSnapshot) -> EditorSnapshot?,
        onRelease: () -> Unit,
        onDiscard: () -> Unit = {},
        allowedFrom: BusyReason? = null,
        block: suspend () -> Unit,
    ): Boolean {
        require(busyReason != BusyReason.IDLE)
        val owner = Any()
        if (!busyOwner.compareAndSet(null, owner)) return false
        return if (!reserveSnapshot(busyReason, prepare, allowedFrom)) {
            busyOwner.compareAndSet(owner, null)
            false
        } else {
            trackReservedWork(owner, busyReason, queueItemType, onRelease, onDiscard, block)
        }
    }

    private fun trackReservedWork(
        owner: Any,
        busyReason: BusyReason,
        queueItemType: QueueItemType,
        onRelease: () -> Unit,
        onDiscard: () -> Unit,
        block: suspend () -> Unit,
    ): Boolean {
        val work = TrackedWork(block, onDiscard) {
            if (busyOwner.compareAndSet(owner, null)) {
                try {
                    onRelease()
                } finally {
                    clearBusyReason(busyReason)
                }
            }
        }
        return sendWork(queueItemType, work)
    }

    /** 最新のスナップショットに編集予約を反映する。競合時だけ再試行する。 */
    private fun reserveSnapshot(
        busyReason: BusyReason,
        prepare: (EditorSnapshot) -> EditorSnapshot?,
        allowedFrom: BusyReason?,
    ): Boolean {
        while (true) {
            val previous = mutableSnapshot.value
            val prepared = if (previous.isBusy && previous.busyReason != allowedFrom) null else prepare(previous)
            if (prepared == null) return false
            if (mutableSnapshot.compareAndSet(previous, prepared.copy(busyReason = busyReason))) return true
        }
    }

    /** 後処理の失敗を通知し、他の未実行項目の破棄を妨げない。 */
    private fun discardWork(type: QueueItemType, operation: suspend () -> Unit) {
        try {
            (operation as? DiscardableWork)?.discard()
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            // Discard callbacks must not prevent the rest of the queue from releasing reservations.
            try {
                onQueueFailure(type, failure)
            } catch (_: Throwable) {
                // Failure reporting must not interrupt the remaining cleanup.
            }
        }
    }

    /** 閉じたキューから残りの項目を取り出し、予約を解放する。 */
    private fun discardRemaining() {
        while (true) {
            val (type, operation) = queue.tryReceive().getOrNull() ?: return
            discardWork(type, operation)
        }
    }

    /** Stop accepting work, cancel the running operation and wait for cleanup and discards. */
    suspend fun closeQueue() = withContext(NonCancellable) {
        queue.close()
        queueJob.cancelAndJoin()
        // Completion handlers may still be running when join observes the finished Job.
        queueCleanupComplete.await()
    }

    /** 表示するタブを変更する。 */
    fun select(screen: Screen) {
        mutableSnapshot.update { it.copy(screen = screen) }
    }

    /** ドラッグ操作を切り替え、次回起動用の設定にも保存する。 */
    fun setDragControl(value: DragControl) {
        dragControlPreference.set(value)
        mutableDragControl.value = value
    }

    /** 編集を禁止する操作を設定する。 */
    fun updateBusyReason(value: BusyReason) {
        mutableSnapshot.update { it.copy(busyReason = value) }
    }

    /** 読込み済みで操作中でなければ、単発の画面操作を原子的に予約する。 */
    fun tryBeginBusy(value: BusyReason): Boolean {
        require(value != BusyReason.IDLE)
        while (true) {
            val current = mutableSnapshot.value
            if (current.loadStatus != LoadStatus.READY || current.isBusy) return false
            if (mutableSnapshot.compareAndSet(current, current.copy(busyReason = value))) return true
        }
    }

    /** 現在の理由が指定値と一致する場合だけ解除する。読込み中は LOADING に戻す。 */
    fun clearBusyReason(expected: BusyReason) {
        mutableSnapshot.update {
            when {
                it.busyReason != expected -> it
                else -> it.copy(
                    busyReason = when (it.loadStatus) {
                        LoadStatus.LOADING -> BusyReason.LOADING
                        else -> BusyReason.IDLE
                    }
                )
            }
        }
    }

    /**
     * 編集操作の拡張関数から、現在のスナップショットを原子的に更新する。
     * 競合時には transform が再評価されるため、副作用を持たせないこと。
     */
    internal fun updateEditorSnapshot(transform: (EditorSnapshot) -> EditorSnapshot) {
        mutableSnapshot.update(transform)
    }

    /** 読込み画面へ切り替え、表示用の表と選択・プレビューを初期化する。 */
    fun beginLoading() {
        val empty = ProjectTable(
            revision = 0,
            columns = 1,
            rows = 1,
            cells = emptyList(),
            merges = emptyList(),
        )
        mutableSnapshot.update { previous ->
            check(previous.busyReason == BusyReason.IDLE || previous.busyReason == BusyReason.LOADING) {
                "Cannot begin loading while busy: ${previous.busyReason}"
            }
            previous.copy(
                table = empty,
                screen = Screen.Table,
                loadStatus = LoadStatus.LOADING,
                busyReason = BusyReason.LOADING,
                outputName = empty.output.nameTemplate,
                outputFolder = empty.output.androidRelativeFolder,
                selecting = false,
                selectedCells = emptySet(),
                previewRequestKey = null,
                previewImage = null,
                previewLoading = false,
                previewProgress = null,
                previewError = null,
                temporaryWorkBytes = null,
            )
        }
    }

    /** 読込み済み表を検証・複製して READY にする。 */
    fun completeLoading(value: ProjectTable) {
        val validated = value.detached().also { it.validate() }
        mutableSnapshot.update {
            it.copy(
                table = validated,
                outputName = validated.output.nameTemplate,
                outputFolder = validated.output.androidRelativeFolder,
                selecting = false,
                selectedCells = emptySet(),
                loadStatus = LoadStatus.READY,
                busyReason = when (it.busyReason) {
                    BusyReason.LOADING -> BusyReason.IDLE
                    else -> it.busyReason
                },
            )
        }
    }

    /** 読込み失敗を記録し、ロードのビジー状態を解除する。 */
    fun failLoading() {
        mutableSnapshot.update {
            it.copy(
                loadStatus = LoadStatus.FAILED,
                busyReason = if (it.busyReason == BusyReason.LOADING) BusyReason.IDLE else it.busyReason,
            )
        }
    }

    /** 保存処理の状態または終了結果を更新する。 */
    fun setSaveState(value: SaveState) {
        mutableSaveState.value = value
    }

    /** 保存の進捗とログを初期化し、進行中にする。 */
    fun beginSave() {
        mutableSaveProgress.value = SaveProgress(running = true)
    }

    /** 実行中のプレビューだけに行進捗を反映する。 */
    fun reportPreviewProgress(row: Long, total: Long) {
        mutableSnapshot.update { if (it.previewLoading) it.copy(previewProgress = row to total) else it }
    }

    /** 保存中なら最終出力行と総行数を更新する。 */
    fun reportSaveProgress(row: Long, total: Long) {
        mutableSaveProgress.update { if (it.running) it.copy(row = row, total = total) else it }
    }

    /** 保存中ならログを追記し、末尾 65,536 文字に制限する。 */
    fun appendSaveLog(line: String) {
        mutableSaveProgress.update {
            if (it.running) {
                it.copy(
                    log = (it.log + line.takeLast(MAX_PROCESS_LOG_LENGTH - 1) + "\n").takeLast(MAX_PROCESS_LOG_LENGTH)
                )
            } else {
                it
            }
        }
    }

    /** 保存中なら進捗とログをまとめて更新する。 */
    fun updateSaveSnapshot(row: Long, total: Long, log: String) {
        mutableSaveProgress.update {
            if (it.running) it.copy(row = row, total = total, log = log.takeLast(MAX_PROCESS_LOG_LENGTH)) else it
        }
    }

    /** 保存中フラグを解除し、完了後の進捗更新を拒否する。 */
    fun finishSave() {
        mutableSaveProgress.update { it.copy(running = false) }
    }

    init {
        // Start on first enqueue so constructing state in host tests does not require Main.
        queueJob = queueScope.launch(start = CoroutineStart.LAZY) {
            for ((type, operation) in queue) {
                if (!isActive) {
                    discardWork(type, operation)
                    return@launch
                }
                try {
                    operation()
                } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                    // Queued work is an application boundary; isolate failures from unrelated queued operations.
                    if (isActive) {
                        try {
                            onQueueFailure(type, failure)
                        } catch (_: Throwable) {
                            // Failure reporting must not interrupt subsequent work.
                        }
                    }
                }
                if (!isActive) break
            }
        }
        queueJob.invokeOnCompletion {
            try {
                // Closing makes a non-suspending drain complete even after cancellation.
                queue.close()
                discardRemaining()
            } finally {
                queueCleanupComplete.complete(Unit)
            }
        }
    }
}
