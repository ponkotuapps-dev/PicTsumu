package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.RENDERER_CANCELLED
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.processing
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.resources.processing_progress
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.resources.warning_label
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.isPostProcessing
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock

private const val NOTIFICATION_INTERVAL_MS = 500
private const val MAX_RENDER_LOG_LENGTH = 8192
private const val NOTIFICATION_PROGRESS_MAX = 1000

internal data class SaveJobRequest(val table: ProjectTable, val options: LayoutOptions, val folder: String)

private val saveLog = LogTag("AndroidSaveService")

/** 保存処理で捕捉した例外をログと例外計測に渡す。 */
private fun reportSaveException(failure: Throwable) {
    saveLog.e(failure)
    runCatching { telemetry.e(failure) }
}

/** 保存結果を変えず、一時作業領域の回収失敗を呼び出し側へ返す。 */
internal fun saveWorkCleanupFailure(directory: File, remove: (File) -> Boolean = File::deleteRecursively): Throwable? =
    runCatching {
        if (!remove(directory) && directory.exists()) {
            throw IOException(
                "Could not remove save work directory: $directory"
            )
        }
    }.exceptionOrNull()

/** JNI の戻り値を確認し、成功後の中止要求は公開前の中止として扱う。 */
internal fun checkNativeSaveResult(code: Int, cancelled: Boolean, detail: String) {
    if (code == RENDERER_CANCELLED) throw CancellationException("Cancelled")
    if (code != 0) throw IOException(detail.ifBlank { "Renderer returned $code" })
    if (cancelled) throw CancellationException("Cancelled")
}

/** 回収失敗など、中止以外の失敗は中止要求があっても失敗として扱う。 */
internal fun isSaveCancellation(failure: Throwable): Boolean = failure is CancellationException

internal fun saveFailureState(failure: Throwable, record: (SaveFailure) -> Unit): SaveState.Failed {
    runCatching {
        record(
            SaveFailure(
                timestampMillis = Clock.System.now().toEpochMilliseconds(),
                errorDetail = failure.stackTraceToString()
            )
        )
    }.onFailure {
        failure.addSuppressed(it)
        reportSaveException(it)
    }
    return SaveState.Failed(failure.message ?: failure.toString())
}

private fun recordSaveFailure(failure: Throwable): SaveState.Failed {
    reportSaveException(failure)
    return saveFailureState(failure) {
        runBlocking { koin.get<FailureDatabase>().failures().insert(it) }
    }
}

/** 通知側の失敗を記録し、保存結果の確定を続ける。 */
internal fun completeSaveJob(
    state: SaveState,
    foreground: Boolean,
    stopForeground: () -> Unit,
    notifyResult: (SaveState) -> Unit,
    report: (Throwable) -> Unit,
    complete: (SaveState) -> Unit,
) {
    if (foreground) runCatching(stopForeground).onFailure(report)
    if (state !is SaveState.Cancelled) runCatching { notifyResult(state) }.onFailure(report)
    complete(state)
}

/** One in-process job survives Activity recreation; process death aborts it. */
internal object AndroidSaveJob {
    private val failureScope by lazy { CoroutineScope(SupervisorJob() + dispatcherProvider.io) }
    private val uiState: PicTsumuUiState get() = koin.get()
    val state: StateFlow<SaveState> get() = uiState.saveState
    private val mutablePermissionRequest = MutableStateFlow<SaveJobRequest?>(null)
    val permissionRequest: StateFlow<SaveJobRequest?> = mutablePermissionRequest.asStateFlow()
    private var pending: SaveJobRequest? = null
    private val cancelled = AtomicBoolean(false)
    private val handle = AtomicLong(0)

    @Synchronized fun start(context: Context, table: ProjectTable, options: LayoutOptions, folder: String): Boolean {
        if (state.value is SaveState.Running || mutablePermissionRequest.value != null) return false
        AndroidSaveDestination.validateFolder(folder)
        pending = SaveJobRequest(table.detached(), options, folder)
        cancelled.set(false)
        complete(SaveState.Running)
        return try {
            ContextCompat.startForegroundService(context, Intent(context, AndroidSaveService::class.java))
            true
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            // The service startup boundary must release the pending request after any platform failure.
            pending = null
            failureScope.launch { complete(recordSaveFailure(failure)) }
            false
        }
    }

    @Synchronized fun beginPermissionRequest(request: SaveJobRequest): Boolean {
        if (state.value is SaveState.Running || mutablePermissionRequest.value != null) return false
        mutablePermissionRequest.value = request.copy(table = request.table.detached())
        return true
    }

    @Synchronized fun takePermissionRequest(): SaveJobRequest? = mutablePermissionRequest.value.also {
        mutablePermissionRequest.value = null
    }

    @Synchronized fun takeRequest(): SaveJobRequest? = pending.also { pending = null }
    fun isCancelled(): Boolean = cancelled.get()
    fun setHandle(
        value: Long
    ) {
        handle.set(value)
        if (value != 0L && cancelled.get()) NativeBridge.cancelHandle(value)
    }
    fun cancel() {
        cancelled.set(true)
        handle.get().takeIf { it != 0L }?.let { NativeBridge.cancelHandle(it) }
    }

    @Synchronized fun progress(row: Long, total: Long) {
        if (state.value is SaveState.Running) uiState.reportSaveProgress(row, total)
    }

    @Synchronized fun log(line: String) {
        if (state.value is SaveState.Running) uiState.appendSaveLog(line)
    }

    @Synchronized fun complete(value: SaveState) {
        // The process owns the save, so the UI may be absent when it finishes.
        if (value is SaveState.Running) {
            if (uiState.isLoaded && uiState.busyReason in setOf(
                    BusyReason.IDLE, BusyReason.SAVE_PERMISSION,
                    BusyReason.SAVING
                )
            ) {
                uiState.updateBusyReason(BusyReason.SAVING)
            }
            uiState.beginSave()
        } else {
            uiState.finishSave()
        }
        uiState.setSaveState(value)
        if (value !is SaveState.Running) uiState.clearBusyReason(BusyReason.SAVING)
    }

    @Synchronized fun dismiss() { if (state.value !is SaveState.Running) uiState.setSaveState(SaveState.Idle) }
}

internal class AndroidSaveService : Service() {

    companion object {
        const val EXTRA_FAILURE_HISTORY = "dev.ponkotuapps.picTsumu.OPEN_FAILURE_HISTORY"
        private const val CHANNEL = "save"
        private const val NOTIFICATION_ID = 1001
        private const val RESULT_NOTIFICATION_ID = 1002
    }
    private val executor = Executors.newSingleThreadExecutor()
    private val active = AtomicBoolean(false)
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "PicTsumu", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = AndroidSaveJob.takeRequest()
        if (request == null) {
            stopSelf(startId)
        } else if (beginSaveForeground(startId)) {
            active.set(true)
            executor.execute { runSave(request, startId) }
        }
        return START_NOT_STICKY
    }

    private fun beginSaveForeground(startId: Int): Boolean = try {
        startForeground(NOTIFICATION_ID, notification(text(Res.string.processing), 0, 0, true))
        (application as App1).foregroundComponents.add(this)
        true
    } catch (@Suppress("TooGenericExceptionCaught") failure: RuntimeException) {
        // The service startup boundary must release the pending request after any platform failure.
        executor.execute { finish(recordSaveFailure(failure), startId, foreground = false) }
        false
    }

    private fun runSave(request: SaveJobRequest, startId: Int) {
        val result = runCatching {
            val temp = File.createTempFile("save-", "", cacheDir)
            check(temp.delete() && temp.mkdir()) { "Cannot create work directory" }
            try {
                val format = request.table.output.format
                val suffix = when (format) { ProjectTable.OutputFormat.PNG -> ".png"
                    ProjectTable.OutputFormat.JPEG -> ".jpg"
                    ProjectTable.OutputFormat.WEBP -> ".webp" }
                val mime = when (format) { ProjectTable.OutputFormat.PNG -> "image/png"
                    ProjectTable.OutputFormat.JPEG -> "image/jpeg"
                    ProjectTable.OutputFormat.WEBP -> "image/webp" }
                val output = File(temp, "output$suffix")
                val spec = File(temp, "request.json")
                spec.writeText(
                    TableLayout.plan(request.table, output.absolutePath, temp.absolutePath, request.options).toJson()
                )
                val handle = NativeBridge.createCancelHandle()
                check(handle != 0L) { "Cannot create cancellation handle" }
                AndroidSaveJob.setHandle(handle)
                var lastUpdate = 0L
                val log = StringBuilder()
                try {
                    if (AndroidSaveJob.isCancelled()) throw CancellationException("Cancelled")
                    val code = NativeBridge.render(
                        spec.absolutePath,
                        handle,
                        object : NativeBridge.Events {
                            override fun onProgress(row: Long, total: Long) {
                                AndroidSaveJob.progress(row, total)
                                val now = SystemClock.elapsedRealtime()
                                val postProcessing = isPostProcessing(row, total)
                                if (postProcessing || now - lastUpdate >= NOTIFICATION_INTERVAL_MS) {
                                    lastUpdate = now
                                    runCatching {
                                        notifications.notify(
                                            NOTIFICATION_ID,
                                            notification(
                                                if (postProcessing) {
                                                    text(
                                                        Res.string.processing_postprocess
                                                    )
                                                } else {
                                                    text(
                                                        Res.string.processing_progress,
                                                        row.toString(),
                                                        total.toString()
                                                    )
                                                },
                                                row,
                                                total,
                                                true
                                            )
                                        )
                                    }
                                        .onFailure(::reportSaveException)
                                }
                            }
                            override fun onWarning(
                                message: String
                            ) { AndroidSaveJob.log("${text(Res.string.warning_label)}: $message") }
                            override fun onLog(message: String) { AndroidSaveJob.log(message) }
                            override fun onError(
                                message: String
                            ) {
                                if (log.length < MAX_RENDER_LOG_LENGTH) {
                                    log.appendLine(
                                        message.take(MAX_RENDER_LOG_LENGTH - log.length)
                                    )
                                }
                                AndroidSaveJob.log(message)
                            }
                        }
                    )
                    checkNativeSaveResult(code, AndroidSaveJob.isCancelled(), log.toString())
                } finally {
                    AndroidSaveJob.setHandle(0)
                    NativeBridge.releaseCancelHandle(handle)
                }
                val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                val name = OutputName.candidate(request.table.output.nameTemplate, now, suffix) { false }
                output.inputStream().use {
                    AndroidSaveDestination(this).publish(it, name, mime, request.folder, AndroidSaveJob::isCancelled)
                }
            } finally {
                saveWorkCleanupFailure(temp)?.let { failure ->
                    reportSaveException(failure)
                    koin.get<PicTsumuUiState>().addCleanupWarning(
                        temp.absolutePath to (failure.message ?: failure.toString())
                    )
                }
            }
        }
        val state = result.fold({
            SaveState.Succeeded(SavedOutput(it.uri.toString(), it.displayName, it.relativePath))
        }, { failure ->
            if (isSaveCancellation(failure)) {
                reportSaveException(failure)
                SaveState.Cancelled
            } else {
                recordSaveFailure(failure)
            }
        })
        finish(state, startId, foreground = true)
    }

    private fun finish(state: SaveState, startId: Int, foreground: Boolean) {
        completeSaveJob(
            state = state,
            foreground = foreground,
            stopForeground = {
                try {
                    stopForeground(
                        STOP_FOREGROUND_REMOVE
                    )
                } finally { (application as App1).foregroundComponents.remove(this) }
            },
            notifyResult = { result ->
                val message = when (result) {
                    is SaveState.Succeeded -> text(Res.string.save_succeeded, result.output.displayName)
                    is SaveState.Failed -> text(Res.string.save_failed)
                    else -> text(Res.string.processing)
                }
                notifications.notify(
                    RESULT_NOTIFICATION_ID,
                    notification(message, 0, 0, false, result is SaveState.Failed)
                )
            },
            report = ::reportSaveException,
            complete = { result ->
                active.set(false)
                AndroidSaveJob.complete(result)
            },
        )
        stopSelf(startId)
    }

    private fun text(resource: org.jetbrains.compose.resources.StringResource, vararg args: Any): String = runBlocking {
        getString(resource, *args)
    }
    private fun notification(
        message: String,
        row: Long,
        total: Long,
        ongoing: Boolean,
        openHistory: Boolean = false
    ): Notification {
        val launch = Intent(
            this,
            MainActivity::class.java
        ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (openHistory) launch.putExtra(EXTRA_FAILURE_HISTORY, true)
        val intent = PendingIntent.getActivity(
            this,
            if (openHistory) 1 else 0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(
            this,
            CHANNEL
        ).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("PicTsumu")
            .setContentText(message).setContentIntent(intent).setOngoing(ongoing)
            .setAutoCancel(!ongoing)
        if (ongoing) {
            builder.setProgress(
                NOTIFICATION_PROGRESS_MAX,
                if (total > 0) ((row.coerceIn(0, total).toDouble() / total) * NOTIFICATION_PROGRESS_MAX).toInt() else 0,
                total <= 0 || isPostProcessing(row, total)
            )
        }
        return builder.build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        AndroidSaveJob.cancel()
        stopSelf(startId)
    }
    override fun onDestroy() {
        (application as App1).foregroundComponents.remove(this)
        if (active.get()) AndroidSaveJob.cancel()
        executor.shutdown()
        super.onDestroy()
    }
}
