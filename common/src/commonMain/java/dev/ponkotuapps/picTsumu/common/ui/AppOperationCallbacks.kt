package dev.ponkotuapps.picTsumu.common.ui

/** タブをまたぐ実行中の操作を中止するコールバック。 */
data class AppOperationCallbacks(
    val onCancelSharedImage: () -> Unit = {},
    val onCancelSave: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
)
