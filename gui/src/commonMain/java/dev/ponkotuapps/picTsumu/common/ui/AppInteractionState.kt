package dev.ponkotuapps.picTsumu.common.ui

/** 共通編集状態とプラットフォーム側の状態から決まる操作可否。 */
data class AppInteractionState(
    val canChooseImage: Boolean = true,
    val sharedImagePending: Boolean = false,
)
