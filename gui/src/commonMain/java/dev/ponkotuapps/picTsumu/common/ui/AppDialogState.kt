package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed

/** プラットフォームで決まるアプリ全体のダイアログ・通知の表示状態。 */
data class AppDialogState(
    val permissionDenied: Boolean = false,
    val errorMessage: UiText? = null,
    val saveMessage: String? = null,
    val openFailureHistory: Boolean = false,
)

/** 両 OS で共通のエラー表示順。DialogController.onDismissError と同じ順にする。 */
fun EditorSnapshot.commonDialogError(archive: ArchiveUiState): UiText? =
    cleanupWarnings.firstOrNull()?.let {
        UiText.Resource(Res.string.cleanup_failed, listOf(it.first, it.second))
    } ?: temporaryWorkError?.let {
        UiText.Resource(Res.string.temporary_work_failed, listOf(it))
    } ?: archive.error?.let {
        UiText.Resource(Res.string.message_with_detail, listOf(UiText.Resource(Res.string.archive_failed), it))
    }

/** 操作エラーを表示する。詳細の有無は従来のプラットフォーム別表示を維持する。 */
fun EditorSnapshot.operationErrorText(showDetail: Boolean): UiText? = operationError?.let { error ->
    val title = UiText.Resource(error.textId)
    if (showDetail) {
        operationErrorDetail?.let { detail ->
            UiText.Resource(Res.string.message_with_detail, listOf(title, detail))
        } ?: title
    } else {
        title
    }
}
