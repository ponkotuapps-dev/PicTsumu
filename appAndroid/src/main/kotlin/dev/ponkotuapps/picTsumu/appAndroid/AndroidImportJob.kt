package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-local import state survives Activity recreation; it does not outlive the process. */
internal object AndroidImportJob {
    /** 現在の取込みと公開する状態を保護するロック。 */
    private val lock = Any()

    /** 取込み進捗の更新用フロー。 */
    private val mutable = MutableStateFlow<ImageImportProgress?>(null)

    /** 取込み中の進捗。処理がなければ null。 */
    val state: StateFlow<ImageImportProgress?> = mutable

    /** 取込み失敗通知の更新用フロー。 */
    private val mutableFailure = MutableStateFlow(false)

    /** 未消費の取込み失敗通知があるかを示すフロー。 */
    val failure: StateFlow<Boolean> = mutableFailure

    /** 現在実行中の取込みの中止制御。 */
    private var current: AndroidImportControl? = null

    /** 実行中の取込みがなければ新たな中止制御を作り、進捗を初期化する。 */
    fun start(
        dispatchers: DispatcherProvider = AndroidDispatcherProvider(),
        totalImages: Int = 1,
    ): AndroidImportControl? = synchronized(lock) {
        if (current != null) return null
        AndroidImportControl(dispatchers).also {
            current = it
            mutable.value = ImageImportProgress(copiedBytes = 0, cancelEnabled = true, totalImages = totalImages)
        }
    }

    /** 画像のコピーとサムネイルが準備できたら全体の完了枚数を進める。 */
    fun imagePrepared(control: AndroidImportControl) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.imagePrepared()
    }

    /** 指定の取込みが実行中なら、コピー済みバイト数を更新する。 */
    fun copied(control: AndroidImportControl, bytes: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.copied(bytes)
    }

    /** コピー終了後はサムネイル生成フェーズを表示する。 */
    fun generatingThumbnail(control: AndroidImportControl, bytes: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.thumbnailStarted(bytes)
    }

    /** JNIからのサムネイル行進捗（総行数到達時は後処理中）を公開する。 */
    fun thumbnailProgress(control: AndroidImportControl, row: Long, total: Long) = synchronized(lock) {
        if (current === control) mutable.value = mutable.value?.thumbnailRows(row, total)
    }

    /** 現在の取込みに中止を要求し、受付時は進捗に反映する。 */
    fun cancel(): Unit = synchronized(lock) {
        val control = current ?: return
        if (control.cancel()) mutable.value = mutable.value?.copy(cancelEnabled = false)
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
