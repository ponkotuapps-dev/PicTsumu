package dev.ponkotuapps.picTsumu.common.ui

/** 共通編集状態だけからは決まらないプラットフォーム側の操作可否・保存先。 */
data class AppInteractionState(
    val canChooseImage: Boolean = true,
    val sharedImagePending: Boolean = false,
    val canEditOutputName: Boolean = true,
    val previewEnabled: Boolean = true,
)
