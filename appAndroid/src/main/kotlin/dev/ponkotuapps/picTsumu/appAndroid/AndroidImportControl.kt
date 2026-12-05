package dev.ponkotuapps.picTsumu.appAndroid

import android.os.CancellationSignal
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.InterruptedIOException

/** 画像取込みが明示的な中止によって停止したことを表す。 */
internal class AndroidImportCancelledException : InterruptedIOException("Image import cancelled")

/** 取込み側の中止、または要求に応じたプロバイダーの中止を判定する。 */
internal fun isAndroidImportCancellation(failure: Throwable, cancelled: Boolean): Boolean =
    failure is AndroidImportCancelledException ||
        (failure is android.os.OperationCanceledException && cancelled)

/** Protects the native cancellation handle and serializes cancellation with table commit. */
internal class AndroidImportControl(dispatchers: DispatcherProvider = AndroidDispatcherProvider()) {
    private val cancellationOwner = SupervisorJob()
    private val cancellationScope = CoroutineScope(
        cancellationOwner + dispatchers.io + CoroutineExceptionHandler { _, failure ->
            LogTag("AndroidImportControl").e(failure)
            runCatching { telemetry.e(failure) }
        }
    )

    /** 中止状態、サムネイル処理、画像を開く操作を保護するロック。 */
    private val lock = Any()

    /** 中止要求を受け付けたかどうか。 */
    private var cancelled = false

    /** 表への反映を開始し、中止を受け付けなくなったかどうか。 */
    private var committing = false

    /** サムネイル処理を中止する操作。 */
    private var cancelThumbnail: (() -> Unit)? = null

    /** 画像プロバイダーを開く処理に渡した中止シグナル。 */
    private var openingSignal: CancellationSignal? = null

    /** 中止を要求する。中止済みまたは反映開始後は false を返す。 */
    fun cancel(): Boolean = synchronized(lock) {
        if (cancelled || committing) return false
        cancelled = true
        cancelThumbnail?.invoke()
        openingSignal?.let { signal ->
            // A remote provider may take time to handle cancellation; do not block the UI thread.
            cancellationScope.launch { signal.cancel() }
        }
        true
    }

    /** 受付済みのプロバイダー中止通知を最後まで実行し、新規通知を受け付けない。 */
    fun finish() = synchronized(lock) {
        committing = true
        cancellationOwner.complete()
    }

    /** 中止要求を受け付けたかを返す。 */
    fun isCancelled(): Boolean = synchronized(lock) { cancelled }

    /** 中止済みなら [InterruptedIOException] を送出する。 */
    fun checkCancelled() {
        if (isCancelled()) throw AndroidImportCancelledException()
    }

    /** サムネイル処理の中止操作を登録し、中止済みなら呼び出す。 */
    fun attachThumbnail(cancel: () -> Unit) = synchronized(lock) {
        cancelThumbnail = cancel
        if (cancelled) cancel()
    }

    /** サムネイル処理の中止操作を取り外す。 */
    fun detachThumbnail() = synchronized(lock) { cancelThumbnail = null }

    /** 画像を開く操作の中止シグナルを登録する。 */
    fun attachOpening(signal: CancellationSignal) = synchronized(lock) {
        openingSignal = signal
        if (cancelled) signal.cancel()
    }

    /** 指定されたシグナルが現在の操作に属する場合に取り外す。 */
    fun detachOpening(signal: CancellationSignal) = synchronized(lock) {
        if (openingSignal === signal) openingSignal = null
    }

    /** 中止されていないことを検査し、表への反映を開始する。 */
    fun beginCommit() = synchronized(lock) {
        if (cancelled) throw AndroidImportCancelledException()
        committing = true
    }
}
