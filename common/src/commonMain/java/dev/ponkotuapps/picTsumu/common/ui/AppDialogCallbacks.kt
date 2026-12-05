package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable

/** アプリ全体のダイアログと通知に対するプラットフォーム操作。 */
data class AppDialogCallbacks(
    val platformDialogs: @Composable () -> Unit = {},
    val onDismissPermission: () -> Unit = {},
    val onOpenAppSettings: () -> Unit = {},
    val onDismissSaveMessage: () -> Unit = {},
    val onDismissSavedImage: () -> Unit = {},
    val onFailureHistoryOpened: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onConfirmArchive: () -> Unit = {},
    val onDismissArchive: () -> Unit = {},
    val onDismissArchiveMessage: () -> Unit = {},
)
