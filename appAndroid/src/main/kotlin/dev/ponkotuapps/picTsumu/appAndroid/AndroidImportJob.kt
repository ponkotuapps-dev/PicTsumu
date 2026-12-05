package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-local import state survives Activity recreation; it does not outlive the process. */
internal object AndroidImportJob {
    /** 画像取込みの進捗。bytes はコピー済みバイト数、cancelling は中止要求中を表す。 */
    data class Progress(
        val bytes: Long,
        val cancelling: Boolean,
        val generatingThumbnail: Boolean = false,
        val thumbnailProgress: Pair<Long, Long>? = null
    )

    /** 現在の取込みと公開する状態を保護するロック。 */
    private val lock = Any()

    /** 取込み進捗の更新用フロー。 */
    private val mutable = MutableStateFlow<Progress?>(null)

    /** 取込み中の進捗。処理がなければ null。 */
    val state: StateFlow<Progress?> = mutable

    /** 取込み失敗通知の更新用フロー。 */
    private val mutableFailure = MutableStateFlow(false)

    /** 未消費の取込み失敗通知があるかを示すフロー。 */
    val failure: StateFlow<Boolean> = mutableFailure

    /** 現在実行中の取込みの中止制御。 */
    private var current: AndroidImportControl? = null

    /** 実行中の取込みがなければ新たな中止制御を作り、進捗を初期化する。 */
    fun start(
        dispatchers: DispatcherProvider = AndroidDispatcherProvider(),
    ): AndroidImportControl? = synchronized(lock) {
        if (current != null) return null
        AndroidImportControl(dispatchers).also {
            current = it
            mutable.value = Progress(0, false)
        }
    }

    /** 指定の取込みが実行中なら、コピー済みバイト数を更新する。 */
    fun copied(control: AndroidImportControl, bytes: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.copy(bytes = bytes)
    }

    /** コピー終了後はサムネイル生成フェーズを表示する。 */
    fun generatingThumbnail(control: AndroidImportControl, bytes: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.copy(bytes = bytes, generatingThumbnail = true)
    }

    /** JNIからのサムネイル行進捗（総行数到達時は後処理中）を公開する。 */
    fun thumbnailProgress(control: AndroidImportControl, row: Long, total: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.copy(thumbnailProgress = row to total)
    }

    /** 現在の取込みに中止を要求し、受付時は進捗に反映する。 */
    fun cancel(): Unit = synchronized(lock) {
        val control = current ?: return
        if (control.cancel()) mutable.value = mutable.value?.copy(cancelling = true)
    }

    /** 指定の取込みを終了し、失敗した場合は通知を残す。 */
    fun finish(control: AndroidImportControl, failed: Boolean) = synchronized(lock) {
        if (current === control) {
            control.finish()
            if (failed) mutableFailure.value = true
            current = null
            mutable.value = null
        }
    }

    /** 未消費の失敗通知を取得し、消費済みにする。 */
    fun takeFailure(): Boolean = synchronized(lock) {
        val result = mutableFailure.value
        mutableFailure.value = false
        result
    }
}
