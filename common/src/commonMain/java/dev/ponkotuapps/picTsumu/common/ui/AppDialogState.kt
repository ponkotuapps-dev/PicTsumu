package dev.ponkotuapps.picTsumu.common.ui

/** プラットフォームで決まるアプリ全体のダイアログ・通知の表示状態。 */
data class AppDialogState(
    val permissionDenied: Boolean = false,
    val errorMessage: UiText? = null,
    val saveMessage: String? = null,
    val openFailureHistory: Boolean = false,
)
