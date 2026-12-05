package dev.ponkotuapps.picTsumu.appJvm

import java.io.InterruptedIOException

/** 画像取込みが明示的な中止によって停止したことを表す。 */
internal class DesktopImportCancelledException : InterruptedIOException("Image import cancelled")

/** Coordinates cancellation with thumbnail startup and the irreversible table commit. */
internal class DesktopImportControl {
    /** 中止・コミット状態とサムネイル処理を保護するロック。 */
    private val lock = Any()

    /** 中止要求を受け付けたかどうか。 */
    private var cancelled = false

    /** 表への反映を開始し、中止を受け付けなくなったかどうか。 */
    private var committing = false

    /** 実行中のサムネイル処理を中止する操作。 */
    private var cancelThumbnail: (() -> Unit)? = null

    /** 中止を要求する。すでに中止済みか反映開始後なら false を返す。 */
    fun cancel(): Boolean {
        val action = synchronized(lock) {
            if (committing || cancelled) return false
            cancelled = true
            cancelThumbnail
        }
        action?.invoke()
        return true
    }

    /** 中止済みなら [InterruptedIOException] を送出する。 */
    fun checkCancelled() {
        if (synchronized(lock) { cancelled }) throw DesktopImportCancelledException()
    }

    /** 中止要求を受け付けたかを返す。 */
    fun isCancelled(): Boolean = synchronized(lock) { cancelled }

    /** サムネイル処理の中止操作を登録する。中止済みなら直ちに呼ぶ。 */
    fun attachThumbnail(cancel: () -> Unit) {
        val invoke = synchronized(lock) {
            cancelThumbnail = cancel
            cancelled
        }
        if (invoke) cancel()
    }

    /** サムネイル処理終了後に中止操作を取り外す。 */
    fun detachThumbnail() = synchronized(lock) { cancelThumbnail = null }

    /** Once this succeeds, cancellation can no longer promise an unchanged table. */
    fun beginCommit() = synchronized(lock) {
        if (cancelled) throw DesktopImportCancelledException()
        committing = true
    }
}
